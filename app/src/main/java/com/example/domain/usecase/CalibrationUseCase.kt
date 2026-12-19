package com.example.domain.usecase

import com.example.data.CalibrationPoint
import com.example.data.GpsFix
import com.example.data.HelmertTransform
import com.example.data.PlantMath
import javax.inject.Inject

class CalibrationUseCase @Inject constructor() {
    fun solve(points: List<CalibrationPoint>): HelmertTransform? = PlantMath.solveCalibration(points)

    fun reproject(fix: GpsFix?, tf: HelmertTransform?): GpsFix? {
        if (fix == null) return null
        val wc = tf?.let { PlantMath.toWorld(fix.lat, fix.lon, it) }
        return fix.copy(wx = wc?.first, wy = wc?.second)
    }

    fun isNearExistingPoint(existing: List<CalibrationPoint>, lat: Double, lon: Double, thresholdMeters: Double = 15.0): Boolean {
        return existing.any { PlantMath.distanceMeters(it.lat, it.lon, lat, lon) < thresholdMeters }
    }

    fun defaultReferenceList(): List<CalibrationPoint> = listOf(PlantMath.DEFAULT_REFERENCE_POINT)
}
