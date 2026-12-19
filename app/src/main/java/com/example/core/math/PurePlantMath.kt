package com.example.core.math

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Pure Kotlin JVM math & geometry engine shared algorithmically with Web `web/js/core/math.js`.
 * Contains ZERO Android / Compose dependencies so it can be verified directly against
 * `shared/golden/math_vectors.json` via standard JUnit tests.
 */
object PurePlantMath {
    const val DEFAULT_WORLD_UNITS_PER_METER: Double = 1.8133

    data class CalPoint(
        val wx: Double,
        val wy: Double,
        val lat: Double,
        val lon: Double
    )

    data class Helmert(
        val p: Double,
        val q: Double,
        val tx: Double,
        val ty: Double,
        val originLat: Double,
        val originLon: Double,
        val errorMeters: Double
    )

    data class ModelFootprint(
        val type: Int,
        val x: Float,
        val z: Float,
        val a: Float,
        val b: Float,
        val rot: Float,
        val eqIndex: Int
    )

    data class PolygonEntry(
        val id: Int,
        val points: List<Pair<Float, Float>>
    )

    data class TrackSample(
        val timeMs: Long,
        val lat: Double,
        val lon: Double,
        val accMeters: Int
    )

    val DEFAULT_REFERENCE_POINT = CalPoint(
        wx = 1875.7,
        wy = 1756.0,
        lat = 30.4131707,
        lon = 47.6091658
    )

    fun mapPolygonPoints(points: List<Pair<Float, Float>>): List<Pair<Float, Float>> {
        return points.map { (x, z) -> Pair(2190f + 10f * x, 1240f + 10f * z) }
    }

    fun polygonArea(points: List<Pair<Float, Float>>): Double {
        if (points.size < 3) return 0.0
        var a = 0.0
        for (i in points.indices) {
            val p = points[i]
            val q = points[(i + 1) % points.size]
            a += p.first.toDouble() * q.second - q.first.toDouble() * p.second
        }
        return abs(a / 2.0)
    }

    fun polygonAreaDouble(points: List<Pair<Double, Double>>): Double {
        if (points.size < 3) return 0.0
        var a = 0.0
        for (i in points.indices) {
            val p = points[i]
            val q = points[(i + 1) % points.size]
            a += p.first * q.second - q.first * p.second
        }
        return abs(a / 2.0)
    }

    fun pointInPolygon(x: Float, y: Float, poly: List<Pair<Float, Float>>): Boolean {
        var inside = false
        var j = poly.lastIndex
        for (i in poly.indices) {
            val pi = poly[i]
            val pj = poly[j]
            if ((pi.second > y) != (pj.second > y) &&
                x < (pj.first - pi.first) * (y - pi.second) / (pj.second - pi.second) + pi.first
            ) {
                inside = !inside
            }
            j = i
        }
        return inside
    }

    fun zoneAt(wx: Float, wy: Float, polygons: List<PolygonEntry>): Int {
        var bestId = 0
        var bestArea = Double.MAX_VALUE
        for (entry in polygons) {
            val mp = mapPolygonPoints(entry.points)
            val area = polygonArea(mp)
            if (area < bestArea && pointInPolygon(wx, wy, mp)) {
                bestId = entry.id
                bestArea = area
            }
        }
        return bestId
    }

    fun enu(lat: Double, lon: Double, originLat: Double, originLon: Double): Pair<Double, Double> {
        val latRad = originLat * PI / 180.0
        val mPerDegLat = 111132.92 - 559.82 * cos(2.0 * latRad) + 1.175 * cos(4.0 * latRad)
        val mPerDegLon = 111412.84 * cos(latRad) - 93.5 * cos(3.0 * latRad)
        val dx = (lon - originLon) * mPerDegLon
        val dy = (lat - originLat) * mPerDegLat
        return Pair(dx, dy)
    }

    fun distanceMeters(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val (dx, dy) = enu(lat2, lon2, lat1, lon1)
        return hypot(dx, dy)
    }

    fun isInsidePlantBounds(wx: Double, wy: Double): Boolean {
        return wx in 1100.0..3300.0 && wy in -100.0..2600.0
    }

    private fun singlePointTransform(pt: CalPoint): Helmert {
        return Helmert(
            p = DEFAULT_WORLD_UNITS_PER_METER,
            q = 0.0,
            tx = pt.wx,
            ty = pt.wy,
            originLat = pt.lat,
            originLon = pt.lon,
            errorMeters = 0.0
        )
    }

