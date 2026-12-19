package com.example.domain.usecase

import com.example.data.AuditSummary
import com.example.data.EquipmentRecord
import com.example.data.Model3DItem
import com.example.data.PlantDataset
import com.example.data.PlantMath
import com.example.data.PlantRepository
import javax.inject.Inject

data class RegisterAuditResult(
    val rows: List<EquipmentRecord>,
    val activeModels: List<Model3DItem>,
    val audit: AuditSummary
)

class BuildRegisterAndAuditUseCase @Inject constructor() {
    operator fun invoke(
        dataset: PlantDataset,
        overlay: PlantRepository.RegisterOverlay
    ): RegisterAuditResult {
        val linkedSet = dataset.models3d.map { it.eqIndex }.filter { it >= 0 }.toSet()
        val rows = mutableListOf<EquipmentRecord>()

        dataset.originalEquipment.forEach { orig ->
            val ov = overlay.edited[orig.index]
            val cur = ov ?: orig
            val isMod = ov != null && (
                ov.pos != orig.pos ||
                    ov.tag != orig.tag ||
                    ov.desc != orig.desc ||
                    ov.areaId != orig.areaId
                )
            rows.add(
                cur.copy(
                    index = orig.index,
                    isDeleted = overlay.deleted.contains(orig.index),
                    isModified = isMod,
                    hasModel = linkedSet.contains(orig.index)
                )
            )
        }
        overlay.added.forEachIndexed { idx, addRec ->
            rows.add(addRec.copy(isAdded = true, addedIdx = idx, hasModel = false))
        }

        val activeModels = dataset.models3d.map { m ->
            val mo = if (m.eqIndex >= 0) overlay.modelOverrides[m.eqIndex] else null
            if (mo != null) m.copy(a = mo.a, b = mo.b, rot = mo.rot) else m
        }

        val audit = PlantMath.buildAudit(dataset, rows.filter { !it.isDeleted }, activeModels)
        return RegisterAuditResult(rows, activeModels, audit)
    }
}
