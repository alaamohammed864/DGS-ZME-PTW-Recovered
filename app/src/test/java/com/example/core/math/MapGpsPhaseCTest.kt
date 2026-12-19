package com.example.core.math

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MapGpsPhaseCTest {

    @Test
    fun analyzeCalibrationFlagsOutlierPoint() {
        val baseLat = 30.4131707
        val baseLon = 47.6091658
        // 3 accurate points + 1 wildly corrupted outlier point
        val dLat100m = 100.0 / 111320.0
        val pts = listOf(
            PurePlantMath.CalPoint(1800.0, 1800.0, baseLat, baseLon),
            PurePlantMath.CalPoint(1800.0, 1618.7, baseLat + dLat100m, baseLon),
            PurePlantMath.CalPoint(1981.3, 1800.0, baseLat, baseLon + dLat100m / kotlin.math.cos(Math.toRadians(baseLat))),
            PurePlantMath.CalPoint(2100.0, 1900.0, baseLat + dLat100m * 3.0, baseLon) // bad outlier
        )
        val analysis = PurePlantMath.analyzeCalibration(pts)
        assertNotNull(analysis.transform)
        assertTrue("Expected rms > 20m, got ${analysis.rmsMeters}", analysis.rmsMeters > 20.0)
        assertTrue("Expected at least one outlier detected", analysis.outlierIndices.isNotEmpty())
        assertTrue("Expected outlier index 3", 3 in analysis.outlierIndices)
    }

    @Test
    fun gpsConfidenceClassifiesFreshWeakAndStaleFixes() {
        val exc = PurePlantMath.gpsConfidence(5f, 1_000L)
        assertEquals("EXCELLENT", exc.level)
        assertFalse(exc.isWeakOrStale)

        val good = PurePlantMath.gpsConfidence(15f, 5_000L)
        assertEquals("GOOD", good.level)

        val fair = PurePlantMath.gpsConfidence(35f, 5_000L)
        assertEquals("FAIR", fair.level)

        val weak = PurePlantMath.gpsConfidence(75f, 2_000L)
        assertEquals("WEAK", weak.level)
        assertTrue(weak.isWeakOrStale)

        val stale = PurePlantMath.gpsConfidence(5f, 30_000L)
        assertEquals("WEAK", stale.level)
        assertTrue(stale.isWeakOrStale)
    }

    @Test
    fun nearestMusterPointAndDownwindFlareWorkAsExpected() {
        val nearRest = PurePlantMath.nearestMusterPoint(1875.7, 1756.0, null)
        assertEquals("MP-1", nearRest.point.id)
        assertEquals(0.0, nearRest.distanceMeters, 0.5)

        val nearGate = PurePlantMath.nearestMusterPoint(1967.0, 2100.0, null)
        assertEquals("MP-2", nearGate.point.id)
        assertTrue(nearGate.distanceMeters < 20.0)

        // Wind from North (0°) blows South (180°): point south of flare is downwind!
        assertTrue(PurePlantMath.isDownwindOfFlare(PurePlantMath.FLARE_ZONE_26_WX, PurePlantMath.FLARE_ZONE_26_WY + 180.0, 0.0, null))
        assertFalse(PurePlantMath.isDownwindOfFlare(PurePlantMath.FLARE_ZONE_26_WX, PurePlantMath.FLARE_ZONE_26_WY + 180.0, 180.0, null))
    }

    @Test
    fun hazardHysteresisPreventsBoundaryFlapping() {
        var st = PurePlantMath.HazardHysteresisState()
        st = PurePlantMath.stepHazardHysteresis(st, "26:2", confirmRequired = 2, clearRequired = 3)
        assertEquals("", st.activeKey) // 1st hit only pending
        st = PurePlantMath.stepHazardHysteresis(st, "26:2", confirmRequired = 2, clearRequired = 3)
        assertEquals("26:2", st.activeKey) // 2nd hit confirms

        st = PurePlantMath.stepHazardHysteresis(st, "", confirmRequired = 2, clearRequired = 3)
        assertEquals("26:2", st.activeKey) // 1st miss holds
        st = PurePlantMath.stepHazardHysteresis(st, "", confirmRequired = 2, clearRequired = 3)
        assertEquals("26:2", st.activeKey) // 2nd miss holds
        st = PurePlantMath.stepHazardHysteresis(st, "", confirmRequired = 2, clearRequired = 3)
        assertEquals("", st.activeKey) // 3rd miss clears
    }
}