    fun solveCalibration(cal: List<CalPoint>): Helmert? {
        if (cal.isEmpty()) return null
        if (cal.size == 1) return singlePointTransform(cal[0])

        val origin = cal[0]
        val maxSpanMeters = cal.maxOf { distanceMeters(origin.lat, origin.lon, it.lat, it.lon) }
        if (maxSpanMeters < 2.0) {
            return singlePointTransform(cal.last())
        }

        val m = Array(4) { DoubleArray(5) }
        val rows = mutableListOf<Pair<DoubleArray, Double>>()
        for (c in cal) {
            val (ex, ey) = enu(c.lat, c.lon, origin.lat, origin.lon)
            rows.add(doubleArrayOf(ex, ey, 1.0, 0.0) to c.wx)
            rows.add(doubleArrayOf(-ey, ex, 0.0, 1.0) to c.wy)
        }
        for ((vec, target) in rows) {
            for (i in 0 until 4) {
                for (j in 0 until 4) {
                    m[i][j] += vec[i] * vec[j]
                }
                m[i][4] += vec[i] * target
            }
        }
        for (i in 0 until 4) {
            var pv = i
            for (r in i + 1 until 4) {
                if (abs(m[r][i]) > abs(m[pv][i])) pv = r
            }
            val tmp = m[i]
            m[i] = m[pv]
            m[pv] = tmp
            if (abs(m[i][i]) < 1e-6) return singlePointTransform(cal.last())
            for (r in 0 until 4) {
                if (r != i) {
                    val f = m[r][i] / m[i][i]
                    for (j in i..4) m[r][j] -= f * m[i][j]
                }
            }
        }
        val p = m[0][4] / m[0][0]
        val q = m[1][4] / m[1][1]
        val tx = m[2][4] / m[2][2]
        val ty = m[3][4] / m[3][3]
        var sqErr = 0.0
        for (c in cal) {
            val (ex, ey) = enu(c.lat, c.lon, origin.lat, origin.lon)
            val wx = p * ex + q * ey + tx
            val wy = q * ex - p * ey + ty
            sqErr += (wx - c.wx) * (wx - c.wx) + (wy - c.wy) * (wy - c.wy)
        }
        val scale = hypot(p, q)
        if (scale < 1e-6) return singlePointTransform(cal.last())
        val errM = sqrt(sqErr / cal.size) / scale
        return Helmert(p, q, tx, ty, origin.lat, origin.lon, errM)
    }

    fun toWorld(lat: Double, lon: Double, tf: Helmert): Pair<Double, Double> {
        val (ex, ey) = enu(lat, lon, tf.originLat, tf.originLon)
        return Pair(tf.p * ex + tf.q * ey + tf.tx, tf.q * ex - tf.p * ey + tf.ty)
    }

    /**
     * Exact parity with Web `auditEquipmentType` regex priority order.
     */
    fun auditEquipmentType(tag: String, desc: String): String {
        val s = "$tag $desc".lowercase(Locale.ROOT)
        return when {
            Regex("pump").containsMatchIn(s) -> "مضخة"
            Regex("tank|drum|receiver|boot|vessel|separator").containsMatchIn(s) -> "خزان / وعاء"
            Regex("heater|economizer|cooler|exchanger").containsMatchIn(s) -> "مسخن / مبادل"
            Regex("filter|coalescer").containsMatchIn(s) -> "مرشح"
            Regex("package|skid|unit").containsMatchIn(s) -> "حزمة / وحدة"
            Regex("house|building|shelter|substation|ler").containsMatchIn(s) -> "مبنى / مظلة"
            Regex("metering").containsMatchIn(s) -> "حزمة قياس"
            Regex("pond|sump").containsMatchIn(s) -> "حوض / تجميع"
            else -> "معدة"
        }
    }

