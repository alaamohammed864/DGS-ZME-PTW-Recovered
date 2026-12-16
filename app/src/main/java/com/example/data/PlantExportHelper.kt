package com.example.data

import android.content.Context
import android.content.SharedPreferences
import android.util.Xml
import org.json.JSONArray
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

object PlantMath {
    private val mapPolygonsCache = mutableMapOf<Int, List<Pair<Float, Float>>>()
    private val mapAreaCache = mutableMapOf<Int, Double>()

    fun mapPolygon(poly: ZonePolygonData): List<Pair<Float, Float>> {
        return mapPolygonsCache.getOrPut(poly.id) {
            poly.points.map { (x, z) -> Pair(2190f + 10f * x, 1240f + 10f * z) }
        }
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

    fun zoneAt(wx: Float, wy: Float, zonePolygons: Map<Int, ZonePolygonData>): Int {
        var bestId = 0
        var bestArea = Double.MAX_VALUE
        for ((id, zp) in zonePolygons) {
            val mp = mapPolygon(zp)
            val area = mapAreaCache.getOrPut(id) { polygonArea(mp) }
            if (area < bestArea && pointInPolygon(wx, wy, mp)) {
                bestId = id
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

    // Verified directly from CAD N/E coordinates on plant_map.png (2.720 px/m * 1660/2490)
    private const val DEFAULT_WORLD_UNITS_PER_METER = 1.8133

    // Default field reference point: جملون / بناية الاستراحة (Operators Facilities, Zone 1)
    val DEFAULT_REFERENCE_POINT = CalibrationPoint(
        wx = 1875.7,
        wy = 1756.0,
        lat = 30.4131707,
        lon = 47.6091658
    )

    fun isInsidePlantBounds(wx: Double, wy: Double): Boolean {
        return wx in 1100.0..3300.0 && wy in -100.0..2600.0
    }

    private fun singlePointTransform(pt: CalibrationPoint): HelmertTransform {
        return HelmertTransform(
            p = DEFAULT_WORLD_UNITS_PER_METER,
            q = 0.0,
            tx = pt.wx,
            ty = pt.wy,
            originLat = pt.lat,
            originLon = pt.lon,
            errorMeters = 0.0
        )
    }

    fun solveCalibration(cal: List<CalibrationPoint>): HelmertTransform? {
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
        return HelmertTransform(p, q, tx, ty, origin.lat, origin.lon, errM)
    }

    fun toWorld(lat: Double, lon: Double, tf: HelmertTransform): Pair<Double, Double> {
        val (ex, ey) = enu(lat, lon, tf.originLat, tf.originLon)
        return Pair(tf.p * ex + tf.q * ey + tf.tx, tf.q * ex - tf.p * ey + tf.ty)
    }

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

    fun computeOverlapCount(models3d: List<Model3DItem>, gap: Float = 0.6f): Int {
        fun footprint(q: Model3DItem): Pair<Float, Float> {
            val t = q.type
            val a = q.a
            val b = q.b
            return when (t) {
                0 -> {
                    val s = if (a > 0f) a else 1f
                    Pair(2f * s, 0.9f * s)
                }
                1 -> Pair(2f * a, 2f * a)
                2, 3 -> Pair(a + 2f * b, 2f * b)
                4 -> Pair(2f * a, 2f * a)
                10 -> Pair(2.2f, 2.2f)
                11 -> Pair(2f * a + 1.2f, 2f * a)
                else -> Pair(a, b)
            }
        }

        fun corners(q: Model3DItem): Array<Pair<Float, Float>> {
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

    fun buildAudit(
        dataset: PlantDataset,
        activeRecords: List<EquipmentRecord>,
        activeModels: List<Model3DItem>
    ): AuditSummary {
        val modelLinkedIndices = activeModels.map { it.eqIndex }.filter { it >= 0 }.toSet()
        val tagCounts = mutableMapOf<String, Int>()
        val missing = mutableListOf<EquipmentRecord>()
        var linkedCount = 0
        var byOthersCount = 0

        for (rec in activeRecords) {
            if (rec.tag.contains("BY OTHERS", ignoreCase = true)) {
                byOthersCount++
            }
            val normTag = rec.tag.uppercase(Locale.ROOT).replace(Regex("\\s+"), "")
            tagCounts[normTag] = (tagCounts[normTag] ?: 0) + 1
            if (rec.index >= 0 && modelLinkedIndices.contains(rec.index)) {
                linkedCount++
            } else {
                missing.add(rec)
            }
        }

        val dupTags = tagCounts.entries
            .filter { it.value > 1 }
            .sortedByDescending { it.value }
            .map { it.key to it.value }

        val areaRows = dataset.zones.map { z ->
            val zItems = activeRecords.filter { it.areaId == z.id }
            val zLinked = zItems.count { it.index >= 0 && modelLinkedIndices.contains(it.index) }
            val notes = dataset.areaRef[z.id].orEmpty()
            AreaAuditRow(
                id = z.id,
                nameAr = z.nameAr,
                items = zItems.size,
                linked = zLinked,
                missing = zItems.size - zLinked,
                notes = notes
            )
        }

        val total = activeRecords.size
        val pct = if (total > 0) ((linkedCount * 100.0) / total).toInt() else 0
        val overlaps = computeOverlapCount(activeModels, 0.6f)

        return AuditSummary(
            totalRecords = total,
            linkedCount = linkedCount,
            missingItems = missing,
            duplicateTags = dupTags,
            proposedCount = total,
            byOthersCount = byOthersCount,
            overlapCount = overlaps,
            coveragePercent = pct,
            areaRows = areaRows
        )
    }
}

object PlantExportHelper {
    fun buildGpxXml(track: List<TrackPoint>, fileNameBase: String): String {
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

    private fun csvQuote(s: String): String = "\"" + s.replace("\"", "\"\"") + "\""

    fun buildRegisterCsv(rows: List<EquipmentRecord>, logs: List<RegisterChangeLog>): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte())) // UTF-8 BOM
        val lines = mutableListOf(
            "Area,POS,Tag,Description,Type,Supplier,Model status,Position status,Record status"
        )
        for (r in rows) {
            val type = PlantMath.auditEquipmentType(r.tag, r.desc)
            val supplier = if (r.tag.contains("BY OTHERS", true)) "BY OTHERS" else ""
            val modelStatus = if (r.hasModel) "Modeled (Linked)" else "No 3D model"
            val recStatus = when {
                r.isAdded -> "Added"
                r.isDeleted -> "Deleted"
                r.isModified -> "Modified"
                else -> "Original"
            }
            lines.add(
                listOf(
                    r.areaId.toString(),
                    r.pos,
                    r.tag,
                    r.desc,
                    type,
                    supplier,
                    modelStatus,
                    "Proposed / Unverified",
                    recStatus
                ).joinToString(",") { csvQuote(it) }
            )
        }
        out.write(lines.joinToString("\r\n").toByteArray(Charsets.UTF_8))
        return out.toByteArray()
    }

    fun buildRegisterXlsx(rows: List<EquipmentRecord>, logs: List<RegisterChangeLog>): ByteArray {
        val sheet1Rows = mutableListOf(
            listOf("Area", "POS", "Tag", "Description", "Type", "Supplier", "Model status", "Position status", "Record status")
        )
        for (r in rows) {
            val type = PlantMath.auditEquipmentType(r.tag, r.desc)
            val supplier = if (r.tag.contains("BY OTHERS", true)) "BY OTHERS" else ""
            val modelStatus = if (r.hasModel) "Modeled (Linked)" else "No 3D model"
            val recStatus = when {
                r.isAdded -> "Added"
                r.isDeleted -> "Deleted"
                r.isModified -> "Modified"
                else -> "Original"
            }
            sheet1Rows.add(
                listOf(
                    r.areaId.toString(), r.pos, r.tag, r.desc, type, supplier,
                    modelStatus, "Proposed / Unverified", recStatus
                )
            )
        }
        val sheet2Rows = mutableListOf(listOf("Time", "Action", "POS", "Details", "Reason"))
        for (l in logs) {
            sheet2Rows.add(listOf(l.timestamp, l.action, l.pos, l.detail, l.reason))
        }

        fun xmlEsc(s: String): String = s
            .replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")

        fun colName(c: Int): String {
            var n = c
            val sb = StringBuilder()
            while (n >= 0) {
                sb.insert(0, ('A' + (n % 26)))
                n = n / 26 - 1
            }
            return sb.toString()
        }

        fun buildSheetXml(data: List<List<String>>): String {
            val sb = StringBuilder()
            sb.append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
            sb.append("""<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"><sheetData>""")
            data.forEachIndexed { rIdx, row ->
                sb.append("""<row r="${rIdx + 1}">""")
                row.forEachIndexed { cIdx, cell ->
                    val ref = "${colName(cIdx)}${rIdx + 1}"
                    sb.append("""<c r="$ref" t="inlineStr"><is><t>${xmlEsc(cell)}</t></is></c>""")
                }
                sb.append("</row>")
            }
            sb.append("</sheetData></worksheet>")
            return sb.toString()
        }

        val files = mapOf(
            "[Content_Types].xml" to """<?xml version="1.0" encoding="UTF-8" standalone="yes"?><Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types"><Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/><Default Extension="xml" ContentType="application/xml"/><Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/><Override PartName="/xl/worksheets/sheet1.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/><Override PartName="/xl/worksheets/sheet2.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/></Types>""",
            "_rels/.rels" to """<?xml version="1.0" encoding="UTF-8" standalone="yes"?><Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/></Relationships>""",
            "xl/workbook.xml" to """<?xml version="1.0" encoding="UTF-8" standalone="yes"?><workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships"><sheets><sheet name="Equipment" sheetId="1" r:id="rId1"/><sheet name="ChangeLog" sheetId="2" r:id="rId2"/></sheets></workbook>""",
            "xl/_rels/workbook.xml.rels" to """<?xml version="1.0" encoding="UTF-8" standalone="yes"?><Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet1.xml"/><Relationship Id="rId2" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet2.xml"/></Relationships>""",
            "xl/worksheets/sheet1.xml" to buildSheetXml(sheet1Rows),
            "xl/worksheets/sheet2.xml" to buildSheetXml(sheet2Rows)
        )

        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            for ((name, content) in files) {
                zos.putNextEntry(ZipEntry(name))
                zos.write(content.toByteArray(Charsets.UTF_8))
                zos.closeEntry()
            }
        }
        return baos.toByteArray()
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

    fun parseXlsx(bytes: ByteArray): List<List<String>> {
        val entries = mutableMapOf<String, ByteArray>()
        ZipInputStream(ByteArrayInputStream(bytes)).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                if (!entry.isDirectory) {
                    entries[entry.name] = zis.readBytes()
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }
        val sharedStrings = mutableListOf<String>()
        entries["xl/sharedStrings.xml"]?.let { ssBytes ->
            val parser = Xml.newPullParser()
            parser.setInput(ByteArrayInputStream(ssBytes), "UTF-8")
            var event = parser.eventType
            var inSi = false
            val sb = StringBuilder()
            while (event != XmlPullParser.END_DOCUMENT) {
                when (event) {
                    XmlPullParser.START_TAG -> {
                        if (parser.name == "si") {
                            inSi = true
                            sb.clear()
                        } else if (inSi && parser.name == "t") {
                            sb.append(parser.nextText())
                        }
                    }
                    XmlPullParser.END_TAG -> {
                        if (parser.name == "si") {
                            inSi = false
                            sharedStrings.add(sb.toString())
                        }
                    }
                }
                event = parser.next()
            }
        }

        val sheetName = entries.keys.firstOrNull {
            it.startsWith("xl/worksheets/sheet") && it.endsWith(".xml")
        } ?: return emptyList()
        val sheetBytes = entries[sheetName] ?: return emptyList()
        val parser = Xml.newPullParser()
        parser.setInput(ByteArrayInputStream(sheetBytes), "UTF-8")
        val rows = mutableListOf<List<String>>()
        var currentRow = mutableListOf<String>()
        var cellType = ""
        var inCell = false
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    when (parser.name) {
                        "row" -> currentRow = mutableListOf()
                        "c" -> {
                            inCell = true
                            cellType = parser.getAttributeValue(null, "t") ?: ""
                        }
                        "v" -> if (inCell) {
                            val raw = parser.nextText()
                            val valStr = if (cellType == "s") {
                                raw.toIntOrNull()?.let { sharedStrings.getOrNull(it) } ?: ""
                            } else raw
                            currentRow.add(valStr)
                        }
                        "t" -> if (inCell && cellType == "inlineStr") {
                            currentRow.add(parser.nextText())
                        }
                    }
                }
                XmlPullParser.END_TAG -> {
                    when (parser.name) {
                        "c" -> inCell = false
                        "row" -> if (currentRow.any { it.isNotBlank() }) rows.add(currentRow)
                    }
                }
            }
            event = parser.next()
        }
        return rows
    }
}
