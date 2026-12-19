package com.example.domain.usecase

import com.example.data.GpsFix
import com.example.data.HelmertTransform
import com.example.data.PlantDataset
import com.example.data.PlantMath
import javax.inject.Inject
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin

data class HazardEvaluation(
    val hazardZoneId: Int,
    val mode: Int, // 0 none, 1 near, 2 inside
    val messageAr: String?,
    val zoneIdAtFix: Int,
    val inPlantBounds: Boolean
)

class HazardCheckUseCase @Inject constructor() {
    operator fun invoke(
        dataset: PlantDataset,
        fix: GpsFix,
        tf: HelmertTransform
    ): HazardEvaluation {
        val wxD = fix.wx ?: return HazardEvaluation(0, 0, null, 0, false)
        val wyD = fix.wy ?: return HazardEvaluation(0, 0, null, 0, false)
        if (!PlantMath.isInsidePlantBounds(wxD, wyD)) {
            return HazardEvaluation(0, 0, null, 0, false)
        }
        val wx = wxD.toFloat()
        val wy = wyD.toFloat()
        val zoneAtFix = PlantMath.zoneAt(wx, wy, dataset.zonePolygons)

        if (fix.acc > 80f) {
            return HazardEvaluation(0, 0, null, zoneAtFix, true)
        }

        val ppm = hypot(tf.p, tf.q).toFloat()
        val r = min(fix.acc, 60f) * ppm
        var hz = 0
        var mode = 0

        for ((hzId, _) in dataset.hazards) {
            if (mode == 2) break
            val zp = dataset.zonePolygons[hzId] ?: continue
            val poly = PlantMath.mapPolygon(zp)
            if (PlantMath.pointInPolygon(wx, wy, poly)) {
                hz = hzId
                mode = 2
                break
            }
            if (mode == 0 && fix.acc >= 5f) {
                for (k in 0 until 8) {
                    val a = k * PI / 4.0
                    if (PlantMath.pointInPolygon(wx + r * cos(a).toFloat(), wy + r * sin(a).toFloat(), poly)) {
                        hz = hzId
                        mode = 1
                        break
                    }
                }
            }
        }

        val msg = if (hz > 0) {
            val zName = dataset.zones.firstOrNull { it.id == hz }?.nameAr ?: "منطقة $hz"
            if (mode == 2) "تنبيه: ${dataset.hazards[hz]}"
            else "تنبيه: قد تكون قرب «$zName» (دقة GPS ±${fix.acc.toInt()} م). ${dataset.hazards[hz]}"
        } else null

        return HazardEvaluation(hz, mode, msg, zoneAtFix, true)
    }
}