    /**
     * Separating Axis Theorem (SAT) oriented-bounding-box overlap count.
     */
    fun computeOverlapCount(models3d: List<ModelFootprint>, gap: Float = 0.6f): Int {
        fun footprint(q: ModelFootprint): Pair<Float, Float> {
            return when (q.type) {
                0 -> {
                    val s = if (q.a > 0f) q.a else 1f
                    Pair(2f * s, 0.9f * s)
                }
                1, 4 -> Pair(2f * q.a, 2f * q.a)
                2, 3 -> Pair(q.a + 2f * q.b, 2f * q.b)
                10 -> Pair(2.2f, 2.2f)
                11 -> Pair(2f * q.a + 1.2f, 2f * q.a)
                else -> Pair(q.a, q.b)
            }
        }

        fun corners(q: ModelFootprint): Array<Pair<Float, Float>> {
            val (fw, fd) = footprint(q)
            val w = fw + gap
            val d = fd + gap
            val c = cos(q.rot.toDouble()).toFloat()
            val s = sin(q.rot.toDouble()).toFloat()
            val pts = arrayOf(
                Pair(-w / 2f, -d / 2f),
                Pair(w / 2f, -d / 2f),
                Pair(w / 2f, d / 2f),
                Pair(-w / 2f, d / 2f)
            )
            return Array(4) { i ->
                val p = pts[i]
                Pair(q.x + p.first * c + p.second * s, q.z - p.first * s + p.second * c)
            }
        }

        fun hit(a: Array<Pair<Float, Float>>, b: Array<Pair<Float, Float>>): Boolean {
            val polys = arrayOf(a, b)
            for (poly in polys) {
                for (i in 0 until 4) {
                    val p0 = poly[i]
                    val p1 = poly[(i + 1) % 4]
                    val ex = p1.first - p0.first
                    val ey = p1.second - p0.second
                    val len = hypot(ex.toDouble(), ey.toDouble()).toFloat()
                    if (len < 1e-6f) continue
                    val nx = -ey / len
                    val ny = ex / len
                    var minA = Float.MAX_VALUE
                    var maxA = -Float.MAX_VALUE
                    for (p in a) {
                        val v = p.first * nx + p.second * ny
                        if (v < minA) minA = v
                        if (v > maxA) maxA = v
                    }
                    var minB = Float.MAX_VALUE
                    var maxB = -Float.MAX_VALUE
                    for (p in b) {
                        val v = p.first * nx + p.second * ny
                        if (v < minB) minB = v
                        if (v > maxB) maxB = v
                    }
                    if (maxA < minB || maxB < minA) return false
                }
            }
            return true
        }

        val cbs = models3d.map { q ->
            val cs = corners(q)
            val xs = cs.map { it.first }
            val zs = cs.map { it.second }
            Triple(cs, xs.min() to xs.max(), zs.min() to zs.max())
        }
        var ov = 0
        for (i in models3d.indices) {
            for (j in i + 1 until models3d.size) {
                if (models3d[i].eqIndex >= 0 && models3d[i].eqIndex == models3d[j].eqIndex) continue
                val (_, xr1, zr1) = cbs[i]
                val (_, xr2, zr2) = cbs[j]
                if (xr1.second < xr2.first || xr2.second < xr1.first ||
                    zr1.second < zr2.first || zr2.second < zr1.first
                ) continue
                if (hit(cbs[i].first, cbs[j].first)) ov++
            }
        }
        return ov
    }

    /**
     * Pure WGS84 → approximate UTM Zone 38N/39N projection helper (parity with web math module).
     */
    fun toUtm(latDeg: Double, lonDeg: Double): Triple<Int, Double, Double> {
        val zone = (((lonDeg + 180.0) / 6.0).toInt() % 60) + 1
        val a = 6378137.0
        val eccSq = 0.00669438
        val k0 = 0.9996
        val latRad = latDeg * PI / 180.0
        val lonRad = lonDeg * PI / 180.0
        val lonOriginRad = ((zone - 1) * 6 - 180 + 3) * PI / 180.0
        val eccPrimeSq = eccSq / (1.0 - eccSq)
        val n = a / sqrt(1.0 - eccSq * sin(latRad) * sin(latRad))
        val t = kotlin.math.tan(latRad) * kotlin.math.tan(latRad)
        val c = eccPrimeSq * cos(latRad) * cos(latRad)
        val aa = cos(latRad) * (lonRad - lonOriginRad)
        val m = a * (
            (1.0 - eccSq / 4.0 - 3.0 * eccSq * eccSq / 64.0 - 5.0 * eccSq * eccSq * eccSq / 256.0) * latRad -
                (3.0 * eccSq / 8.0 + 3.0 * eccSq * eccSq / 32.0 + 45.0 * eccSq * eccSq * eccSq / 1024.0) * sin(2.0 * latRad) +
                (15.0 * eccSq * eccSq / 256.0 + 45.0 * eccSq * eccSq * eccSq / 1024.0) * sin(4.0 * latRad) -
                (35.0 * eccSq * eccSq * eccSq / 3072.0) * sin(6.0 * latRad)
            )
        val easting = k0 * n * (
            aa + (1.0 - t + c) * aa * aa * aa / 6.0 +
                (5.0 - 18.0 * t + t * t + 72.0 * c - 58.0 * eccPrimeSq) * aa * aa * aa * aa * aa / 120.0
            ) + 500000.0
        var northing = k0 * (
            m + n * kotlin.math.tan(latRad) * (
                aa * aa / 2.0 + (5.0 - t + 9.0 * c + 4.0 * c * c) * aa * aa * aa * aa / 24.0 +
                    (61.0 - 58.0 * t + t * t + 600.0 * c - 330.0 * eccPrimeSq) * aa * aa * aa * aa * aa * aa / 720.0
                )
            )
        if (latDeg < 0.0) northing += 10000000.0
        return Triple(zone, easting, northing)
    }

