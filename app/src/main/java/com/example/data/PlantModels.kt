package com.example.data

import androidx.compose.ui.graphics.Color

enum class AppSection(val id: String, val titleAr: String, val titleEn: String) {
    MODEL_3D("m3", "المجسم ثلاثي الأبعاد", "3D Plant Model"),
    MAP_GPS("mp", "الخريطة والموقع وGPS", "Map, Location & GPS"),
    PERMISSIONS("pm", "الأذونات والتطبيق", "Permissions & App"),
    AREA_GUIDE("gd", "دليل المناطق", "Area Guide"),
    EQUIPMENT("eq", "المعدات والبحث", "Equipment & Search"),
    REGISTER("rg", "سجل المعدات (تعديل وتصدير)", "Equipment Register"),
    AUDIT("audit", "تدقيق النموذج الهندسي", "Engineering Model Audit"),
    CHECKLISTS("ck", "قوائم التحقق", "Checklists"),
    PERMITS("ptw", "تصاريح العمل وSIMOPS والغاز", "Permits, SIMOPS & Gas"),
    QR_LABELS("qr", "رموز QR والطباعة", "QR Codes & Signage"),
    SECURITY("sec", "الأمان والتدقيق والمزامنة", "Security, Audit & Sync"),
    SAFETY("sf", "السلامة والطوارئ", "Safety & Emergency"),
    PAGA("pg", "وسوم PA/GA", "PA/GA Tags"),
    QUIZ("qz", "اختبار تدريبي", "Training Quiz")
}

data class ZoneTypeInfo(
    val code: String,
    val colorHex: String,
    val labelAr: String
) {
    val color: Color get() = parseHexColor(colorHex)
}

data class ZoneInfo(
    val id: Int,
    val cx: Float,
    val cy: Float,
    val w: Float,
    val h: Float,
    val height: Float,
    val type: String,
    val nameAr: String,
    val summaryAr: String
)

data class ZonePolygonData(
    val id: Int,
    val colorHex: String,
    val points: List<Pair<Float, Float>>,
    val labelPos: Pair<Float, Float>
) {
    val color: Color get() = parseHexColor(colorHex)
}

data class EquipmentRecord(
    val index: Int, // original index in EQL, or -1 for user-added
    val pos: String,
    val tag: String,
    val desc: String,
    val areaId: Int,
    val isAdded: Boolean = false,
    val addedIdx: Int = -1,
    val isDeleted: Boolean = false,
    val isModified: Boolean = false,
    val hasModel: Boolean = false
)

data class Model3DItem(
    val type: Int,
    val x: Float,
    val z: Float,
    val a: Float,
    val b: Float,
    val rot: Float,
    val areaId: Int,
    val eqIndex: Int,
    val colorIdx: Int
)

data class Building1Item(
    val label: String,
    val x: Float,
    val z: Float,
    val w: Float,
    val d: Float,
    val kind: String
)

data class PhotoRackItem(
    val areaId: Int,
    val cx: Float,
    val cz: Float,
    val len: Float,
    val depth: Float,
    val h: Float,
    val levels: Int,
    val turn: Float
)

data class PipeNetwork(
    val nameAr: String,
    val colorInt: Int,
    val paths: List<List<Pair<Float, Float>>>
)

data class SafetySign(
    val code: String,
    val descAr: String,
    val count: String
)

data class PaGaTag(
    val tag: String,
    val typeAr: String,
    val typeEn: String
)

data class RiskStep(
    val title: String,
    val text: String
)

data class RiskReference(
    val title: String,
    val url: String
)

data class PhotoItem(
    val file: String,
    val captionAr: String,
    val captionEn: String
)

data class InterZoneGallery(
    val key: String,
    val titleAr: String,
    val relationAr: String,
    val photos: List<PhotoItem>
)

data class ModelOverride(
    val a: Float,
    val b: Float,
    val rot: Float
)

data class RegisterChangeLog(
    val timestamp: String,
    val action: String,
    val pos: String,
    val detail: String,
    val reason: String
)

data class CalibrationPoint(
    val wx: Double,
    val wy: Double,
    val lat: Double,
    val lon: Double
)

data class HelmertTransform(
    val p: Double,
    val q: Double,
    val tx: Double,
    val ty: Double,
    val originLat: Double,
    val originLon: Double,
    val errorMeters: Double
)

