package com.example.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class DatasetValidatorTest {

    private fun resolveSharedFile(name: String): File {
        val candidates = listOf(
            File("../shared/$name"),
            File("shared/$name"),
            File("../../shared/$name")
        )
        return candidates.firstOrNull { it.exists() }
            ?: error("Could not locate shared/$name from ${File(".").absolutePath}")
    }

    @Test
    fun sharedDatasetsPassValidation() {
        val plantRaw = resolveSharedFile("plant_data.json").readText()
        val photosRaw = resolveSharedFile("photos.json").readText()
        val report = DatasetValidator.validate(plantRaw, photosRaw)
        assertTrue("Expected valid datasets, got errors: ${report.errors}", report.isValid)
        assertEquals("1.0.0", report.schemaVersion)
        assertTrue("Unexpected errors: ${report.errors}", report.errors.isEmpty())
    }

    @Test
    fun rejectsMalformedJson() {
        val report = DatasetValidator.validate("{not json", "{}")
        assertFalse(report.isValid)
        assertTrue(report.errors.any { it.contains("parse error", ignoreCase = true) })
    }

    @Test
    fun rejectsMissingSchemaVersionAndInvalidZoneColor() {
        val badPlant = """
            {
              "types": {"process": ["Process", "#112233"]},
              "checklists": {},
              "zones": [{"id": 1, "type": "unknownType"}],
              "equipment": [{"areaId": 99}],
              "areaRef": {}, "riskSteps": [], "riskReferences": [],
              "zoneSurvey": {}, "zoneDesc": {},
              "zonePolygons": {"1": {"c": "not-a-color", "p": [[0,0],[1,1]]}},
              "models3d": [], "nn": {}, "buildings1": [], "photoRacks": [],
              "pipes": [], "safetySigns": [], "pagaTags": [], "hazards": {}, "translations": {}
            }
        """.trimIndent()
        val badPhotos = """{"schemaVersion":"bad","zonePhotos":{"1":[{"f":""}]}}"""
        val report = DatasetValidator.validate(badPlant, badPhotos)
        assertFalse(report.isValid)
        assertTrue(report.errors.any { it.contains("schemaVersion") })
        assertTrue(report.errors.any { it.contains("unknown type") })
        assertTrue(report.errors.any { it.contains("invalid hex color") })
        assertTrue(report.errors.any { it.contains("fewer than 3 points") })
        assertTrue(report.errors.any { it.contains("empty filename") })
        assertTrue(report.warnings.any { it.contains("unknown areaId") })
    }
}
