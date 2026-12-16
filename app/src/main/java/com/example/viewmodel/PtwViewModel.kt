package com.example.viewmodel

import android.app.Application
import android.graphics.Bitmap
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.*
import com.example.sensors.LocationAndCompassManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

data class LightboxState(
    val albumId: String,
    val title: String,
    val photos: List<PhotoItem>,
    val index: Int
)

data class QuizState(
    val questions: List<ZoneInfo> = emptyList(),
    val optionsByQuestion: List<List<ZoneInfo>> = emptyList(),
    val currentIndex: Int = 0,
    val score: Int = 0,
    val selectedOptionZoneId: Int? = null,
    val finished: Boolean = false
)

data class PtwUiState(
    val isReady: Boolean = false,
    val currentSection: AppSection = AppSection.MODEL_3D,
    val selectedZoneId: Int? = null,
    val selectedEquipmentIndex: Int? = null,
    val modalZoneId: Int? = null,
    val modalSelectedEqIndex: Int? = null,
    val modalInterZoneKey: String? = null,
    val lightbox: LightboxState? = null,
    // Register & Audit
    val equipmentRows: List<EquipmentRecord> = emptyList(),
    val activeModels3d: List<Model3DItem> = emptyList(),
    val registerLogs: List<RegisterChangeLog> = emptyList(),
    val auditSummary: AuditSummary? = null,
    // Map & GPS
    val mapSelectedZoneId: Int = 0,
    val mapSelectedEqIndex: Int = -1,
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
    // Permissions & Location Services snapshot
    val hasLocationPerm: Boolean = false,
    val hasFineLocation: Boolean = false,
    val isLocationServicesEnabled: Boolean = true,
    val locationNeedsSystemSettings: Boolean = false,
    val activeLocationProviders: String = "",
    val hasNotificationPerm: Boolean = false,
    val hasCompassSensor: Boolean = true,
    // Checklists & Quiz
    val checkedItems: Set<String> = emptySet(),
    val quizState: QuizState = QuizState(),
    val toastMessage: String? = null
)

class PtwViewModel(app: Application) : AndroidViewModel(app) {
    private val repo = PlantRepository(app)
    val locationManager = LocationAndCompassManager(app)

    lateinit var dataset: PlantDataset
        private set
    var mapBitmap: Bitmap? = null
        private set

    private var registerOverlay = PlantRepository.RegisterOverlay()
    private val recentFixes = mutableListOf<GpsFix>()
    private var badJumpCount = 0
    private var lastHazardTimeMs = 0L
    private var lastHazardKey = ""
    private var hazardMissCount = 0
    private var lastZoneCandidate = 0
    private var lastZoneConfirmCount = 0
    private var currentConfirmedZone = 0

