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

import com.example.core.math.PurePlantMath

object PlantMath {
    private val mapPolygonsCache = mutableMapOf<Int, List<Pair<Float, Float>>>()
    private val mapAreaCache = mutableMapOf<Int, Double>()

    fun mapPolygon(poly: ZonePolygonData): List<Pair<Float, Float>> {
        return mapPolygonsCache.getOrPut(poly.id) {
            PurePlantMath.mapPolygonPoints(poly.points)
        }
    }

    fun polygonArea(points: List<Pair<Float, Float>>): Double = PurePlantMath.polygonArea(points)

    fun pointInPolygon(x: Float, y: Float, poly: List<Pair<Float, Float>>): Boolean =
        PurePlantMath.pointInPolygon(x, y, poly)

    fun zoneAt(wx: Float, wy: Float, zonePolygons: Map<Int, ZonePolygonData>): Int {
        var bestId = 0
        var bestArea = Double.MAX_VALUE
        for ((id, zp) in zonePolygons) {
            val mp = mapPolygon(zp)
            val area = mapAreaCache.getOrPut(id) { PurePlantMath.polygonArea(mp) }
            if (area < bestArea && PurePlantMath.pointInPolygon(wx, wy, mp)) {
                bestId = id
                bestArea = area
            }
        }
        return bestId
    }

    fun enu(lat: Double, lon: Double, originLat: Double, originLon: Double): Pair<Double, Double> =
        PurePlantMath.enu(lat, lon, originLat, originLon)

    fun distanceMeters(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double =
        PurePlantMath.distanceMeters(lat1, lon1, lat2, lon2)

    val DEFAULT_REFERENCE_POINT = CalibrationPoint(
        wx = PurePlantMath.DEFAULT_REFERENCE_POINT.wx,
        wy = PurePlantMath.DEFAULT_REFERENCE_POINT.wy,
        lat = PurePlantMath.DEFAULT_REFERENCE_POINT.lat,
        lon = PurePlantMath.DEFAULT_REFERENCE_POINT.lon
    )

    fun isInsidePlantBounds(wx: Double, wy: Double): Boolean = PurePlantMath.isInsidePlantBounds(wx, wy)

    fun solveCalibration(cal: List<CalibrationPoint>): HelmertTransform? {
        val pure = PurePlantMath.solveCalibration(
            cal.map { PurePlantMath.CalPoint(it.wx, it.wy, it.lat, it.lon) }
        ) ?: return null
        return HelmertTransform(pure.p, pure.q, pure.tx, pure.ty, pure.originLat, pure.originLon, pure.errorMeters)
    }

    fun toWorld(lat: Double, lon: Double, tf: HelmertTransform): Pair<Double, Double> =
        PurePlantMath.toWorld(
            lat, lon,
            PurePlantMath.Helmert(tf.p, tf.q, tf.tx, tf.ty, tf.originLat, tf.originLon, tf.errorMeters)
        )

    fun toUtm(lat: Double, lon: Double): Triple<Int, Double, Double> = PurePlantMath.toUtm(lat, lon)

    fun auditEquipmentType(tag: String, desc: String): String =
        PurePlantMath.auditEquipmentType(tag, desc)

    fun computeOverlapCount(models3d: List<Model3DItem>, gap: Float = 0.6f): Int =
        PurePlantMath.computeOverlapCount(
            models3d.map { PurePlantMath.ModelFootprint(it.type, it.x, it.z, it.a, it.b, it.rot, it.eqIndex) },
            gap
        )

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
