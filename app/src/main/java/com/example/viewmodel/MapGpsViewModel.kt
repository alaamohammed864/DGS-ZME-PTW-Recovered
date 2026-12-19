package com.example.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.CalibrationPoint
import com.example.data.GeoPrefs
import com.example.data.GpsFix
import com.example.data.HelmertTransform
import com.example.data.PlantMath
import com.example.data.PlantRepository
import com.example.data.TrackPoint
import com.example.data.local.PtwLocalStore
import com.example.domain.usecase.CalibrationUseCase
import com.example.domain.usecase.HazardCheckUseCase
import com.example.sensors.LocationAndCompassManager
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.inject.Inject
import kotlin.math.max
import kotlin.math.min

data class MapGpsState(
    val calibrationPoints: List<CalibrationPoint> = emptyList(),
    val transform: HelmertTransform? = null,
    val gpsOn: Boolean = false,
    val gpsFix: GpsFix? = null,
    val gpsCount: Int = 0,
    val compassOn: Boolean = false,
    val compassHeading: Float? = null,
    val isRecording: Boolean = false,
    val trackPoints: List<TrackPoint> = emptyList(),
    val followUser: Boolean = false,
    val hazardAlertText: String? = null,
    val geoStatusNote: String? = null,
    val geoPrefs: GeoPrefs = GeoPrefs(),
    val diagLogs: List<String> = emptyList(),
    val hasLocationPerm: Boolean = false,
    val hasFineLocation: Boolean = false,
    val isLocationServicesEnabled: Boolean = true,
    val locationNeedsSystemSettings: Boolean = false,
    val activeLocationProviders: String = "",
    val hasNotificationPerm: Boolean = false,
    val hasCompassSensor: Boolean = true,
    val lastMessage: String? = null
)

