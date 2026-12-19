package com.example.data

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

data class DatasetValidationReport(
    val isValid: Boolean,
    val schemaVersion: String,
    val errors: List<String>,
    val warnings: List<String>
)

/**
 * Load-time schema & referential integrity validator powered by kotlinx.serialization.
 */
object DatasetValidator {
    private val json = Json { ignoreUnknownKeys = true }
    private val hexColorRegex = Regex("^#[0-9A-Fa-f]{6}$")
    private val semverRegex = Regex("^\\d+\\.\\d+\\.\\d+$")

    private val requiredPlantKeys = listOf(
        "schemaVersion", "types", "checklists", "zones", "equipment",
        "areaRef", "riskSteps", "riskReferences", "zoneSurvey", "zoneDesc",
        "zonePolygons", "models3d", "nn", "buildings1", "photoRacks",
        "pipes", "safetySigns", "pagaTags", "hazards", "translations"
    )

    fun validate(plantJsonRaw: String, photosJsonRaw: String): DatasetValidationReport {
        val errors = mutableListOf<String>()
        val warnings = mutableListOf<String>()
        var schemaVersion = "unknown"

        val plantRoot: JsonObject = try {
            json.parseToJsonElement(plantJsonRaw).jsonObject
        } catch (e: Exception) {
            return DatasetValidationReport(false, schemaVersion, listOf("plant_data.json parse error: ${e.message}"), warnings)
        }

        val photosRoot: JsonObject = try {
            json.parseToJsonElement(photosJsonRaw).jsonObject
        } catch (e: Exception) {
            return DatasetValidationReport(false, schemaVersion, listOf("photos.json parse error: ${e.message}"), warnings)
        }

        schemaVersion = plantRoot["schemaVersion"]?.jsonPrimitive?.content ?: ""
        if (!semverRegex.matches(schemaVersion)) {
            errors.add("Invalid plant_data schemaVersion: '$schemaVersion'")
        }
        val photosVersion = photosRoot["schemaVersion"]?.jsonPrimitive?.content ?: ""
        if (!semverRegex.matches(photosVersion)) {
            errors.add("Invalid photos schemaVersion: '$photosVersion'")
        }

        for (key in requiredPlantKeys) {
            if (!plantRoot.containsKey(key)) {
                errors.add("Missing required key in plant_data.json: $key")
            }
        }

        val typeKeys = plantRoot["types"]?.jsonObject?.keys ?: emptySet()
        val zoneIds = mutableSetOf<Int>()
        plantRoot["zones"]?.jsonArray?.forEachIndexed { idx, el ->
            val obj = el.jsonObject
            val id = obj["id"]?.jsonPrimitive?.intOrNull
            if (id == null || id <= 0) {
                errors.add("Zone[$idx] has invalid id")
            } else if (!zoneIds.add(id)) {
                errors.add("Duplicate zone id: $id")
            }
            val type = obj["type"]?.jsonPrimitive?.content ?: ""
            if (type !in typeKeys) {
                errors.add("Zone ${id ?: idx} references unknown type '$type'")
            }
        }
        if (zoneIds.size != 29) {
            warnings.add("Expected 29 zones, found ${zoneIds.size}")
        }

        plantRoot["zonePolygons"]?.jsonObject?.forEach { (key, el) ->
            val obj = el.jsonObject
            val color = obj["c"]?.jsonPrimitive?.content ?: ""
            if (!hexColorRegex.matches(color)) {
                errors.add("zonePolygons[$key] has invalid hex color '$color'")
            }
            val pts = obj["p"]?.jsonArray?.size ?: 0
            if (pts < 3) {
                errors.add("zonePolygons[$key] has fewer than 3 points ($pts)")
            }
        }

        plantRoot["equipment"]?.jsonArray?.forEachIndexed { idx, el ->
            val areaId = el.jsonObject["areaId"]?.jsonPrimitive?.intOrNull
            if (areaId == null || areaId !in zoneIds) {
                warnings.add("equipment[$idx] references unknown areaId=$areaId")
            }
        }

        photosRoot["zonePhotos"]?.jsonObject?.forEach { (key, el) ->
            val zid = key.toIntOrNull()
            if (zid == null || zid !in zoneIds) {
                warnings.add("zonePhotos[$key] does not match any zone id")
            }
            el.jsonArray.forEachIndexed { pIdx, pEl ->
                val f = pEl.jsonObject["f"]?.jsonPrimitive?.content ?: ""
                if (f.isBlank()) {
                    errors.add("zonePhotos[$key][$pIdx] has empty filename")
                }
            }
        }

        return DatasetValidationReport(
            isValid = errors.isEmpty(),
            schemaVersion = schemaVersion,
            errors = errors,
            warnings = warnings
        )
    }
}
