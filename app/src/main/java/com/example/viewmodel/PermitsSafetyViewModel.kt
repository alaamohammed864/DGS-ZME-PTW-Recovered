package com.example.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.safety.PermitSafetyEngine
import com.example.data.PlantRepository
import com.example.data.local.PtwLocalStore
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID
import javax.inject.Inject

data class PermitsSafetyState(
    val permits: List<PermitSafetyEngine.PermitRecord> = emptyList(),
    val simopsConflicts: List<PermitSafetyEngine.SimopsConflict> = emptyList(),
    val gasTests: List<PermitSafetyEngine.GasTestRecord> = emptyList(),
    val jsaRecords: List<PermitSafetyEngine.JsaRecord> = emptyList(),
    val emergencyContacts: List<PermitSafetyEngine.EmergencyContact> = PermitSafetyEngine.DEFAULT_EMERGENCY_CONTACTS,
    val incidentReports: List<PermitSafetyEngine.IncidentReport> = emptyList(),
    val lastMessage: String? = null
)

@HiltViewModel
class PermitsSafetyViewModel @Inject constructor(
    private val repo: PlantRepository,
    private val localStore: PtwLocalStore
) : ViewModel() {

    private val _state = MutableStateFlow(PermitsSafetyState())
    val state: StateFlow<PermitsSafetyState> = _state.asStateFlow()

    init {
        viewModelScope.launch(Dispatchers.IO) {
            val permits = localStore.loadPermits()
            val gas = localStore.loadGasTests()
            val jsa = localStore.loadJsaRecords()
            val contacts = localStore.loadEmergencyContacts()
            val incidents = localStore.loadIncidentReports()
            val conflicts = PermitSafetyEngine.evaluateSimops(permits, repo.dataset.nn)
            _state.update {
                it.copy(
                    permits = permits,
                    simopsConflicts = conflicts,
                    gasTests = gas,
                    jsaRecords = jsa,
                    emergencyContacts = contacts,
                    incidentReports = incidents
                )
            }
        }
    }

    fun consumeMessage() = _state.update { it.copy(lastMessage = null) }

    fun createPermit(
        type: PermitSafetyEngine.PermitType,
        areaId: Int,
        title: String,
        contractor: String,
        source: String,
        durationHours: Int,
        notes: String
    ) {
        val now = System.currentTimeMillis()
        val seq = _state.value.permits.size + 1
        val permitNo = "PTW-${areaId.toString().padStart(2, '0')}-${seq.toString().padStart(3, '0')}"
        val rec = PermitSafetyEngine.PermitRecord(
            id = UUID.randomUUID().toString(),
            permitNo = permitNo,
            type = type,
            areaId = areaId,
            title = title.trim().ifBlank { "${type.labelAr} — منطقة $areaId" },
            contractor = contractor.trim(),
            source = source.trim(),
            durationHours = durationHours.coerceIn(1, 24),
            status = PermitSafetyEngine.PermitStatus.DRAFT,
            checkedKeys = emptySet(),
            createdAtMs = now,
            updatedAtMs = now,
            notes = notes.trim()
        )
        val updated = listOf(rec) + _state.value.permits
        val conflicts = PermitSafetyEngine.evaluateSimops(updated, repo.dataset.nn)
        _state.update { it.copy(permits = updated, simopsConflicts = conflicts, lastMessage = "تم إنشاء التصريح $permitNo") }
        viewModelScope.launch(Dispatchers.IO) { localStore.upsertPermit(rec) }
    }

    fun togglePermitChecklistItem(permitId: String, key: String) {
        val cur = _state.value.permits.firstOrNull { it.id == permitId } ?: return
        val nextKeys = cur.checkedKeys.toMutableSet()
        if (!nextKeys.add(key)) nextKeys.remove(key)
        val next = cur.copy(checkedKeys = nextKeys, updatedAtMs = System.currentTimeMillis())
        val updated = _state.value.permits.map { if (it.id == permitId) next else it }
        _state.update { it.copy(permits = updated) }
        viewModelScope.launch(Dispatchers.IO) { localStore.upsertPermit(next) }
    }

    fun transitionPermit(permitId: String, target: PermitSafetyEngine.PermitStatus, signedBy: String = "") {
        val cur = _state.value.permits.firstOrNull { it.id == permitId } ?: return
        if (!cur.status.canTransitionTo(target)) return
        if (target == PermitSafetyEngine.PermitStatus.ACTIVE && !PermitSafetyEngine.isChecklistComplete(cur)) {
            _state.update { it.copy(lastMessage = "يجب إكمال جميع بنود قائمة التحقق قبل التفعيل") }
            return
        }
        val next = cur.copy(
            status = target,
            signedBy = signedBy.ifBlank { cur.signedBy },
            updatedAtMs = System.currentTimeMillis()
        )
        val updated = _state.value.permits.map { if (it.id == permitId) next else it }
        val conflicts = PermitSafetyEngine.evaluateSimops(updated, repo.dataset.nn)
        val crit = conflicts.count {
            it.severity == PermitSafetyEngine.SimopsSeverity.CRITICAL &&
                (it.permitAId == permitId || it.permitBId == permitId)
        }
        val msg = if (crit > 0) "تم التحديث إلى ${target.labelAr} ⚠️ مع $crit تعارض SIMOPS حرج!"
        else "تم تحديث حالة التصريح ${cur.permitNo} ← ${target.labelAr}"
        _state.update { it.copy(permits = updated, simopsConflicts = conflicts, lastMessage = msg) }
        viewModelScope.launch(Dispatchers.IO) { localStore.upsertPermit(next) }
    }

    fun deletePermit(permitId: String) {
        val updated = _state.value.permits.filterNot { it.id == permitId }
        val conflicts = PermitSafetyEngine.evaluateSimops(updated, repo.dataset.nn)
        _state.update { it.copy(permits = updated, simopsConflicts = conflicts, lastMessage = "تم حذف التصريح") }
        viewModelScope.launch(Dispatchers.IO) { localStore.deletePermit(permitId) }
    }

    fun recordGasTest(
        areaId: Int,
        permitNo: String,
        o2Percent: Double,
        lelPercent: Double,
        h2sPpm: Double,
        coPpm: Double,
        testerName: String,
        deviceId: String
    ) {
        val eval = PermitSafetyEngine.evaluateGasReading(o2Percent, lelPercent, h2sPpm, coPpm)
        val rec = PermitSafetyEngine.GasTestRecord(
            id = UUID.randomUUID().toString(),
            areaId = areaId,
            permitNo = permitNo.trim(),
            o2Percent = o2Percent,
            lelPercent = lelPercent,
            h2sPpm = h2sPpm,
            coPpm = coPpm,
            testerName = testerName.trim(),
            deviceId = deviceId.trim(),
            timestampMs = System.currentTimeMillis(),
            level = eval.level,
            alerts = eval.alertsAr
        )
        val updated = listOf(rec) + _state.value.gasTests
        val msg = when (eval.level) {
            PermitSafetyEngine.GasLevel.DANGER -> "⛔ خطر غاز! ${eval.alertsAr.joinToString(" · ")}"
            PermitSafetyEngine.GasLevel.WARNING -> "⚠️ تحذير غاز: ${eval.alertsAr.joinToString(" · ")}"
            PermitSafetyEngine.GasLevel.SAFE -> "✓ قراءة غاز آمنة في المنطقة $areaId"
        }
        _state.update { it.copy(gasTests = updated, lastMessage = msg) }
        viewModelScope.launch(Dispatchers.IO) { localStore.upsertGasTest(rec) }
    }

    fun deleteGasTest(id: String) {
        _state.update { it.copy(gasTests = it.gasTests.filterNot { g -> g.id == id }) }
        viewModelScope.launch(Dispatchers.IO) { localStore.deleteGasTest(id) }
    }

    fun saveJsa(
        title: String,
        areaId: Int,
        permitNo: String,
        steps: List<PermitSafetyEngine.JsaStep>,
        preparerName: String,
        supervisorName: String,
        signaturePath: String,
        supervisorSignaturePath: String
    ) {
        val rec = PermitSafetyEngine.JsaRecord(
            id = UUID.randomUUID().toString(),
            title = title.trim().ifBlank { "تحليل مخاطر — منطقة $areaId" },
            areaId = areaId,
            permitNo = permitNo.trim(),
            steps = steps.filter { it.task.isNotBlank() || it.hazard.isNotBlank() },
            preparerName = preparerName.trim(),
            supervisorName = supervisorName.trim(),
            signatureSvgPath = signaturePath,
            supervisorSignaturePath = supervisorSignaturePath,
            createdAtMs = System.currentTimeMillis()
        )
        val updated = listOf(rec) + _state.value.jsaRecords
        _state.update { it.copy(jsaRecords = updated, lastMessage = "تم حفظ وتوقيع نموذج JSA") }
        viewModelScope.launch(Dispatchers.IO) { localStore.upsertJsa(rec) }
    }

    fun deleteJsa(id: String) {
        _state.update { it.copy(jsaRecords = it.jsaRecords.filterNot { j -> j.id == id }) }
        viewModelScope.launch(Dispatchers.IO) { localStore.deleteJsa(id) }
    }

    fun updateEmergencyContact(id: String, newPhone: String) {
        val updated = _state.value.emergencyContacts.map {
            if (it.id == id) it.copy(phone = newPhone.trim(), isPlaceholder = false) else it
        }
        _state.update { it.copy(emergencyContacts = updated, lastMessage = "تم تحديث رقم الطوارئ") }
        viewModelScope.launch(Dispatchers.IO) { localStore.saveEmergencyContacts(updated) }
    }

    fun addIncidentReport(areaId: Int, typeCode: String, description: String, reporter: String) {
        val rec = PermitSafetyEngine.IncidentReport(
            id = UUID.randomUUID().toString(),
            areaId = areaId,
            typeCode = typeCode,
            description = description.trim(),
            reporter = reporter.trim(),
            timestampMs = System.currentTimeMillis()
        )
        val updated = listOf(rec) + _state.value.incidentReports
        _state.update { it.copy(incidentReports = updated, lastMessage = "تم حفظ البلاغ محلياً — جاهز للمشاركة") }
        viewModelScope.launch(Dispatchers.IO) { localStore.upsertIncidentReport(rec) }
    }
}
