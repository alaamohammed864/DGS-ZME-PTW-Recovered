package com.example.viewmodel

import android.graphics.Bitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.AppSection
import com.example.data.AuditSummary
import com.example.data.CalibrationPoint
import com.example.data.DatasetValidationReport
import com.example.data.EquipmentRecord
import com.example.data.GeoPrefs
import com.example.data.GpsFix
import com.example.data.HelmertTransform
import com.example.data.Model3DItem
import com.example.data.PhotoItem
import com.example.data.PlantDataset
import com.example.data.PlantRepository
import com.example.data.RegisterChangeLog
import com.example.data.TrackPoint
import com.example.data.ZoneInfo
import com.example.data.local.PtwLocalStore
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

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

data class AppShellState(
    val isReady: Boolean = false,
    val appLanguage: String = "ar",
    val validationReport: DatasetValidationReport? = null,
    val currentSection: AppSection = AppSection.MODEL_3D,
    val selectedZoneId: Int? = null,
    val selectedEquipmentIndex: Int? = null,
    val mapSelectedZoneId: Int = 0,
    val mapSelectedEqIndex: Int = -1,
    val modalZoneId: Int? = null,
    val modalSelectedEqIndex: Int? = null,
    val modalInterZoneKey: String? = null,
    val lightbox: LightboxState? = null,
    val toastMessage: String? = null
)

/**
 * Legacy composite UI snapshot kept for screens that accept PtwUiState (Map2DScreen, PermissionsSettingsScreen).
 * Sourced from the four focused HiltViewModels: PtwViewModel, MapGpsViewModel, RegisterAuditViewModel, SafetyQuizViewModel.
 */
data class PtwUiState(
    val isReady: Boolean = false,
    val currentSection: AppSection = AppSection.MODEL_3D,
    val selectedZoneId: Int? = null,
    val selectedEquipmentIndex: Int? = null,
    val modalZoneId: Int? = null,
    val modalSelectedEqIndex: Int? = null,
    val modalInterZoneKey: String? = null,
    val lightbox: LightboxState? = null,
    val equipmentRows: List<EquipmentRecord> = emptyList(),
    val activeModels3d: List<Model3DItem> = emptyList(),
    val registerLogs: List<RegisterChangeLog> = emptyList(),
    val auditSummary: AuditSummary? = null,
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
    val hasLocationPerm: Boolean = false,
    val hasFineLocation: Boolean = false,
    val isLocationServicesEnabled: Boolean = true,
    val locationNeedsSystemSettings: Boolean = false,
    val activeLocationProviders: String = "",
    val hasNotificationPerm: Boolean = false,
    val hasCompassSensor: Boolean = true,
    val checkedItems: Set<String> = emptySet(),
    val quizState: QuizState = QuizState(),
    val toastMessage: String? = null
)

/**
 * Slimmed App-Shell HiltViewModel handling dataset loading, validation report, language preference,
 * navigation, deep links (`dgszme://zone/<id>`), zone modals, and photo lightbox.
 */
@HiltViewModel
class PtwViewModel @Inject constructor(
    private val repo: PlantRepository,
    private val localStore: PtwLocalStore
) : ViewModel() {

    lateinit var dataset: PlantDataset
        private set
    var mapBitmap: Bitmap? = null
        private set

    private var pendingDeepLinkZoneId: Int? = null

    private val _shellState = MutableStateFlow(AppShellState())
    val shellState: StateFlow<AppShellState> = _shellState.asStateFlow()

    init {
        viewModelScope.launch(Dispatchers.IO) {
            dataset = repo.dataset
            mapBitmap = repo.loadMapBitmap()
            val lang = localStore.loadAppLanguage()
            val report = repo.validationReport

            val pendingZid = pendingDeepLinkZoneId?.takeIf { zid -> dataset.zones.any { it.id == zid } }
            pendingDeepLinkZoneId = null

            val warningToast = report?.let {
                if (!it.isValid) "⚠ خطأ في التحقق من البيانات: ${it.errors.firstOrNull().orEmpty()}"
                else if (it.warnings.isNotEmpty()) "ℹ ملاحظة بيانات: ${it.warnings.size}"
                else null
            }

            _shellState.update {
                it.copy(
                    isReady = true,
                    appLanguage = lang,
                    validationReport = report,
                    modalZoneId = pendingZid ?: it.modalZoneId,
                    toastMessage = warningToast ?: it.toastMessage
                )
            }
        }
    }

    fun englishOf(arText: String): String? = repo.englishOf(arText)

    fun toggleLanguage() {
        val next = if (_shellState.value.appLanguage == "ar") "en" else "ar"
        _shellState.update {
            it.copy(
                appLanguage = next,
                toastMessage = if (next == "en") "Language switched to English" else "تم التبديل إلى العربية"
            )
        }
        viewModelScope.launch(Dispatchers.IO) {
            localStore.saveAppLanguage(next)
        }
    }

    fun handleDeepLinkZone(zoneId: Int) {
        if (!_shellState.value.isReady) {
            pendingDeepLinkZoneId = zoneId
            return
        }
        if (dataset.zones.any { it.id == zoneId }) {
            _shellState.update {
                it.copy(
                    selectedZoneId = zoneId,
                    mapSelectedZoneId = zoneId,
                    modalZoneId = zoneId,
                    modalSelectedEqIndex = null,
                    modalInterZoneKey = null
                )
            }
        } else {
            _shellState.update { it.copy(toastMessage = "المنطقة رقم $zoneId غير موجودة / Area $zoneId not found") }
        }
    }

    fun showToast(message: String) {
        _shellState.update { it.copy(toastMessage = message) }
    }

    fun consumeToast() {
        _shellState.update { it.copy(toastMessage = null) }
    }

    fun navigateTo(section: AppSection) {
        _shellState.update { it.copy(currentSection = section) }
    }

    fun selectZoneIn3D(zoneId: Int?, eqIndex: Int? = null, openModal: Boolean = true) {
        _shellState.update {
            it.copy(
                selectedZoneId = zoneId,
                selectedEquipmentIndex = eqIndex,
                modalZoneId = if (openModal) zoneId else it.modalZoneId,
                modalSelectedEqIndex = if (openModal) eqIndex else it.modalSelectedEqIndex
            )
        }
    }

    fun focusMapZone(zoneId: Int, eqIndex: Int = -1, openModal: Boolean = true) {
        _shellState.update {
            it.copy(
                currentSection = AppSection.MAP_GPS,
                mapSelectedZoneId = zoneId,
                mapSelectedEqIndex = eqIndex,
                modalZoneId = if (openModal && zoneId > 0) zoneId else null,
                modalSelectedEqIndex = if (eqIndex >= 0) eqIndex else null
            )
        }
    }

    fun openZoneModal(zoneId: Int, eqIndex: Int? = null) {
        _shellState.update {
            it.copy(
                modalZoneId = zoneId,
                modalSelectedEqIndex = eqIndex,
                modalInterZoneKey = null
            )
        }
    }

    fun openInterZoneModal(key: String) {
        _shellState.update {
            it.copy(modalInterZoneKey = key, modalZoneId = null)
        }
    }

    fun closeModals() {
        _shellState.update {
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
        _shellState.update {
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
        _shellState.update { st ->
            val lb = st.lightbox ?: return@update st
            if (lb.photos.isEmpty()) return@update st
            val wrapped = ((index % lb.photos.size) + lb.photos.size) % lb.photos.size
            st.copy(lightbox = lb.copy(index = wrapped))
        }
    }

    fun closeLightbox() {
        _shellState.update { it.copy(lightbox = null) }
    }
}