    fun buildGpxXml(track: List<TrackSample>, fileNameBase: String): String {
        val iso = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        val sb = StringBuilder()
        sb.append("""<?xml version="1.0" encoding="UTF-8"?>""")
        sb.append("""<gpx version="1.1" creator="PTW DGS ZME" xmlns="http://www.topografix.com/GPX/1/1">""")
        sb.append("<metadata><name>").append(fileNameBase).append("</name>")
        sb.append("<time>").append(iso.format(Date())).append("</time></metadata>")
        sb.append("<trk><name>").append(fileNameBase).append("</name><trkseg>")
        var prevT = 0L
        track.forEachIndexed { idx, pt ->
            if (idx > 0 && pt.timeMs - prevT > 60_000L) {
                sb.append("</trkseg><trkseg>")
            }
            sb.append("""<trkpt lat="${pt.lat}" lon="${pt.lon}">""")
            sb.append("<time>").append(iso.format(Date(pt.timeMs))).append("</time>")
            sb.append("<extensions><accuracy_m>${pt.accMeters}</accuracy_m></extensions>")
            sb.append("</trkpt>")
            prevT = pt.timeMs
        }
        sb.append("</trkseg></trk></gpx>")
        return sb.toString()
    }

    fun parseCsv(text: String): List<List<String>> {
        val clean = text.removePrefix("\uFEFF")
        val rows = mutableListOf<List<String>>()
        var row = mutableListOf<String>()
        val cell = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < clean.length) {
            val ch = clean[i]
            if (inQuotes) {
                if (ch == '"') {
                    if (i + 1 < clean.length && clean[i + 1] == '"') {
                        cell.append('"')
                        i++
                    } else {
                        inQuotes = false
                    }
                } else {
                    cell.append(ch)
                }
            } else {
                when (ch) {
                    '"' -> inQuotes = true
                    ',' -> {
                        row.add(cell.toString())
                        cell.clear()
                    }
                    '\n' -> {
                        row.add(cell.toString())
                        cell.clear()
                        if (row.any { it.isNotBlank() }) rows.add(row)
                        row = mutableListOf()
                    }
                    '\r' -> Unit
                    else -> cell.append(ch)
                }
            }
            i++
        }
        if (cell.isNotEmpty() || row.isNotEmpty()) {
            row.add(cell.toString())
            if (row.any { it.isNotBlank() }) rows.add(row)
        }
        return rows
    }

    // ------------------------------------------------------------------
    // Phase (ج): GPS, Calibration Outliers, Muster, Wind & Confidence
    // ------------------------------------------------------------------

    data class CalResidual(
        val index: Int,
        val residualMeters: Double,
        val isOutlier: Boolean
    )

    data class CalibrationAnalysis(
        val transform: Helmert?,
        val rmsMeters: Double,
        val maxMeters: Double,
        val residuals: List<CalResidual>,
        val outlierIndices: List<Int>
    )

    fun analyzeCalibration(cal: List<CalPoint>): CalibrationAnalysis {
        val tf = solveCalibration(cal)
            ?: return CalibrationAnalysis(null, 0.0, 0.0, emptyList(), emptyList())
        if (cal.size <= 1) {
            return CalibrationAnalysis(
                transform = tf,
                rmsMeters = 0.0,
                maxMeters = 0.0,
                residuals = cal.indices.map { CalResidual(it, 0.0, false) },
                outlierIndices = emptyList()
            )
        }
        val ppm = hypot(tf.p, tf.q).coerceAtLeast(1e-6)
        val rawMeters = cal.map { pt ->
            val (px, py) = toWorld(pt.lat, pt.lon, tf)
            hypot(px - pt.wx, py - pt.wy) / ppm
        }
        val rms = sqrt(rawMeters.sumOf { it * it } / rawMeters.size)
        val maxM = rawMeters.maxOrNull() ?: 0.0
        val sorted = rawMeters.sorted()
        val median = if (sorted.size % 2 == 1) sorted[sorted.size / 2]
            else (sorted[sorted.size / 2 - 1] + sorted[sorted.size / 2]) / 2.0
        val medThreshold = maxOf(8.0, median * 2.5)
        val subRmsList: List<Double?> = if (cal.size >= 4 && rms > 5.0) {
            cal.indices.map { idx ->
                val subset = cal.filterIndexed { j, _ -> j != idx }
                val subTf = solveCalibration(subset)
                if (subTf != null) {
                    val subPpm = hypot(subTf.p, subTf.q).coerceAtLeast(1e-6)
                    val subErrSq = subset.sumOf { pt ->
                        val (px, py) = toWorld(pt.lat, pt.lon, subTf)
                        val e = hypot(px - pt.wx, py - pt.wy) / subPpm
                        e * e
                    }
                    sqrt(subErrSq / subset.size)
                } else {
                    null
                }
            }
        } else {
            emptyList()
        }
        val minSubRms = subRmsList.filterNotNull().minOrNull() ?: Double.POSITIVE_INFINITY
        val residuals = rawMeters.mapIndexed { idx, r ->
            val isOut = when {
                cal.size >= 4 && rms > 5.0 -> {
                    val subRms = subRmsList.getOrNull(idx)
                    if (subRms != null) {
                        val isCollapse = subRms < rms * 0.45 && subRms <= minSubRms * 1.5 + 0.5
                        val isResidualOutlier = r > medThreshold && subRms < rms * 0.70
                        isCollapse || isResidualOutlier
                    } else {
                        false
                    }
                }
                cal.size == 3 -> r > medThreshold
                else -> false
            }
            CalResidual(idx, r, isOut)
        }
        return CalibrationAnalysis(
            transform = tf,
            rmsMeters = rms,
            maxMeters = maxM,
            residuals = residuals,
            outlierIndices = residuals.filter { it.isOutlier }.map { it.index }
        )
    }

    data class GpsConfidenceInfo(
        val level: String, // EXCELLENT, GOOD, FAIR, WEAK
        val labelAr: String,
        val labelEn: String,
        val scorePercent: Int,
        val isWeakOrStale: Boolean
    )

    fun gpsConfidence(accMeters: Float, ageMs: Long): GpsConfidenceInfo {
        val stale = ageMs > 20_000L
        if (stale || accMeters > 45f) {
            val pct = when {
                stale -> 15
                accMeters > 90f -> 10
                else -> 25
            }
            val msgAr = if (stale) "إشارة قديمة/متوقفة" else "ضعيف (±${accMeters.toInt()} م)"
            val msgEn = if (stale) "Stale signal" else "Weak (±${accMeters.toInt()} m)"
            return GpsConfidenceInfo("WEAK", msgAr, msgEn, pct, true)
        }
        return when {
            accMeters <= 8f -> GpsConfidenceInfo("EXCELLENT", "ممتاز (±${accMeters.toInt()} م)", "Excellent (±${accMeters.toInt()} m)", 95, false)
            accMeters <= 20f -> GpsConfidenceInfo("GOOD", "جيد (±${accMeters.toInt()} م)", "Good (±${accMeters.toInt()} m)", 76, false)
            else -> GpsConfidenceInfo("FAIR", "متوسط (±${accMeters.toInt()} م)", "Fair (±${accMeters.toInt()} m)", 50, false)
        }
    }

    data class MusterPoint(
        val id: String,
        val zoneId: Int,
        val labelAr: String,
        val labelEn: String,
        val wx: Double,
        val wy: Double,
        val isSchematic: Boolean = true
    )

    val SCHEMATIC_MUSTER_POINTS = listOf(
        MusterPoint("MP-1", 1, "نقطة تجمع الاستراحة / الإدارة (تخطيطي)", "Admin / Rest Muster (Schematic)", 1875.7, 1756.0, true),
        MusterPoint("MP-2", 28, "نقطة تجمع البوابة الرئيسية (تخطيطي)", "Main Gate Muster (Schematic)", 1967.0, 2119.0, true)
    )

    data class MusterGuidance(
        val point: MusterPoint,
        val distanceMeters: Double,
        val bearingDeg: Double,
        val cardinalAr: String
    )

    fun cardinalAr(bearingDeg: Double): String {
        val dirs = listOf("شمال", "شمال شرق", "شرق", "جنوب شرق", "جنوب", "جنوب غرب", "غرب", "شمال غرب")
        val norm = ((bearingDeg % 360.0) + 360.0) % 360.0
        val idx = (((norm + 22.5) / 45.0).toInt()) % 8
        return dirs[idx]
    }

    fun nearestMusterPoint(wx: Double, wy: Double, tf: Helmert?): MusterGuidance {
        val ppm = tf?.let { hypot(it.p, it.q) }?.takeIf { it > 0.05 } ?: DEFAULT_WORLD_UNITS_PER_METER
        val best = SCHEMATIC_MUSTER_POINTS.minByOrNull { hypot(it.wx - wx, it.wy - wy) }
            ?: SCHEMATIC_MUSTER_POINTS.first()
        val dx = best.wx - wx
        val dy = best.wy - wy
        val distM = hypot(dx, dy) / ppm
        val deg = if (tf != null) {
            val det = tf.p * tf.p + tf.q * tf.q
            val east = (tf.p * dx + tf.q * dy) / det
            val north = (tf.q * dx - tf.p * dy) / det
            ((kotlin.math.atan2(east, north) * 180.0 / PI) + 360.0) % 360.0
        } else {
            ((kotlin.math.atan2(dx, -dy) * 180.0 / PI) + 360.0) % 360.0
        }
        return MusterGuidance(best, distM, deg, cardinalAr(deg))
    }

    const val FLARE_ZONE_26_WX = 1776.0
    const val FLARE_ZONE_26_WY = 343.0

    fun isDownwindOfFlare(
        wx: Double,
        wy: Double,
        windFromDeg: Double,
        tf: Helmert?,
        maxDistanceMeters: Double = 260.0,
        halfAngleDeg: Double = 32.0
    ): Boolean {
        val ppm = tf?.let { hypot(it.p, it.q) }?.takeIf { it > 0.05 } ?: DEFAULT_WORLD_UNITS_PER_METER
        val dx = wx - FLARE_ZONE_26_WX
        val dy = wy - FLARE_ZONE_26_WY
        val distM = hypot(dx, dy) / ppm
        if (distM > maxDistanceMeters || distM < 1.0) return false

        val blowToDeg = (windFromDeg + 180.0) % 360.0
        val userFromFlareDeg = if (tf != null) {
            val det = tf.p * tf.p + tf.q * tf.q
            val east = (tf.p * dx + tf.q * dy) / det
            val north = (tf.q * dx - tf.p * dy) / det
            ((kotlin.math.atan2(east, north) * 180.0 / PI) + 360.0) % 360.0
        } else {
            ((kotlin.math.atan2(dx, -dy) * 180.0 / PI) + 360.0) % 360.0
        }
        val diff = abs(((userFromFlareDeg - blowToDeg + 540.0) % 360.0) - 180.0)
        return diff <= halfAngleDeg
    }

    data class HazardHysteresisState(
        val activeKey: String = "",
        val pendingKey: String = "",
        val pendingHits: Int = 0,
        val missCount: Int = 0
    )

    fun stepHazardHysteresis(
        state: HazardHysteresisState,
        candidateKey: String,
        confirmRequired: Int = 2,
        clearRequired: Int = 3
    ): HazardHysteresisState {
        val cReq = confirmRequired.coerceAtLeast(1)
        val clrReq = clearRequired.coerceAtLeast(1)
        return if (candidateKey.isNotEmpty()) {
            if (candidateKey == state.activeKey) {
                state.copy(pendingKey = "", pendingHits = 0, missCount = 0)
            } else {
                val hits = if (state.pendingKey == candidateKey) state.pendingHits + 1 else 1
                if (hits >= cReq) {
                    HazardHysteresisState(activeKey = candidateKey, pendingKey = "", pendingHits = 0, missCount = 0)
                } else {
                    state.copy(pendingKey = candidateKey, pendingHits = hits, missCount = 0)
                }
            }
        } else {
            if (state.activeKey.isEmpty()) {
                HazardHysteresisState()
            } else {
                val misses = state.missCount + 1
                if (misses >= clrReq) HazardHysteresisState()
                else state.copy(pendingKey = "", pendingHits = 0, missCount = misses)
            }
        }
    }
}
