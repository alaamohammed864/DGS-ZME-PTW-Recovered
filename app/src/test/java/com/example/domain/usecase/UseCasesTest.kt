package com.example.domain.usecase

import com.example.core.math.PurePlantMath
import com.example.data.CalibrationPoint
import com.example.data.ZoneInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UseCasesTest {

    @Test
    fun calibrationUseCaseDetectsNearbyPointsAndReprojects() {
        val uc = CalibrationUseCase()
        val ref = uc.defaultReferenceList()
        assertEquals(1, ref.size)
        val tf = uc.solve(ref)
        assertNotNull(tf)

        val sameSpot = ref.first()
        assertTrue(uc.isNearExistingPoint(ref, sameSpot.lat, sameSpot.lon, thresholdMeters = 15.0))
        assertFalse(uc.isNearExistingPoint(ref, sameSpot.lat + 0.01, sameSpot.lon + 0.01, thresholdMeters = 15.0))
    }

    @Test
    fun quizGeneratorProducesRequestedCountWithUniqueOptions() {
        val zones = (1..12).map { id ->
            ZoneInfo(id, 0f, 0f, 10f, 10f, 5f, "process", "منطقة $id", "وصف $id")
        }
        val state = QuizGeneratorUseCase()(zones, count = 10)
        assertEquals(10, state.questions.size)
        assertEquals(10, state.optionsByQuestion.size)
        state.questions.forEachIndexed { idx, q ->
            val opts = state.optionsByQuestion[idx]
            assertEquals(4, opts.size)
            assertTrue(opts.any { it.id == q.id })
            assertEquals(4, opts.map { it.id }.toSet().size)
        }
    }

    @Test
    fun purePlantMathUtmGpxAndCsvRoundTrip() {
        val (zone, easting, northing) = PurePlantMath.toUtm(30.4131707, 47.6091658)
        assertEquals(38, zone)
        assertTrue(easting in 700000.0..800000.0)
        assertTrue(northing in 3360000.0..3375000.0)

        val gpx = PurePlantMath.buildGpxXml(
            listOf(
                PurePlantMath.TrackSample(1700000000000L, 30.4131707, 47.6091658, 5),
                PurePlantMath.TrackSample(1700000005000L, 30.4132707, 47.6092658, 4)
            ),
            "ptw_track"
        )
        assertTrue(gpx.contains("<gpx"))
        assertTrue(gpx.contains("lat=\"30.4131707\""))
        assertTrue(gpx.contains("ptw_track"))

        val csv = PurePlantMath.parseCsv("POS,Tag,Desc,Area\n1,V-101,\"Separator, HP\",20\n")
        assertEquals(2, csv.size)
        assertEquals("Separator, HP", csv[1][2])
        assertEquals("20", csv[1][3])
    }
}
