package com.example.core.math

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.double
import kotlinx.serialization.json.float
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import java.io.File

class PlantMathGoldenTest {

    private val json = Json { ignoreUnknownKeys = true }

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
    fun verifyGoldenMathVectors() {
        val vectorsRoot = json.parseToJsonElement(resolveSharedFile("golden/math_vectors.json").readText()).jsonObject
        val plantRoot = json.parseToJsonElement(resolveSharedFile("plant_data.json").readText()).jsonObject

        // 1. ENU
        for (item in vectorsRoot["enu"]!!.jsonArray) {
            val inp = item.jsonObject["input"]!!.jsonObject
            val exp = item.jsonObject["expected"]!!.jsonArray
            val (ex, ey) = PurePlantMath.enu(
                inp["lat"]!!.jsonPrimitive.double,
                inp["lon"]!!.jsonPrimitive.double,
                inp["originLat"]!!.jsonPrimitive.double,
                inp["originLon"]!!.jsonPrimitive.double
            )
            assertEquals(exp[0].jsonPrimitive.double, ex, 1e-6)
            assertEquals(exp[1].jsonPrimitive.double, ey, 1e-6)
        }

        // 2. Distance meters
        for (item in vectorsRoot["distanceMeters"]!!.jsonArray) {
            val inp = item.jsonObject["input"]!!.jsonObject
            val exp = item.jsonObject["expected"]!!.jsonPrimitive.double
            val actual = PurePlantMath.distanceMeters(
                inp["lat1"]!!.jsonPrimitive.double,
                inp["lon1"]!!.jsonPrimitive.double,
                inp["lat2"]!!.jsonPrimitive.double,
                inp["lon2"]!!.jsonPrimitive.double
            )
            assertEquals(exp, actual, 1e-6)
        }

        // 3. Helmert calibration
        val helmertObj = vectorsRoot["helmert"]!!.jsonObject
        val calPts = helmertObj["calibrationPoints"]!!.jsonArray.map { el ->
            val o = el.jsonObject
            PurePlantMath.CalPoint(
                wx = o["wx"]!!.jsonPrimitive.double,
                wy = o["wy"]!!.jsonPrimitive.double,
                lat = o["lat"]!!.jsonPrimitive.double,
                lon = o["lon"]!!.jsonPrimitive.double
            )
        }
        val tf = PurePlantMath.solveCalibration(calPts)
        assertNotNull(tf)
        val expTf = helmertObj["expectedTransform"]!!.jsonObject
        assertEquals(expTf["p"]!!.jsonPrimitive.double, tf!!.p, 1e-6)
        assertEquals(expTf["q"]!!.jsonPrimitive.double, tf.q, 1e-6)
        assertEquals(expTf["tx"]!!.jsonPrimitive.double, tf.tx, 1e-6)
        assertEquals(expTf["ty"]!!.jsonPrimitive.double, tf.ty, 1e-6)
        assertEquals(expTf["errorMeters"]!!.jsonPrimitive.double, tf.errorMeters, 1e-6)

        val qPt = helmertObj["sampleQuery"]!!.jsonObject
        val expWorld = helmertObj["expectedWorld"]!!.jsonArray
        val (wx, wy) = PurePlantMath.toWorld(
            qPt["lat"]!!.jsonPrimitive.double,
            qPt["lon"]!!.jsonPrimitive.double,
            tf
        )
        assertEquals(expWorld[0].jsonPrimitive.double, wx, 1e-6)
        assertEquals(expWorld[1].jsonPrimitive.double, wy, 1e-6)

        // 4. Polygon area
        for (item in vectorsRoot["polygonArea"]!!.jsonArray) {
            val pts = item.jsonObject["input"]!!.jsonArray.map { pair ->
                val arr = pair.jsonArray
                Pair(arr[0].jsonPrimitive.double, arr[1].jsonPrimitive.double)
            }
            val exp = item.jsonObject["expected"]!!.jsonPrimitive.double
            assertEquals(exp, PurePlantMath.polygonAreaDouble(pts), 1e-6)
        }

        // 5. Audit equipment type classification
        for (item in vectorsRoot["auditEquipmentType"]!!.jsonArray) {
            val inp = item.jsonObject["input"]!!.jsonObject
            val exp = item.jsonObject["expected"]!!.jsonPrimitive.content
            val actual = PurePlantMath.auditEquipmentType(
                inp["tag"]!!.jsonPrimitive.content,
                inp["desc"]!!.jsonPrimitive.content
            )
            assertEquals(exp, actual)
        }

        // 6. zoneAt
        val polygons = plantRoot["zonePolygons"]!!.jsonObject.entries.map { (k, v) ->
            val pts = v.jsonObject["p"]!!.jsonArray.map { p ->
                val pa = p.jsonArray
                Pair(pa[0].jsonPrimitive.float, pa[1].jsonPrimitive.float)
            }
            PurePlantMath.PolygonEntry(k.toInt(), pts)
        }
        for (item in vectorsRoot["zoneAt"]!!.jsonArray) {
            val o = item.jsonObject
            if (o.containsKey("expectedZoneId")) {
                val inp = o["input"]!!.jsonObject
                val zid = PurePlantMath.zoneAt(
                    inp["wx"]!!.jsonPrimitive.float,
                    inp["wy"]!!.jsonPrimitive.float,
                    polygons
                )
                assertEquals(o["expectedZoneId"]!!.jsonPrimitive.int, zid)
            }
        }

        // 7. SAT overlap count parity
        val satObj = vectorsRoot["satOverlapCount"]!!.jsonObject
        val gap = satObj["gap"]!!.jsonPrimitive.float
        val expOverlaps = satObj["expectedBaselineOverlaps"]!!.jsonPrimitive.int
        val models = plantRoot["models3d"]!!.jsonArray.map { el ->
            val mo = el.jsonObject
            PurePlantMath.ModelFootprint(
                type = mo["type"]!!.jsonPrimitive.int,
                x = mo["x"]!!.jsonPrimitive.float,
                z = mo["z"]!!.jsonPrimitive.float,
                a = mo["a"]!!.jsonPrimitive.float,
                b = mo["b"]!!.jsonPrimitive.float,
                rot = mo["rot"]!!.jsonPrimitive.float,
                eqIndex = mo["eqIndex"]!!.jsonPrimitive.int
            )
        }
        assertEquals(expOverlaps, PurePlantMath.computeOverlapCount(models, gap))
    }
}