@HiltViewModel
class MapGpsViewModel @Inject constructor(
    private val repo: PlantRepository,
    private val localStore: PtwLocalStore,
    private val calibrationUseCase: CalibrationUseCase,
    private val hazardCheckUseCase: HazardCheckUseCase,
    val locationManager: LocationAndCompassManager
) : ViewModel() {

    private val recentFixes = mutableListOf<GpsFix>()
    private var badJumpCount = 0
    private var lastHazardTimeMs = 0L
    private var hazardHysteresis = com.example.core.math.PurePlantMath.HazardHysteresisState()
    private var lastZoneCandidate = 0
    private var lastZoneConfirmCount = 0
    private var currentConfirmedZone = 0

    private val _state = MutableStateFlow(MapGpsState())
    val state: StateFlow<MapGpsState> = _state.asStateFlow()

    init {
        viewModelScope.launch(Dispatchers.IO) {
            val cal = localStore.loadCalibration()
            val tf = calibrationUseCase.solve(cal)
            val trk = localStore.loadTrack()
            val geoPrefs = localStore.loadGeoPrefs()
            _state.update {
                it.copy(
                    calibrationPoints = cal,
                    transform = tf,
                    trackPoints = trk,
                    geoPrefs = geoPrefs,
                    hasLocationPerm = locationManager.hasLocationPermission(),
                    hasFineLocation = locationManager.hasFineLocation(),
                    isLocationServicesEnabled = locationManager.isLocationServicesEnabled(),
                    hasNotificationPerm = locationManager.hasNotificationPermission(),
                    hasCompassSensor = locationManager.hasCompassSensor()
                )
            }
        }
    }

    fun consumeMessage() {
        _state.update { it.copy(lastMessage = null) }
    }

    fun refreshPermissions() {
        val locPerm = locationManager.hasLocationPermission()
        val fine = locationManager.hasFineLocation()
        val locEnabled = locationManager.isLocationServicesEnabled()
        _state.update {
            it.copy(
                hasLocationPerm = locPerm,
                hasFineLocation = fine,
                isLocationServicesEnabled = locEnabled,
                locationNeedsSystemSettings = if (locEnabled) false else it.locationNeedsSystemSettings,
                hasNotificationPerm = locationManager.hasNotificationPermission(),
                hasCompassSensor = locationManager.hasCompassSensor()
            )
        }
    }

    fun toggleGps() {
        refreshPermissions()
        if (_state.value.gpsOn) {
            locationManager.stopGps()
            locationManager.stopBackgroundTracking()
            _state.update { it.copy(gpsOn = false, isRecording = false, activeLocationProviders = "") }
            addDiagLog("تم إيقاف GPS بواسطة المستخدم")
        } else {
            val res = locationManager.startGps(
                highAccuracy = _state.value.geoPrefs.highAccuracy,
                onFix = { onNewFix(it) },
                onLog = { addDiagLog(it) }
            )
            _state.update {
                it.copy(
                    gpsOn = res.started,
                    activeLocationProviders = res.activeProviders.joinToString(", "),
                    locationNeedsSystemSettings = res.needsLocationServices,
                    geoStatusNote = if (!res.started) res.messageAr else null,
                    lastMessage = if (!res.started) res.messageAr else null
                )
            }
        }
    }

    fun toggleCompass() {
        if (_state.value.compassOn) {
            locationManager.stopCompass()
            _state.update { it.copy(compassOn = false, compassHeading = null) }
        } else {
            val ok = locationManager.startCompass { deg ->
                _state.update { it.copy(compassHeading = deg) }
            }
            if (!ok) {
                _state.update { it.copy(geoStatusNote = "جهازك لا يدعم حساس الاتجاه.") }
            } else {
                _state.update { it.copy(compassOn = true) }
            }
        }
    }

    fun toggleRecordTrack() {
        val next = !_state.value.isRecording
        if (next && !_state.value.gpsOn) toggleGps()
        val activeNow = next && _state.value.gpsOn
        _state.update { it.copy(isRecording = activeNow) }
        if (activeNow) {
            locationManager.startBackgroundTracking(_state.value.trackPoints.size)
            addDiagLog("بدء تسجيل المسار مع خدمة الخلفية (ForegroundService)")
        } else {
            locationManager.stopBackgroundTracking()
            val snapshot = _state.value.trackPoints
            viewModelScope.launch(Dispatchers.IO) { localStore.saveTrack(snapshot) }
            addDiagLog("إيقاف تسجيل المسار وحفظ ${snapshot.size} نقطة")
        }
    }

    fun toggleFollowUser(forceOn: Boolean? = null) {
        _state.update { it.copy(followUser = forceOn ?: !it.followUser) }
    }

    fun clearTrack() {
        _state.update { it.copy(trackPoints = emptyList()) }
        viewModelScope.launch(Dispatchers.IO) { localStore.saveTrack(emptyList()) }
    }

    private fun onNewFix(rawFix: GpsFix) {
        val prev = _state.value.gpsFix
        val now = System.currentTimeMillis()

        if (prev != null && now - prev.rxTimeMs < 12_000L && prev.acc <= 25f &&
            rawFix.acc > max(45f, prev.acc * 2.5f)
        ) {
            return
        }

        val upgradingPrecision = prev != null && prev.acc > 45f && rawFix.acc <= 25f
        if (prev != null && !upgradingPrecision && now - prev.rxTimeMs < 30_000L && badJumpCount < 2) {
            val dt = max(0.5, (rawFix.timeMs - prev.timeMs) / 1000.0)
            val dd = PlantMath.distanceMeters(prev.lat, prev.lon, rawFix.lat, rawFix.lon)
            if (dd / dt > 55.0 && dd > 3.0 * max(rawFix.acc, prev.acc)) {
                badJumpCount++
                addDiagLog("قراءة مرفوضة (قفزة ${dd.toInt()} م)")
                return
            }
        }
        badJumpCount = 0

        recentFixes.add(rawFix)
        recentFixes.removeAll { it.rxTimeMs < now - 25_000L }

        val smoothedFix = if (prev != null &&
            now - prev.rxTimeMs <= 5_000L &&
            prev.acc <= 30f &&
            rawFix.acc <= 30f
        ) {
            val dd = PlantMath.distanceMeters(prev.lat, prev.lon, rawFix.lat, rawFix.lon)
            if (dd <= max(18.0, rawFix.acc * 1.5)) {
                val wNew = 1.0 / (rawFix.acc * rawFix.acc).coerceAtLeast(4f)
                val wPrev = 1.0 / (prev.acc * prev.acc).coerceAtLeast(4f)
                val alpha = (wNew / (wNew + wPrev * 0.65)).coerceIn(0.35, 1.0)
                rawFix.copy(
                    lat = prev.lat + alpha * (rawFix.lat - prev.lat),
                    lon = prev.lon + alpha * (rawFix.lon - prev.lon)
                )
            } else rawFix
        } else rawFix

        val tf = _state.value.transform
        val enriched = calibrationUseCase.reproject(smoothedFix, tf) ?: smoothedFix

        if (tf != null && enriched.wx != null && now - enriched.timeMs < 20_000L) {
            evaluateHazard(enriched, tf)
        }

        var updatedTrack = _state.value.trackPoints
        if (_state.value.isRecording && enriched.acc <= 60f) {
            val last = updatedTrack.lastOrNull()
            val shouldAdd = if (last == null) true else {
                val dd = PlantMath.distanceMeters(last.lat, last.lon, enriched.lat, enriched.lon)
                val dt = (enriched.timeMs - last.timeMs) / 1000.0
                !(dd < max(4.0, min(enriched.acc.toDouble(), 20.0) * 0.6) && dt < 30.0) &&
                    !(dt > 0 && dt < 30 && dd / dt > 55.0 && dd > 100.0)
            }
            if (shouldAdd) {
                updatedTrack = (updatedTrack + TrackPoint(enriched.timeMs, enriched.lat, enriched.lon, enriched.acc.toInt())).takeLast(10_000)
                val toSave = updatedTrack
                viewModelScope.launch(Dispatchers.IO) { localStore.saveTrack(toSave) }
            }
        }

        _state.update {
            it.copy(
                gpsFix = enriched,
                gpsCount = it.gpsCount + 1,
                trackPoints = updatedTrack
            )
        }
    }

    private fun evaluateHazard(fix: GpsFix, tf: HelmertTransform) {
        val eval = hazardCheckUseCase(repo.dataset, fix, tf)
        if (!eval.inPlantBounds) {
            if (hazardHysteresis.activeKey.isNotEmpty()) {
                hazardHysteresis = com.example.core.math.PurePlantMath.HazardHysteresisState()
                _state.update { it.copy(hazardAlertText = null) }
            }
            return
        }

        if (eval.zoneIdAtFix != currentConfirmedZone) {
            if (lastZoneCandidate == eval.zoneIdAtFix) lastZoneConfirmCount++ else {
                lastZoneCandidate = eval.zoneIdAtFix
                lastZoneConfirmCount = 1
            }
            if (lastZoneConfirmCount >= _state.value.geoPrefs.hazardConfirmCount.coerceAtLeast(1)) {
                currentConfirmedZone = eval.zoneIdAtFix
                lastZoneCandidate = 0
                lastZoneConfirmCount = 0
            }
        } else {
            lastZoneCandidate = 0
            lastZoneConfirmCount = 0
        }

        val prevKey = hazardHysteresis.activeKey
        val candidateKey = if (eval.hazardZoneId > 0 && eval.messageAr != null) {
            "${eval.hazardZoneId}:${eval.mode}"
        } else ""
        val nextState = com.example.core.math.PurePlantMath.stepHazardHysteresis(
            state = hazardHysteresis,
            candidateKey = candidateKey,
            confirmRequired = _state.value.geoPrefs.hazardConfirmCount,
            clearRequired = _state.value.geoPrefs.hazardClearCount
        )
        hazardHysteresis = nextState

        if (nextState.activeKey.isNotEmpty() && nextState.activeKey != prevKey && eval.messageAr != null) {
            _state.update { it.copy(hazardAlertText = eval.messageAr) }
            val now = System.currentTimeMillis()
            if (now - lastHazardTimeMs > 20_000L) {
                lastHazardTimeMs = now
                if (_state.value.geoPrefs.hazardVibrate) locationManager.vibrateHazard()
                if (_state.value.geoPrefs.hazardAlertNotification) {
                    locationManager.postHazardNotification("PTW — تنبيه موقع", eval.messageAr)
                }
            }
        } else if (nextState.activeKey.isEmpty() && prevKey.isNotEmpty()) {
            _state.update { it.copy(hazardAlertText = null) }
        }
    }

    fun averagedCalibrationGps(): Pair<Double, Double>? {
        val fix = _state.value.gpsFix ?: return null
        val best = recentFixes.minOfOrNull { it.acc } ?: fix.acc
        val good = recentFixes.filter { it.acc <= max(best * 2f, 12f) }
        if (good.isEmpty()) return Pair(fix.lat, fix.lon)
        var sw = 0.0
        var la = 0.0
        var lo = 0.0
        for (f in good) {
            val w = 1.0 / (f.acc * f.acc)
            sw += w
            la += f.lat * w
            lo += f.lon * w
        }
        return Pair(la / sw, lo / sw)
    }

    fun addCalibrationPoint(wx: Double, wy: Double, lat: Double, lon: Double) {
        val near = calibrationUseCase.isNearExistingPoint(_state.value.calibrationPoints, lat, lon)
        val next = _state.value.calibrationPoints + CalibrationPoint(wx, wy, lat, lon)
        val tf = calibrationUseCase.solve(next)
        val updatedFix = calibrationUseCase.reproject(_state.value.gpsFix, tf)
        _state.update {
            it.copy(
                calibrationPoints = next,
                transform = tf,
                gpsFix = updatedFix,
                geoStatusNote = if (near && next.size >= 2)
                    "⚠ النقاط متقاربة (<15 م) — تم تطبيق مقياس المخطط. أضف نقطة أبعد (≥50 م) لدقة كاملة."
                else null
            )
        }
        viewModelScope.launch(Dispatchers.IO) { localStore.saveCalibration(next) }
        if (tf != null && updatedFix != null) evaluateHazard(updatedFix, tf)
    }

    fun setSingleCalibrationPoint(wx: Double, wy: Double, lat: Double, lon: Double) {
        val next = listOf(CalibrationPoint(wx, wy, lat, lon))
        val tf = calibrationUseCase.solve(next)
        val updatedFix = calibrationUseCase.reproject(_state.value.gpsFix, tf)
        _state.update {
            it.copy(
                calibrationPoints = next,
                transform = tf,
                gpsFix = updatedFix,
                geoStatusNote = null,
                lastMessage = "تمت معايرة الخريطة على موقعك الحالي"
            )
        }
        viewModelScope.launch(Dispatchers.IO) { localStore.saveCalibration(next) }
        if (tf != null && updatedFix != null) evaluateHazard(updatedFix, tf)
    }

    fun removeCalibrationPoint(index: Int) {
        val next = _state.value.calibrationPoints.toMutableList().apply {
            if (index in indices) removeAt(index)
        }
        val tf = calibrationUseCase.solve(next)
        val updatedFix = calibrationUseCase.reproject(_state.value.gpsFix, tf)
        _state.update { it.copy(calibrationPoints = next, transform = tf, gpsFix = updatedFix) }
        viewModelScope.launch(Dispatchers.IO) { localStore.saveCalibration(next) }
    }

    fun resetCalibrationToReference() {
        val next = calibrationUseCase.defaultReferenceList()
        val tf = calibrationUseCase.solve(next)
        val updatedFix = calibrationUseCase.reproject(_state.value.gpsFix, tf)
        _state.update {
            it.copy(
                calibrationPoints = next,
                transform = tf,
                gpsFix = updatedFix,
                geoStatusNote = null,
                lastMessage = "تم ضبط المرجع على جملون / بناية الاستراحة"
            )
        }
        viewModelScope.launch(Dispatchers.IO) { localStore.saveCalibration(next) }
        if (tf != null && updatedFix != null) evaluateHazard(updatedFix, tf)
    }

    fun clearCalibration() {
        val updatedFix = calibrationUseCase.reproject(_state.value.gpsFix, null)
        _state.update {
            it.copy(
                calibrationPoints = emptyList(),
                transform = null,
                gpsFix = updatedFix,
                hazardAlertText = null,
                geoStatusNote = null
            )
        }
        viewModelScope.launch(Dispatchers.IO) { localStore.saveCalibration(emptyList()) }
    }

    fun updateGeoPrefs(newPrefs: GeoPrefs) {
        val restartGps = _state.value.gpsOn && newPrefs.highAccuracy != _state.value.geoPrefs.highAccuracy
        _state.update { it.copy(geoPrefs = newPrefs) }
        viewModelScope.launch(Dispatchers.IO) { localStore.saveGeoPrefs(newPrefs) }
        if (restartGps) {
            val res = locationManager.startGps(
                highAccuracy = newPrefs.highAccuracy,
                onFix = { onNewFix(it) },
                onLog = { addDiagLog(it) }
            )
            _state.update {
                it.copy(
                    gpsOn = res.started,
                    activeLocationProviders = res.activeProviders.joinToString(", "),
                    locationNeedsSystemSettings = res.needsLocationServices
                )
            }
        }
    }

    fun addDiagLog(msg: String) {
        com.example.core.diagnostics.CrashAndDiagLogger.info("GPS", msg)
        val timeStr = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date())
        _state.update { st ->
            st.copy(diagLogs = (st.diagLogs + "[$timeStr] $msg").takeLast(120))
        }
    }

    fun clearDiagLogs() {
        com.example.core.diagnostics.CrashAndDiagLogger.clearAll()
        _state.update { it.copy(diagLogs = emptyList()) }
    }

    override fun onCleared() {
        super.onCleared()
        locationManager.stopGps()
        locationManager.stopCompass()
        locationManager.stopBackgroundTracking()
    }
}
