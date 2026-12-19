package com.example.domain.usecase

import com.example.data.EquipmentRecord
import com.example.data.PlantDataset
import com.example.data.PlantRepository
import com.example.data.RegisterChangeLog
import java.util.Locale
import javax.inject.Inject
import kotlin.math.min

sealed class ImportResult {
    data class Error(val messageAr: String) : ImportResult()
    data class Success(val edited: Int, val added: Int, val deleted: Int) : ImportResult()
}

class ImportRegisterRowsUseCase @Inject constructor() {
    operator fun invoke(
        dataset: PlantDataset,
        overlay: PlantRepository.RegisterOverlay,
        rawRows: List<List<String>>,
        reason: String,
        timestamp: String
    ): ImportResult {
        if (rawRows.size < 2) return ImportResult.Error("الملف فارغ")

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
            return ImportResult.Error("تعذّر العثور على أعمدة POS وTag وArea")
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
                    if (!overlay.deleted.contains(orig.index)) {
                        overlay.deleted.add(orig.index)
                        nDel++
                    }
                } else {
                    if (overlay.deleted.remove(orig.index)) nEdit++
                    val cur = overlay.edited[orig.index] ?: orig
                    if (cur.tag != tag || (cDesc >= 0 && cur.desc != desc) || cur.areaId != area) {
                        overlay.edited[orig.index] = orig.copy(
                            pos = pos,
                            tag = tag.ifEmpty { cur.tag },
                            desc = if (cDesc >= 0) desc else cur.desc,
                            areaId = area
                        )
                        nEdit++
                    }
                }
            } else {
                val addIdx = overlay.added.indexOfFirst { it.pos == pos }
                if (addIdx >= 0) {
                    if (st.contains("deleted") || st.contains("ملغ")) {
                        overlay.added.removeAt(addIdx)
                        nDel++
                    } else {
                        val cur = overlay.added[addIdx]
                        overlay.added[addIdx] = cur.copy(tag = tag, desc = desc, areaId = area)
                        nEdit++
                    }
                } else if (!st.contains("deleted") && !st.contains("ملغ") && tag.isNotEmpty()) {
                    overlay.added.add(
                        EquipmentRecord(-1, pos, tag, desc, area, isAdded = true)
                    )
                    nAdd++
                }
            }
        }
        overlay.logs.add(
            RegisterChangeLog(timestamp, "استيراد ملف", "-", "تعديل $nEdit · إضافة $nAdd · حذف $nDel", reason.trim())
        )
        return ImportResult.Success(nEdit, nAdd, nDel)
    }
}
