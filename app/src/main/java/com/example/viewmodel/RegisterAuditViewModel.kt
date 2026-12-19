package com.example.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.AuditSummary
import com.example.data.EquipmentRecord
import com.example.data.Model3DItem
import com.example.data.ModelOverride
import com.example.data.PlantRepository
import com.example.data.RegisterChangeLog
import com.example.data.local.PtwLocalStore
import com.example.domain.usecase.BuildRegisterAndAuditUseCase
import com.example.domain.usecase.ImportRegisterRowsUseCase
import com.example.domain.usecase.ImportResult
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
import java.util.TimeZone
import javax.inject.Inject
import kotlin.math.PI

data class RegisterAuditState(
    val equipmentRows: List<EquipmentRecord> = emptyList(),
    val activeModels3d: List<Model3DItem> = emptyList(),
    val registerLogs: List<RegisterChangeLog> = emptyList(),
    val auditSummary: AuditSummary? = null,
    val lastMessage: String? = null
)

@HiltViewModel
class RegisterAuditViewModel @Inject constructor(
    private val repo: PlantRepository,
    private val localStore: PtwLocalStore,
    private val buildRegisterAndAudit: BuildRegisterAndAuditUseCase,
    private val importRegisterRowsUseCase: ImportRegisterRowsUseCase
) : ViewModel() {

    private var registerOverlay = PlantRepository.RegisterOverlay()
    private val _state = MutableStateFlow(RegisterAuditState())
    val state: StateFlow<RegisterAuditState> = _state.asStateFlow()

    init {
        viewModelScope.launch(Dispatchers.IO) {
            registerOverlay = localStore.loadRegisterOverlay()
            val result = buildRegisterAndAudit(repo.dataset, registerOverlay)
            _state.update {
                it.copy(
                    equipmentRows = result.rows,
                    activeModels3d = result.activeModels,
                    registerLogs = registerOverlay.logs.reversed(),
                    auditSummary = result.audit
                )
            }
        }
    }

    fun consumeMessage() {
        _state.update { it.copy(lastMessage = null) }
    }

    private fun isoNow(): String {
        val sdf = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US)
        sdf.timeZone = TimeZone.getTimeZone("UTC")
        return sdf.format(Date())
    }

    private fun persistAndRefresh(message: String? = null) {
        val snapshot = registerOverlay
        val result = buildRegisterAndAudit(repo.dataset, snapshot)
        _state.update {
            it.copy(
                equipmentRows = result.rows,
                activeModels3d = result.activeModels,
                registerLogs = snapshot.logs.reversed(),
                auditSummary = result.audit,
                lastMessage = message
            )
        }
        viewModelScope.launch(Dispatchers.IO) {
            localStore.saveRegisterOverlay(snapshot)
        }
    }

    fun isDuplicatePos(pos: String, skipOrigIdx: Int = -1, skipAddedIdx: Int = -1): Boolean {
        return _state.value.equipmentRows.any { r ->
            if (!r.isAdded && r.index == skipOrigIdx) false
            else if (r.isAdded && r.addedIdx == skipAddedIdx) false
            else r.pos.equals(pos, ignoreCase = false)
        }
    }

    fun addEquipment(pos: String, tag: String, desc: String, areaId: Int, reason: String) {
        registerOverlay.added.add(
            EquipmentRecord(
                index = -1,
                pos = pos.trim(),
                tag = tag.trim(),
                desc = desc.trim(),
                areaId = areaId,
                isAdded = true
            )
        )
        registerOverlay.logs.add(
            RegisterChangeLog(isoNow(), "إضافة", pos.trim(), "$tag — $desc — منطقة $areaId", reason.trim())
        )
        persistAndRefresh("تمت إضافة المعدة POS ${pos.trim()}")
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
        persistAndRefresh("تم حفظ التعديل")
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
        persistAndRefresh()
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
        persistAndRefresh("تم تحديث أبعاد المجسم ثلاثي الأبعاد")
    }

    fun restoreRegisterBaseline(reason: String) {
        val newLogs = registerOverlay.logs.toMutableList()
        newLogs.add(RegisterChangeLog(isoNow(), "استعادة الأصل", "-", "إلغاء كل التعديلات", reason.trim()))
        registerOverlay = PlantRepository.RegisterOverlay(logs = newLogs)
        persistAndRefresh("تمت استعادة السجل الأصلي")
    }

    fun importRegisterRows(rawRows: List<List<String>>, reason: String) {
        when (val res = importRegisterRowsUseCase(repo.dataset, registerOverlay, rawRows, reason, isoNow())) {
            is ImportResult.Error -> _state.update { it.copy(lastMessage = res.messageAr) }
            is ImportResult.Success -> persistAndRefresh("استيراد: تعديل ${res.edited} · إضافة ${res.added} · حذف ${res.deleted}")
        }
    }
}
