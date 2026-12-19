package com.example.core.glb

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.StandardCharsets

/**
 * Pure Kotlin/JVM GLB (glTF 2.0 binary) inspector, node-to-equipment mapper (169 items),
 * LOD/quality selector, discipline layer classifier, risk/permit colorizer, and viewpoint model.
 * Mirrors web/js/core/glbEngine.js.
 */
object GlbEngine {
    const val GLB_MAGIC = 0x46546C67 // "glTF" little-endian
    const val CHUNK_JSON = 0x4E4F534A // "JSON" little-endian
    const val CHUNK_BIN = 0x004E4942  // "BIN\0" little-endian

    enum class EngineMode(val code: String, val labelAr: String, val labelEn: String) {
        LITE("LITE", "الوضع الخفيف", "Lite Canvas"),
        AUTO("AUTO", "تلقائي (GLB جاهز)", "Auto (GLB Ready)")
    }

    enum class QualityTier(val code: String, val labelAr: String, val labelEn: String, val dprCap: Float) {
        LOW("LOW", "منخفضة", "Low", 1.0f),
        MEDIUM("MEDIUM", "متوسطة", "Medium", 1.5f),
        HIGH("HIGH", "عالية", "High", 2.0f)
    }

    enum class DisciplineLayer(val code: String, val labelAr: String, val labelEn: String) {
        ALL("ALL", "كل التخصصات", "All"),
        MECHANICAL("MECHANICAL", "ميكانيك", "Mechanical"),
        PIPING("PIPING", "أنابيب", "Piping"),
        ELECTRICAL("ELECTRICAL", "كهرباء", "Electrical"),
        SAFETY("SAFETY", "سلامة", "Safety")
    }

    enum class ColorMode(val code: String, val labelAr: String, val labelEn: String) {
        CAD("CAD", "ألوان CAD", "CAD Colors"),
        RISK("RISK", "حسب المخاطر", "By Risk"),
        PERMIT("PERMIT", "حالة التصريح", "By Permit")
    }

    data class EquipmentNodeMapping(
        val eqIndex: Int,
        val pos: String,
        val tag: String,
        val areaId: Int,
        val layer: DisciplineLayer,
        val nodeName: String,
        val aliases: List<String>
    )

    data class GlbInspection(
        val valid: Boolean,
        val error: String = "",
        val version: Int = 0,
        val byteLength: Int = 0,
        val jsonChunkLength: Int = 0,
        val binChunkLength: Int = 0,
        val nodeNames: List<String> = emptyList(),
        val meshCount: Int = 0,
        val hasDraco: Boolean = false,
        val hasMeshopt: Boolean = false,
        val matchedEquipmentIndices: List<Int> = emptyList()
    )

    data class SavedViewpoint(
        val id: String,
        val zoneId: Int,
        val name: String,
        val th: Float,
        val ph: Float,
        val ds: Float,
        val tx: Float,
        val tz: Float,
        val createdAtMs: Long
    )