    private val _uiState = MutableStateFlow(PtwUiState())
    val uiState: StateFlow<PtwUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch(Dispatchers.IO) {
            dataset = repo.dataset
            mapBitmap = repo.loadMapBitmap()
            registerOverlay = repo.loadRegisterOverlay()
            val cal = repo.loadCalibration()
            val tf = PlantMath.solveCalibration(cal)
            val trk = repo.loadTrack()
            val geoPrefs = repo.loadGeoPrefs()
            val checked = repo.loadCheckedItems()

            val (rows, activeModels, audit) = buildRegisterAndAudit()
            val quiz = buildNewQuiz(dataset.zones)

            _uiState.update {
                it.copy(
                    isReady = true,
                    equipmentRows = rows,
                    activeModels3d = activeModels,
                    registerLogs = registerOverlay.logs.reversed(),
                    auditSummary = audit,
                    calibrationPoints = cal,
                    transform = tf,
                    trackPoints = trk,
                    geoPrefs = geoPrefs,
                    checkedItems = checked,
                    quizState = quiz,
                    hasLocationPerm = locationManager.hasLocationPermission(),
                    hasFineLocation = locationManager.hasFineLocation(),
                    isLocationServicesEnabled = locationManager.isLocationServicesEnabled(),
                    hasNotificationPerm = locationManager.hasNotificationPermission(),
                    hasCompassSensor = locationManager.hasCompassSensor()
                )
            }
        }
    }

    fun englishOf(arText: String): String? = repo.englishOf(arText)

    fun refreshPermissions() {
        val locPerm = locationManager.hasLocationPermission()
        val fine = locationManager.hasFineLocation()
        val locEnabled = locationManager.isLocationServicesEnabled()
        _uiState.update {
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

    fun navigateTo(section: AppSection) {
        _uiState.update { it.copy(currentSection = section) }
        if (section == AppSection.PERMISSIONS) refreshPermissions()
    }

    fun selectZoneIn3D(zoneId: Int?, eqIndex: Int? = null, openModal: Boolean = true) {
        _uiState.update {
            it.copy(
                selectedZoneId = zoneId,
                selectedEquipmentIndex = eqIndex,
                modalZoneId = if (openModal) zoneId else it.modalZoneId,
                modalSelectedEqIndex = if (openModal) eqIndex else it.modalSelectedEqIndex
            )
        }
    }

    fun focusMapZone(zoneId: Int, eqIndex: Int = -1, openModal: Boolean = true) {
        _uiState.update {
            it.copy(
                currentSection = AppSection.MAP_GPS,
                mapSelectedZoneId = zoneId,
                mapSelectedEqIndex = eqIndex,
                modalZoneId = if (openModal && zoneId > 0) zoneId else null,
                modalSelectedEqIndex = if (eqIndex >= 0) eqIndex else null
            )
        }
    }

    fun selectMapEquipment(eqIndex: Int) {
        _uiState.update { it.copy(mapSelectedEqIndex = eqIndex) }
    }

    fun openZoneModal(zoneId: Int, eqIndex: Int? = null) {
        _uiState.update {
            it.copy(
                modalZoneId = zoneId,
                modalSelectedEqIndex = eqIndex,
                modalInterZoneKey = null
            )
        }
    }

    fun openInterZoneModal(key: String) {
        _uiState.update {
            it.copy(
                modalInterZoneKey = key,
                modalZoneId = null
            )
        }
    }

    fun closeModals() {
        _uiState.update {
            it.copy(modalZoneId = null, modalSelectedEqIndex = null, modalInterZoneKey = null)
        }
    }

    fun openLightbox(albumId: String, index: Int) {
        val photos = dataset.zonePhotos[albumId.toIntOrNull()]
            ?: dataset.interZoneGalleries[albumId]?.photos
            ?: return
        if (photos.isEmpty()) return
        val title = albumId.toIntOrNull()?.let { zid ->
            val zName = dataset.zones.firstOrNull { it.id == zid }?.nameAr ?: ""
            "المنطقة $zid — $zName"
        } ?: dataset.interZoneGalleries[albumId]?.titleAr ?: ""
        _uiState.update {
            it.copy(
                lightbox = LightboxState(
                    albumId = albumId,
                    title = title,
                    photos = photos,
                    index = index.coerceIn(0, photos.lastIndex)
                )
            )
        }
    }

    fun setLightboxIndex(index: Int) {
        _uiState.update { st ->
            val lb = st.lightbox ?: return@update st
            if (lb.photos.isEmpty()) return@update st
            val wrapped = ((index % lb.photos.size) + lb.photos.size) % lb.photos.size
            st.copy(lightbox = lb.copy(index = wrapped))
        }
    }

    fun closeLightbox() {
        _uiState.update { it.copy(lightbox = null) }
    }

    fun consumeToast() {
        _uiState.update { it.copy(toastMessage = null) }
    }

    private fun buildRegisterAndAudit(): Triple<List<EquipmentRecord>, List<Model3DItem>, AuditSummary> {
        val linkedSet = dataset.models3d.map { it.eqIndex }.filter { it >= 0 }.toSet()
        val rows = mutableListOf<EquipmentRecord>()

        dataset.originalEquipment.forEach { orig ->
            val ov = registerOverlay.edited[orig.index]
            val cur = ov ?: orig
            val isMod = ov != null && (ov.pos != orig.pos || ov.tag != orig.tag || ov.desc != orig.desc || ov.areaId != orig.areaId)
            rows.add(
                cur.copy(
                    index = orig.index,
                    isDeleted = registerOverlay.deleted.contains(orig.index),
                    isModified = isMod,
                    hasModel = linkedSet.contains(orig.index)
                )
            )
        }
        registerOverlay.added.forEachIndexed { idx, addRec ->
            rows.add(addRec.copy(isAdded = true, addedIdx = idx, hasModel = false))
        }

        val activeModels = dataset.models3d.map { m ->
            val mo = if (m.eqIndex >= 0) registerOverlay.modelOverrides[m.eqIndex] else null
            if (mo != null) m.copy(a = mo.a, b = mo.b, rot = mo.rot) else m
        }

        val activeForAudit = rows.filter { !it.isDeleted }
        val audit = PlantMath.buildAudit(dataset, activeForAudit, activeModels)
        return Triple(rows, activeModels, audit)
    }

    private fun isoNow(): String {
        val sdf = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US)
        sdf.timeZone = TimeZone.getTimeZone("UTC")
        return sdf.format(Date())
    }

    private fun persistAndRefreshRegister() {
        repo.saveRegisterOverlay(registerOverlay)
        val (rows, activeModels, audit) = buildRegisterAndAudit()
        _uiState.update {
            it.copy(
                equipmentRows = rows,
                activeModels3d = activeModels,
                registerLogs = registerOverlay.logs.reversed(),
                auditSummary = audit
            )
        }
    }

    fun isDuplicatePos(pos: String, skipOrigIdx: Int = -1, skipAddedIdx: Int = -1): Boolean {
        val currentRows = _uiState.value.equipmentRows
        return currentRows.any { r ->
            if (!r.isAdded && r.index == skipOrigIdx) false
            else if (r.isAdded && r.addedIdx == skipAddedIdx) false
            else r.pos.equals(pos, ignoreCase = false)
        }
    }

    fun addEquipment(pos: String, tag: String, desc: String, areaId: Int, reason: String) {
        registerOverlay.added.add(
            EquipmentRecord(index = -1, pos = pos.trim(), tag = tag.trim(), desc = desc.trim(), areaId = areaId, isAdded = true)
        )
        registerOverlay.logs.add(
            RegisterChangeLog(isoNow(), "إضافة", pos.trim(), "$tag — $desc — منطقة $areaId", reason.trim())
        )
        persistAndRefreshRegister()
        _uiState.update { it.copy(toastMessage = "تمت إضافة المعدة POS ${pos.trim()}") }
    }

    fun editEquipment(record: EquipmentRecord, pos: String, tag: String, desc: String, areaId: Int, reason: String) {
        val diffs = mutableListOf<String>()
        if (record.pos != pos) diffs.add("pos: ${record.pos} → $pos")
        if (record.tag != tag) diffs.add("tag: ${record.tag} → $tag")
        if (record.desc != desc) diffs.add("desc: ${record.desc} → $desc")
        if (record.areaId != areaId) diffs.add("area: ${record.areaId} → $areaId")
        val diffText = diffs.joinToString(" ; ") +
            if (!record.isAdded && record.areaId != areaId) " — موقع المجسم لم يُنقل" else ""

        if (record.isAdded) {
            registerOverlay.added[record.addedIdx] = record.copy(pos = pos, tag = tag, desc = desc, areaId = areaId)
        } else {
            registerOverlay.edited[record.index] = record.copy(pos = pos, tag = tag, desc = desc, areaId = areaId)
        }
        registerOverlay.logs.add(
            RegisterChangeLog(isoNow(), if (record.isAdded) "تعديل (مضافة)" else "تعديل", pos, diffText, reason.trim())
        )
        persistAndRefreshRegister()
        _uiState.update { it.copy(toastMessage = "تم حفظ التعديل") }
    }

    fun toggleDeleteEquipment(record: EquipmentRecord, reason: String) {
        if (record.isAdded) {
            registerOverlay.added.removeAt(record.addedIdx)
            registerOverlay.logs.add(
                RegisterChangeLog(isoNow(), "حذف", record.pos, "حذف معدة مضافة", reason.trim())
            )
        } else if (record.isDeleted) {
            registerOverlay.deleted.remove(record.index)
            registerOverlay.logs.add(
                RegisterChangeLog(isoNow(), "استرجاع", record.pos, "إلغاء الحذف", reason.trim())
            )
        } else {
            registerOverlay.deleted.add(record.index)
            registerOverlay.logs.add(
                RegisterChangeLog(isoNow(), "حذف", record.pos, "إلغاء في السجل (المجسم باقٍ)", reason.trim())
            )
        }
        persistAndRefreshRegister()
    }

    fun updateModelDimensions(eqIndex: Int, pos: String, oldA: Float, oldB: Float, a: Float, b: Float, rotDeg: Float, reason: String) {
        val rotRad = (rotDeg * PI / 180.0).toFloat()
        registerOverlay.modelOverrides[eqIndex] = ModelOverride(a, b, rotRad)
        registerOverlay.logs.add(
            RegisterChangeLog(
                isoNow(),
                "تعديل المجسم",
                pos,
                "الأبعاد ${oldA}×${oldB} → ${a}×${b} ، الدوران ${rotDeg.toInt()}°",
                reason.trim()
            )
        )
        persistAndRefreshRegister()
        _uiState.update { it.copy(toastMessage = "تم تحديث أبعاد المجسم ثلاثي الأبعاد") }
    }

    fun restoreRegisterBaseline(reason: String) {
        val newLogs = registerOverlay.logs.toMutableList()
        newLogs.add(RegisterChangeLog(isoNow(), "استعادة الأصل", "-", "إلغاء كل التعديلات", reason.trim()))
        registerOverlay = PlantRepository.RegisterOverlay(logs = newLogs)
        persistAndRefreshRegister()
        _uiState.update { it.copy(toastMessage = "تمت استعادة السجل الأصلي") }
    }

    fun importRegisterRows(rawRows: List<List<String>>, reason: String) {
        if (rawRows.size < 2) {
            _uiState.update { it.copy(toastMessage = "الملف فارغ") }
            return
        }
        var headerIdx = -1
        var cPos = -1
        var cTag = -1
        var cDesc = -1
        var cArea = -1
        var cStat = -1

        for (r in 0 until min(6, rawRows.size)) {
            val h = rawRows[r].map { it.trim().lowercase(Locale.ROOT) }
            val p = h.indexOfFirst { it in listOf("pos", "pos.", "item", "رقم pos", "الموضع") }
            val t = h.indexOfFirst { it in listOf("tag", "tag no", "tag no.", "الوسم") }
            if (p >= 0 || t >= 0) {
                headerIdx = r
                cPos = p
                cTag = t
                cDesc = h.indexOfFirst { it in listOf("description", "desc", "الوصف") }
                cArea = h.indexOfFirst { it in listOf("area", "zone", "م", "المنطقة") }
                cStat = h.indexOfFirst { it in listOf("record status", "status", "الحالة") }
                break
            }
        }
        if (headerIdx < 0 || cPos < 0 || cTag < 0 || cArea < 0) {
            _uiState.update { it.copy(toastMessage = "تعذّر العثور على أعمدة POS وTag وArea") }
            return
        }

        val origByPos = dataset.originalEquipment.associateBy { it.pos }
        var nEdit = 0
        var nAdd = 0
        var nDel = 0

        for (r in (headerIdx + 1) until rawRows.size) {
            val row = rawRows[r]
            val pos = row.getOrNull(cPos)?.trim() ?: ""
            val tag = row.getOrNull(cTag)?.trim() ?: ""
            val desc = if (cDesc >= 0) row.getOrNull(cDesc)?.trim() ?: "" else ""
            val area = row.getOrNull(cArea)?.trim()?.toIntOrNull() ?: -1
            val st = if (cStat >= 0) row.getOrNull(cStat)?.trim()?.lowercase(Locale.ROOT) ?: "" else ""
            if (pos.isEmpty() || area !in 1..29) continue

            val orig = origByPos[pos]
            if (orig != null) {
                if (st.contains("deleted") || st.contains("ملغ")) {
                    if (!registerOverlay.deleted.contains(orig.index)) {
                        registerOverlay.deleted.add(orig.index)
                        nDel++
                    }
                } else {
                    if (registerOverlay.deleted.remove(orig.index)) nEdit++
                    val cur = registerOverlay.edited[orig.index] ?: orig
                    if (cur.tag != tag || (cDesc >= 0 && cur.desc != desc) || cur.areaId != area) {
                        registerOverlay.edited[orig.index] = orig.copy(
                            pos = pos,
                            tag = tag.ifEmpty { cur.tag },
                            desc = if (cDesc >= 0) desc else cur.desc,
                            areaId = area
                        )
                        nEdit++
                    }
                }
            } else {
                val addIdx = registerOverlay.added.indexOfFirst { it.pos == pos }
                if (addIdx >= 0) {
                    if (st.contains("deleted") || st.contains("ملغ")) {
                        registerOverlay.added.removeAt(addIdx)
                        nDel++
                    } else {
                        val cur = registerOverlay.added[addIdx]
                        registerOverlay.added[addIdx] = cur.copy(tag = tag, desc = desc, areaId = area)
                        nEdit++
                    }
                } else if (!st.contains("deleted") && !st.contains("ملغ") && tag.isNotEmpty()) {
                    registerOverlay.added.add(
                        EquipmentRecord(-1, pos, tag, desc, area, isAdded = true)
                    )
                    nAdd++
                }
            }
        }
        registerOverlay.logs.add(
            RegisterChangeLog(isoNow(), "استيراد ملف", "-", "تعديل $nEdit · إضافة $nAdd · حذف $nDel", reason.trim())
        )
        persistAndRefreshRegister()
        _uiState.update { it.copy(toastMessage = "استيراد: تعديل $nEdit · إضافة $nAdd · حذف $nDel") }
    }

    // --- GPS, Compass & Calibration ---
    fun toggleGps() {
        refreshPermissions()
        if (_uiState.value.gpsOn) {
            locationManager.stopGps()
            _uiState.update {
                it.copy(gpsOn = false, isRecording = false, activeLocationProviders = "")
            }
            addDiagLog("تم إيقاف GPS بواسطة المستخدم")
        } else {
            val res = locationManager.startGps(
                highAccuracy = _uiState.value.geoPrefs.highAccuracy,
                onFix = { onNewFix(it) },
                onLog = { addDiagLog(it) }
            )
            _uiState.update {
                it.copy(
                    gpsOn = res.started,
                    activeLocationProviders = res.activeProviders.joinToString(", "),
                    locationNeedsSystemSettings = res.needsLocationServices,
                    geoStatusNote = if (!res.started) res.messageAr else null,
                    toastMessage = if (!res.started) res.messageAr else null
                )
            }
        }
    }

    fun toggleCompass() {
        if (_uiState.value.compassOn) {
            locationManager.stopCompass()
            _uiState.update { it.copy(compassOn = false, compassHeading = null) }
        } else {
            val ok = locationManager.startCompass { deg ->
                _uiState.update { it.copy(compassHeading = deg) }
            }
            if (!ok) {
                _uiState.update { it.copy(geoStatusNote = "جهازك لا يدعم حساس الاتجاه.") }
            } else {
                _uiState.update { it.copy(compassOn = true) }
            }
        }
    }

    fun toggleRecordTrack() {
        val next = !_uiState.value.isRecording
        if (next && !_uiState.value.gpsOn) {
            toggleGps()
        }
        _uiState.update { it.copy(isRecording = next) }
        if (!next) repo.saveTrack(_uiState.value.trackPoints)
    }

    fun toggleFollowUser(forceOn: Boolean? = null) {
        _uiState.update { it.copy(followUser = forceOn ?: !it.followUser) }
    }

    fun clearTrack() {
        repo.saveTrack(emptyList())
        _uiState.update { it.copy(trackPoints = emptyList()) }
    }

    private fun onNewFix(rawFix: GpsFix) {
        val prev = _uiState.value.gpsFix
        val now = System.currentTimeMillis()

        // Ignore degraded coarse spikes (e.g., cell/network 300m fix arriving right after crisp GPS)
        if (prev != null && now - prev.rxTimeMs < 12_000L && prev.acc <= 25f &&
            rawFix.acc > max(45f, prev.acc * 2.5f)
        ) {
            return
        }

        // Reject impossible velocity jumps unless upgrading from an imprecise initial fix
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

        // Smooth minor stationary jitter without lagging real walking/driving motion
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

        val tf = _uiState.value.transform
        val worldCoords = tf?.let { PlantMath.toWorld(smoothedFix.lat, smoothedFix.lon, it) }
        val enriched = smoothedFix.copy(wx = worldCoords?.first, wy = worldCoords?.second)

        if (tf != null && worldCoords != null && now - enriched.timeMs < 20_000L) {
            checkHazardAndZone(enriched, tf)
        }

        var updatedTrack = _uiState.value.trackPoints
        if (_uiState.value.isRecording && enriched.acc <= 60f) {
            val last = updatedTrack.lastOrNull()
            val shouldAdd = if (last == null) true else {
                val dd = PlantMath.distanceMeters(last.lat, last.lon, enriched.lat, enriched.lon)
                val dt = (enriched.timeMs - last.timeMs) / 1000.0
                !(dd < max(4.0, min(enriched.acc.toDouble(), 20.0) * 0.6) && dt < 30.0) &&
                    !(dt > 0 && dt < 30 && dd / dt > 55.0 && dd > 100.0)
            }
            if (shouldAdd) {
                updatedTrack = (updatedTrack + TrackPoint(enriched.timeMs, enriched.lat, enriched.lon, enriched.acc.toInt())).takeLast(10_000)
                repo.saveTrack(updatedTrack)
            }
        }

        _uiState.update {
            it.copy(
                gpsFix = enriched,
                gpsCount = it.gpsCount + 1,
                trackPoints = updatedTrack
            )
        }
    }

    private fun reprojectFix(fix: GpsFix?, tf: HelmertTransform?): GpsFix? {
        if (fix == null) return null
        val wc = tf?.let { PlantMath.toWorld(fix.lat, fix.lon, it) }
        return fix.copy(wx = wc?.first, wy = wc?.second)
    }

    private fun checkHazardAndZone(fix: GpsFix, tf: HelmertTransform) {
        val wxD = fix.wx ?: return
        val wyD = fix.wy ?: return
        if (!PlantMath.isInsidePlantBounds(wxD, wyD)) {
            if (lastHazardKey.isNotEmpty()) {
                lastHazardKey = ""
                _uiState.update { it.copy(hazardAlertText = null) }
            }
            return
        }
        val wx = wxD.toFloat()
        val wy = wyD.toFloat()
        if (fix.acc > 80f) return

        val z = PlantMath.zoneAt(wx, wy, dataset.zonePolygons)
        if (z != currentConfirmedZone) {
            if (lastZoneCandidate == z) lastZoneConfirmCount++ else {
                lastZoneCandidate = z
                lastZoneConfirmCount = 1
            }
            if (lastZoneConfirmCount >= 2) {
                currentConfirmedZone = z
                lastZoneCandidate = 0
                lastZoneConfirmCount = 0
            }
        } else {
            lastZoneCandidate = 0
            lastZoneConfirmCount = 0
        }

        val ppm = kotlin.math.hypot(tf.p, tf.q).toFloat()
        val r = min(fix.acc, 60f) * ppm
        var hz = 0
        var mode = 0
        for ((hzId, _) in dataset.hazards) {
            if (mode == 2) break
            val zp = dataset.zonePolygons[hzId] ?: continue
            val poly = PlantMath.mapPolygon(zp)
            if (PlantMath.pointInPolygon(wx, wy, poly)) {
                hz = hzId
                mode = 2
                break
            }
            if (mode == 0 && fix.acc >= 5f) {
                for (k in 0 until 8) {
                    val a = k * PI / 4.0
                    if (PlantMath.pointInPolygon(wx + r * cos(a).toFloat(), wy + r * sin(a).toFloat(), poly)) {
                        hz = hzId
                        mode = 1
                        break
                    }
                }
            }
        }

        if (hz > 0) {
            hazardMissCount = 0
            val key = "$hz:$mode"
            if (key != lastHazardKey) {
                lastHazardKey = key
                val zName = dataset.zones.getOrNull(hz - 1)?.nameAr ?: "منطقة $hz"
                val msg = if (mode == 2) "تنبيه: ${dataset.hazards[hz]}"
                else "تنبيه: قد تكون قرب «$zName» (دقة GPS ±${fix.acc.toInt()} م). ${dataset.hazards[hz]}"
                _uiState.update { it.copy(hazardAlertText = msg) }
                val now = System.currentTimeMillis()
                if (now - lastHazardTimeMs > 20_000L) {
                    lastHazardTimeMs = now
                    if (_uiState.value.geoPrefs.hazardVibrate) locationManager.vibrateHazard()
                    if (_uiState.value.geoPrefs.hazardAlertNotification) {
                        locationManager.postHazardNotification("PTW — تنبيه موقع", msg)
                    }
                }
            }
        } else if (lastHazardKey.isNotEmpty() && ++hazardMissCount >= 3) {
            lastHazardKey = ""
            _uiState.update { it.copy(hazardAlertText = null) }
        }
    }

    fun averagedCalibrationGps(): Pair<Double, Double>? {
        val fix = _uiState.value.gpsFix ?: return null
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
        val near = _uiState.value.calibrationPoints.any {
            PlantMath.distanceMeters(it.lat, it.lon, lat, lon) < 15.0
        }
        val next = _uiState.value.calibrationPoints + CalibrationPoint(wx, wy, lat, lon)
        repo.saveCalibration(next)
        val tf = PlantMath.solveCalibration(next)
        val updatedFix = reprojectFix(_uiState.value.gpsFix, tf)
        _uiState.update {
            it.copy(
                calibrationPoints = next,
                transform = tf,
                gpsFix = updatedFix,
                geoStatusNote = if (near && next.size >= 2)
                    "⚠ النقاط متقاربة (<15 م) — تم تطبيق مقياس المخطط. أضف نقطة أبعد (≥50 م) لدقة كاملة."
                else null
            )
        }
        if (tf != null && updatedFix != null) {
            checkHazardAndZone(updatedFix, tf)
        }
    }

    fun setSingleCalibrationPoint(wx: Double, wy: Double, lat: Double, lon: Double) {
        val next = listOf(CalibrationPoint(wx, wy, lat, lon))
        repo.saveCalibration(next)
        val tf = PlantMath.solveCalibration(next)
        val updatedFix = reprojectFix(_uiState.value.gpsFix, tf)
        _uiState.update {
            it.copy(
                calibrationPoints = next,
                transform = tf,
                gpsFix = updatedFix,
                geoStatusNote = null,
                toastMessage = "تمت معايرة الخريطة على موقعك الحالي"
            )
        }
        if (tf != null && updatedFix != null) {
            checkHazardAndZone(updatedFix, tf)
        }
    }

    fun removeCalibrationPoint(index: Int) {
        val next = _uiState.value.calibrationPoints.toMutableList().apply {
            if (index in indices) removeAt(index)
        }
        repo.saveCalibration(next)
        val tf = PlantMath.solveCalibration(next)
        val updatedFix = reprojectFix(_uiState.value.gpsFix, tf)
        _uiState.update { it.copy(calibrationPoints = next, transform = tf, gpsFix = updatedFix) }
    }

    fun resetCalibrationToReference() {
        val next = listOf(PlantMath.DEFAULT_REFERENCE_POINT)
        repo.saveCalibration(next)
        val tf = PlantMath.solveCalibration(next)
        val updatedFix = reprojectFix(_uiState.value.gpsFix, tf)
        _uiState.update {
            it.copy(
                calibrationPoints = next,
                transform = tf,
                gpsFix = updatedFix,
                geoStatusNote = null,
                toastMessage = "تم ضبط المرجع على جملون / بناية الاستراحة"
            )
        }
        if (tf != null && updatedFix != null) {
            checkHazardAndZone(updatedFix, tf)
        }
    }

    fun clearCalibration() {
        repo.saveCalibration(emptyList())
        val updatedFix = reprojectFix(_uiState.value.gpsFix, null)
        _uiState.update {
            it.copy(
                calibrationPoints = emptyList(),
                transform = null,
                gpsFix = updatedFix,
                hazardAlertText = null,
                geoStatusNote = null
            )
        }
    }

    fun updateGeoPrefs(newPrefs: GeoPrefs) {
        val restartGps = _uiState.value.gpsOn && newPrefs.highAccuracy != _uiState.value.geoPrefs.highAccuracy
        repo.saveGeoPrefs(newPrefs)
        _uiState.update { it.copy(geoPrefs = newPrefs) }
        if (restartGps) {
            val res = locationManager.startGps(
                highAccuracy = newPrefs.highAccuracy,
                onFix = { onNewFix(it) },
                onLog = { addDiagLog(it) }
            )
            _uiState.update {
                it.copy(
                    gpsOn = res.started,
                    activeLocationProviders = res.activeProviders.joinToString(", "),
                    locationNeedsSystemSettings = res.needsLocationServices
                )
            }
        }
    }

    fun addDiagLog(msg: String) {
        val timeStr = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date())
        _uiState.update { st ->
            st.copy(diagLogs = (st.diagLogs + "[$timeStr] $msg").takeLast(120))
        }
    }

    fun clearDiagLogs() {
        _uiState.update { it.copy(diagLogs = emptyList()) }
    }

    fun toggleChecklistItem(key: String) {
        val next = _uiState.value.checkedItems.toMutableSet()
        if (!next.add(key)) next.remove(key)
        repo.saveCheckedItems(next)
        _uiState.update { it.copy(checkedItems = next) }
    }

    // --- Quiz ---
    private fun buildNewQuiz(zones: List<ZoneInfo>): QuizState {
        val picked = zones.shuffled().take(10)
        val options = picked.map { q ->
            (listOf(q) + zones.filter { it.id != q.id }.shuffled().take(3)).shuffled()
        }
        return QuizState(questions = picked, optionsByQuestion = options)
    }

    fun startNewQuiz() {
        _uiState.update { it.copy(quizState = buildNewQuiz(dataset.zones)) }
    }

    fun answerQuiz(zoneId: Int) {
        val cur = _uiState.value.quizState
        if (cur.finished || cur.selectedOptionZoneId != null) return
        val q = cur.questions.getOrNull(cur.currentIndex) ?: return
        val isCorrect = q.id == zoneId
        _uiState.update {
            it.copy(
                quizState = cur.copy(
                    selectedOptionZoneId = zoneId,
                    score = if (isCorrect) cur.score + 1 else cur.score
                )
            )
        }
    }

    fun nextQuizQuestion() {
        val cur = _uiState.value.quizState
        val nextIdx = cur.currentIndex + 1
        if (nextIdx >= cur.questions.size) {
            _uiState.update { it.copy(quizState = cur.copy(finished = true, selectedOptionZoneId = null)) }
        } else {
            _uiState.update { it.copy(quizState = cur.copy(currentIndex = nextIdx, selectedOptionZoneId = null)) }
        }
    }

    override fun onCleared() {
        super.onCleared()
        locationManager.stopGps()
        locationManager.stopCompass()
    }
}