data class GpsFix(
    val lat: Double,
    val lon: Double,
    val acc: Float,
    val heading: Float?,
    val speed: Float?,
    val timeMs: Long,
    val rxTimeMs: Long,
    val provider: String,
    val wx: Double? = null,
    val wy: Double? = null
)

data class TrackPoint(
    val timeMs: Long,
    val lat: Double,
    val lon: Double,
    val accMeters: Int
)

data class GeoPrefs(
    val highAccuracy: Boolean = true,
    val autoResume: Boolean = false,
    val hazardAlertNotification: Boolean = true,
    val hazardVibrate: Boolean = true,
    val hazardConfirmCount: Int = 2,
    val hazardClearCount: Int = 3,
    val windOverlayEnabled: Boolean = true,
    val windFromDeg: Float = 315f
)

data class AreaAuditRow(
    val id: Int,
    val nameAr: String,
    val items: Int,
    val linked: Int,
    val missing: Int,
    val notes: List<String>
)

data class AuditSummary(
    val totalRecords: Int,
    val linkedCount: Int,
    val missingItems: List<EquipmentRecord>,
    val duplicateTags: List<Pair<String, Int>>,
    val proposedCount: Int,
    val byOthersCount: Int,
    val overlapCount: Int,
    val coveragePercent: Int,
    val areaRows: List<AreaAuditRow>
)

data class PlantDataset(
    val schemaVersion: String = "1.0.0",
    val types: Map<String, ZoneTypeInfo>,
    val checklists: Map<String, List<String>>,
    val zones: List<ZoneInfo>,
    val originalEquipment: List<EquipmentRecord>,
    val areaRef: Map<Int, List<String>>,
    val riskSteps: List<RiskStep>,
    val riskReferences: List<RiskReference>,
    val zoneSurvey: Map<Int, List<String>>,
    val zoneDesc: Map<Int, String>,
    val zonePolygons: Map<Int, ZonePolygonData>,
    val models3d: List<Model3DItem>,
    val nn: Map<Int, List<Int>>,
    val buildings1: List<Building1Item>,
    val photoRacks: List<PhotoRackItem>,
    val pipes: List<PipeNetwork>,
    val safetySigns: List<SafetySign>,
    val pagaTags: List<PaGaTag>,
    val hazards: Map<Int, String>,
    val translations: Map<String, String>,
    val zonePhotos: Map<Int, List<PhotoItem>>,
    val interZoneGalleries: Map<String, InterZoneGallery>
)

fun parseHexColor(hex: String): Color {
    val clean = hex.trim().removePrefix("#")
    return try {
        val value = clean.toLong(16)
        when (clean.length) {
            6 -> Color(0xFF000000L or value)
            8 -> Color(value)
            else -> Color(0xFF607D8B)
        }
    } catch (_: Exception) {
        Color(0xFF607D8B)
    }
}

fun parseHexColorInt(hex: String): Int {
    val clean = hex.trim().removePrefix("#")
    return try {
        val value = clean.toLong(16)
        when (clean.length) {
            6 -> (0xFF000000L or value).toInt()
            8 -> value.toInt()
            else -> 0xFF607D8B.toInt()
        }
    } catch (_: Exception) {
        0xFF607D8B.toInt()
    }
}

fun isDarkColor(color: Color): Boolean {
    val lum = 0.299f * color.red + 0.587f * color.green + 0.114f * color.blue
    return lum < 0.52f
}

fun isDarkColorInt(colorInt: Int): Boolean {
    val r = ((colorInt ushr 16) and 0xFF) / 255f
    val g = ((colorInt ushr 8) and 0xFF) / 255f
    val b = (colorInt and 0xFF) / 255f
    return (0.299f * r + 0.587f * g + 0.114f * b) < 0.52f
}

fun PlantDataset.zoneColor(zoneId: Int): Color {
    zonePolygons[zoneId]?.let { return it.color }
    val z = zones.firstOrNull { it.id == zoneId }
    return z?.let { types[it.type]?.color } ?: Color(0xFF607D8B)
}

fun PlantDataset.relatedInterGalleries(zoneId: Int): List<InterZoneGallery> {
    val numRegex = Regex("\\d+")
    return interZoneGalleries.values.filter { gal ->
        numRegex.findAll(gal.relationAr).any { it.value.toIntOrNull() == zoneId }
    }
}