    /**
     * Parses real binary glTF 2.0 (.glb) headers and extracts node names, mesh count,
     * and Draco/meshopt compression extensions without requiring native 3D libs.
     */
    fun inspectGlbBytes(bytes: ByteArray, mappings: List<EquipmentNodeMapping> = emptyList()): GlbInspection {
        if (bytes.size < 20) {
            return GlbInspection(valid = false, error = "GLB file too small (< 20 bytes)")
        }
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val magic = buf.int
        val version = buf.int
        val length = buf.int
        if (magic != GLB_MAGIC) {
            return GlbInspection(valid = false, error = "Invalid GLB magic header")
        }
        if (version != 2) {
            return GlbInspection(valid = false, error = "Unsupported glTF version: $version")
        }
        if (length > bytes.size) {
            return GlbInspection(valid = false, error = "Truncated GLB payload ($length > ${bytes.size})")
        }
        val jsonLen = buf.int
        val jsonType = buf.int
        if (jsonType != CHUNK_JSON || jsonLen <= 0 || 20 + jsonLen > bytes.size) {
            return GlbInspection(valid = false, error = "Missing or corrupt glTF JSON chunk")
        }
        val jsonStr = String(bytes, 20, jsonLen, StandardCharsets.UTF_8)
        var binLen = 0
        val binOffset = 20 + jsonLen
        if (binOffset + 8 <= bytes.size) {
            buf.position(binOffset)
            val cLen = buf.int
            val cType = buf.int
            if (cType == CHUNK_BIN && cLen >= 0) binLen = cLen
        }

        val nodeNames = Regex(""""name"\s*:\s*"([^"]+)"""")
            .findAll(jsonStr)
            .map { it.groupValues[1] }
            .distinct()
            .toList()
        val meshCount = Regex(""""primitives"\s*:""").findAll(jsonStr).count()
        val hasDraco = jsonStr.contains("KHR_draco_mesh_compression")
        val hasMeshopt = jsonStr.contains("EXT_meshopt_compression")

        val matched = if (mappings.isNotEmpty() && nodeNames.isNotEmpty()) {
            nodeNames.mapNotNull { matchNodeToEquipment(it, mappings)?.eqIndex }.distinct()
        } else emptyList()

        return GlbInspection(
            valid = true,
            version = version,
            byteLength = length,
            jsonChunkLength = jsonLen,
            binChunkLength = binLen,
            nodeNames = nodeNames,
            meshCount = meshCount,
            hasDraco = hasDraco,
            hasMeshopt = hasMeshopt,
            matchedEquipmentIndices = matched
        )
    }

    fun matchNodeToEquipment(nodeName: String, mappings: List<EquipmentNodeMapping>): EquipmentNodeMapping? {
        val norm = nodeName.trim().uppercase()
        if (norm.isEmpty()) return null
        return mappings.firstOrNull { m ->
            m.nodeName.equals(norm, ignoreCase = true) ||
                m.aliases.any { it.equals(norm, ignoreCase = true) }
        } ?: mappings.firstOrNull { m ->
            m.tag.isNotBlank() && norm.contains(m.tag.uppercase().replace(" ", ""))
        }
    }

    fun selectQualityTier(ramMb: Int, cpuCores: Int, isLowRamDevice: Boolean): QualityTier {
        if (isLowRamDevice || ramMb < 192 || cpuCores <= 2) return QualityTier.LOW
        if (ramMb >= 384 && cpuCores >= 6) return QualityTier.HIGH
        return QualityTier.MEDIUM
    }

    fun selectLodForDistance(distanceUnits: Float, tier: QualityTier): String {
        val highCut = when (tier) {
            QualityTier.HIGH -> 180f
            QualityTier.MEDIUM -> 120f
            QualityTier.LOW -> 70f
        }
        val medCut = when (tier) {
            QualityTier.HIGH -> 360f
            QualityTier.MEDIUM -> 250f
            QualityTier.LOW -> 150f
        }
        return when {
            distanceUnits <= highCut -> "lod0"
            distanceUnits <= medCut -> "lod1"
            else -> "lod2"
        }
    }

    fun classifyEquipmentLayer(tag: String, desc: String): DisciplineLayer {
        val txt = "$tag $desc".uppercase()
        return when {
            Regex("(FIRE|FOAM|DELUGE|SAFETY|EYE|SHOWER|ALARM|GAS|H2S|FLARE|BEACON|PA/GA|EXTING|EMERGENCY|VENT)").containsMatchIn(txt) ->
                DisciplineLayer.SAFETY
            Regex("(PANEL|MCC|UPS|SWITCH|TRANSF|GEN|CABLE|LIGHT|MOTOR|HEATER|BATT|ELEC|SOLAR|RECTIF|SUBSTA)").containsMatchIn(txt) ->
                DisciplineLayer.ELECTRICAL
            Regex("(PIPE|VALVE|HEADER|MANIFOLD|RACK|LINE|DRAIN|SEWAGE|PUMP|PS\\d|SUMP|METER|FILTER|SCRUB|SKID|INLET|OUTLET)").containsMatchIn(txt) ->
                DisciplineLayer.PIPING
            else -> DisciplineLayer.MECHANICAL
        }
    }

    fun riskColorInt(areaId: Int, hazardText: String?): Int {
        return when {
            areaId == 26 || areaId == 29 -> 0xFFDC2626.toInt() // High / flare & gas hazard
            !hazardText.isNullOrBlank() && (hazardText.contains("خطر") || hazardText.contains("H2S") || hazardText.contains("غاز")) -> 0xFFEA580C.toInt()
            !hazardText.isNullOrBlank() -> 0xFFD97706.toInt()
            else -> 0xFF16A34A.toInt()
        }
    }

    fun permitStatusColorInt(statusCode: String?): Int {
        return when (statusCode?.uppercase()) {
            "ACTIVE" -> 0xFFEA580C.toInt()   // Orange: active work
            "APPROVED" -> 0xFF2563EB.toInt() // Blue: approved pending start
            "DRAFT" -> 0xFF64748B.toInt()    // Slate: draft
            "CLOSED" -> 0xFF16A34A.toInt()   // Green: closed safely
            else -> 0xFF94A3B8.toInt()       // Muted: no permit
        }
    }

    /**
     * Converts world distance units in the 3D scene to meters.
     * Uses calibrated Helmert transform scale when provided; otherwise uses schematic factor (1 unit ~= 1.0 m).
     */
    fun worldUnitsToMeters(worldDist: Float, calibratedMetersPerUnit: Double?): Double {
        val factor = if (calibratedMetersPerUnit != null && calibratedMetersPerUnit > 0.05 && calibratedMetersPerUnit < 50.0) {
            calibratedMetersPerUnit
        } else {
            1.0
        }
        return worldDist * factor
    }
}
