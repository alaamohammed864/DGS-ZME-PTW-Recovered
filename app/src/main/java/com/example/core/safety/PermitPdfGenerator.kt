package com.example.core.safety

import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import androidx.core.content.FileProvider
import com.example.core.qr.QrEncoder
import com.example.data.EquipmentRecord
import com.example.data.PlantDataset
import com.example.data.ZoneInfo
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Generates printable A4 PDF documents locally via Android PdfDocument:
 * 1. Zone safety & equipment report (with QR & brand emblem)
 * 2. Permit-to-Work report (with SIMOPS conflicts, checklist, gas log & JSA signature)
 * 3. Printable QR signage sheet (grid of zone/equipment labels)
 * 4. Training Quiz completion certificate
 */
object PermitPdfGenerator {

    private const val PAGE_W = 595 // A4 pt @ 72 dpi
    private const val PAGE_H = 842
    private const val MARGIN = 36f

    private fun dateStr(ms: Long): String =
        SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date(ms))

    private fun drawBrandHeader(canvas: Canvas, title: String, subtitle: String) {
        val bg = Paint().apply { color = Color.parseColor("#0C1729") }
        canvas.drawRect(0f, 0f, PAGE_W.toFloat(), 74f, bg)

        // Simple geometric emblem (DGS ZME safety shield)
        val emblemPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#EA580C") }
        canvas.drawRoundRect(RectF(MARGIN, 18f, MARGIN + 38f, 56f), 8f, 8f, emblemPaint)
        val emblemText = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 11f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        canvas.drawText("PTW", MARGIN + 19f, 41f, emblemText)

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 16f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#CBD5E1")
            textSize = 10f
        }
        canvas.drawText(title, MARGIN + 50f, 35f, titlePaint)
        canvas.drawText(subtitle, MARGIN + 50f, 52f, subPaint)

        val accent = Paint().apply { color = Color.parseColor("#EA580C") }
        canvas.drawRect(0f, 74f, PAGE_W.toFloat(), 78f, accent)
    }

    private fun drawQrOnCanvas(canvas: Canvas, payload: String, left: Float, top: Float, size: Float) {
        val mat = runCatching { QrEncoder.encode(payload) }.getOrNull() ?: return
        val n = mat.size
        val quiet = 2
        val cell = size / (n + quiet * 2)
        val white = Paint().apply { color = Color.WHITE }
        canvas.drawRect(left, top, left + size, top + size, white)
        val black = Paint().apply { color = Color.parseColor("#0F172A") }
        for (r in 0 until n) {
            for (c in 0 until n) {
                if (mat[r][c]) {
                    val x = left + (c + quiet) * cell
                    val y = top + (r + quiet) * cell
                    canvas.drawRect(x, y, x + cell + 0.2f, y + cell + 0.2f, black)
                }
            }
        }
    }

    private fun drawSignature(canvas: Canvas, strokeJson: String, box: RectF) {
        val border = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#CBD5E1")
            style = Paint.Style.STROKE
            strokeWidth = 1f
        }
        canvas.drawRect(box, border)
        if (strokeJson.isBlank()) return
        val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#0F172A")
            style = Paint.Style.STROKE
            strokeWidth = 2f
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        // Stored format: "x,y x,y;x,y x,y" in normalized [0..1]
        val path = Path()
        strokeJson.split(";").forEach { stroke ->
            val pts = stroke.trim().split(" ").mapNotNull { tok ->
                val xy = tok.split(",")
                if (xy.size == 2) {
                    val nx = xy[0].toFloatOrNull()
                    val ny = xy[1].toFloatOrNull()
                    if (nx != null && ny != null) nx to ny else null
                } else null
            }
            if (pts.isNotEmpty()) {
                path.moveTo(box.left + pts[0].first * box.width(), box.top + pts[0].second * box.height())
                for (i in 1 until pts.size) {
                    path.lineTo(box.left + pts[i].first * box.width(), box.top + pts[i].second * box.height())
                }
            }
        }
        canvas.drawPath(path, ink)
    }

    private fun savePdf(context: Context, doc: PdfDocument, filename: String): File {
        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        val file = File(dir, filename)
        FileOutputStream(file).use { doc.writeTo(it) }
        doc.close()
        return file
    }

    fun sharePdf(context: Context, file: File, subject: String) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "application/pdf"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, subject)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, subject))
    }

    fun generateZoneReport(
        context: Context,
        dataset: PlantDataset,
        zone: ZoneInfo,
        equipment: List<EquipmentRecord>
    ): File {
        val doc = PdfDocument()
        val page = doc.startPage(PdfDocument.PageInfo.Builder(PAGE_W, PAGE_H, 1).create())
        val c = page.canvas
        drawBrandHeader(c, "DGS ZME PTW — Zone ${zone.id} Safety Report", "Generated: ${dateStr(System.currentTimeMillis())}")

        val hPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#0F172A")
            textSize = 14f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val bPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#334155")
            textSize = 10.5f
        }
        var y = 106f
        c.drawText("Zone ${zone.id}: ${zone.nameAr}", MARGIN, y, hPaint)
        drawQrOnCanvas(c, "dgszme://zone/${zone.id}", PAGE_W - MARGIN - 96f, 92f, 96f)
        y += 18f
        c.drawText("Category: ${zone.type.uppercase()} | ${dataset.types[zone.type]?.labelAr.orEmpty()}", MARGIN, y, bPaint)
        y += 16f
        val hazard = dataset.hazards[zone.id]
        if (!hazard.isNullOrBlank()) {
            val warnPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#B91C1C")
                textSize = 10f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            c.drawText("HAZARD: ${hazard.take(72)}", MARGIN, y, warnPaint)
            y += 18f
        }
        y = maxOf(y + 18f, 206f)

        val line = Paint().apply { color = Color.parseColor("#CBD5E1"); strokeWidth = 1f }
        c.drawLine(MARGIN, y, PAGE_W - MARGIN, y, line)
        y += 18f
        c.drawText("Mandatory Safety Checklist (${zone.type.uppercase()})", MARGIN, y, hPaint)
        y += 16f
        dataset.checklists[zone.type].orEmpty().forEachIndexed { idx, item ->
            c.drawText("[ ] ${idx + 1}. $item", MARGIN, y, bPaint)
            y += 15f
        }
        y += 12f
        c.drawLine(MARGIN, y, PAGE_W - MARGIN, y, line)
        y += 18f
        c.drawText("Equipment Register (${equipment.size} items)", MARGIN, y, hPaint)
        y += 16f
        equipment.take(24).forEach { eq ->
            c.drawText("POS ${eq.pos} · ${eq.tag} — ${eq.desc.take(48)}", MARGIN, y, bPaint)
            y += 14f
        }
        if (equipment.size > 24) {
            c.drawText("... +${equipment.size - 24} more items", MARGIN, y, bPaint)
        }
        doc.finishPage(page)
        return savePdf(context, doc, "zone_${zone.id}_report.pdf")
    }

    fun generatePermitReport(
        context: Context,
        permit: PermitSafetyEngine.PermitRecord,
        gasTests: List<PermitSafetyEngine.GasTestRecord>,
        simops: List<PermitSafetyEngine.SimopsConflict>,
        jsa: PermitSafetyEngine.JsaRecord?
    ): File {
        val doc = PdfDocument()
        val page = doc.startPage(PdfDocument.PageInfo.Builder(PAGE_W, PAGE_H, 1).create())
        val c = page.canvas
        drawBrandHeader(
            c,
            "DGS ZME PTW — Permit ${permit.permitNo}",
            "Status: ${permit.status.labelEn} (${permit.status.labelAr}) · Zone ${permit.areaId}"
        )

        val hPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#0F172A")
            textSize = 13f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val bPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#334155")
            textSize = 10f
        }
        drawQrOnCanvas(c, "dgszme://zone/${permit.areaId}", PAGE_W - MARGIN - 88f, 92f, 88f)
        var y = 106f
        c.drawText("Title: ${permit.title.take(52)}", MARGIN, y, hPaint); y += 17f
        c.drawText("Type: ${permit.type.labelEn} / ${permit.type.labelAr}", MARGIN, y, bPaint); y += 14f
        c.drawText("Contractor: ${permit.contractor.ifBlank { "-" }} | Source: ${permit.source.ifBlank { "-" }}", MARGIN, y, bPaint); y += 14f
        c.drawText("Duration: ${permit.durationHours}h | Signed By: ${permit.signedBy.ifBlank { "-" }}", MARGIN, y, bPaint); y += 14f
        c.drawText("Created: ${dateStr(permit.createdAtMs)}", MARGIN, y, bPaint); y += 22f

        if (simops.isNotEmpty()) {
            val warnPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#DC2626")
                textSize = 10.5f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            c.drawText("SIMOPS Conflicts (${simops.size}):", MARGIN, y, warnPaint); y += 14f
            simops.take(4).forEach { s ->
                c.drawText("• [${s.severity.code}] ${s.permitANo} vs ${s.permitBNo}: ${s.reasonEn}", MARGIN, y, bPaint); y += 13f
            }
            y += 10f
        }

        c.drawText("Dynamic Checklist (${permit.type.labelEn})", MARGIN, y, hPaint); y += 15f
        PermitSafetyEngine.checklistForType(permit.type).forEach { item ->
            val mark = if (item.key in permit.checkedKeys) "[✓]" else "[ ]"
            c.drawText("$mark ${item.textEn}", MARGIN, y, bPaint); y += 14f
        }
        y += 12f

        c.drawText("Gas Test Log (Recent ${minOf(gasTests.size, 6)})", MARGIN, y, hPaint); y += 15f
        if (gasTests.isEmpty()) {
            c.drawText("No gas readings recorded for this zone/permit.", MARGIN, y, bPaint); y += 14f
        } else {
            gasTests.take(6).forEach { g ->
                c.drawText(
                    "${dateStr(g.timestampMs)} | O2:${g.o2Percent}% LEL:${g.lelPercent}% H2S:${g.h2sPpm}ppm CO:${g.coPpm}ppm [${g.level.code}]",
                    MARGIN, y, bPaint
                ); y += 13f
            }
        }
        y += 16f

        c.drawText("Signatures", MARGIN, y, hPaint); y += 10f
        val box1 = RectF(MARGIN, y, MARGIN + 240f, y + 72f)
        val box2 = RectF(MARGIN + 270f, y, MARGIN + 510f, y + 72f)
        drawSignature(c, jsa?.signatureSvgPath.orEmpty(), box1)
        drawSignature(c, jsa?.supervisorSignaturePath.orEmpty(), box2)
        c.drawText("Preparer: ${jsa?.preparerName ?: permit.contractor}", MARGIN, y + 86f, bPaint)
        c.drawText("Supervisor: ${jsa?.supervisorName ?: permit.signedBy}", MARGIN + 270f, y + 86f, bPaint)

        doc.finishPage(page)
        return savePdf(context, doc, "permit_${permit.permitNo.replace(Regex("[^A-Za-z0-9_-]"), "_")}.pdf")
    }

    fun generateQrSignageSheet(context: Context, zones: List<ZoneInfo>): File {
        val doc = PdfDocument()
        val pageChunks = zones.chunked(6)
        pageChunks.forEachIndexed { pageIdx, chunk ->
            val page = doc.startPage(PdfDocument.PageInfo.Builder(PAGE_W, PAGE_H, pageIdx + 1).create())
            val c = page.canvas
            drawBrandHeader(c, "DGS ZME PTW — Printable QR Signage Sheet", "Page ${pageIdx + 1} of ${pageChunks.size} · Scan to open zone details")

            val border = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#CBD5E1")
                style = Paint.Style.STROKE
                strokeWidth = 1.2f
            }
            val titleP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#0F172A")
                textSize = 13f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                textAlign = Paint.Align.CENTER
            }
            val subP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#475569")
                textSize = 9.5f
                textAlign = Paint.Align.CENTER
            }

            val cardW = (PAGE_W - MARGIN * 2 - 20f) / 2f
            val cardH = 225f
            chunk.forEachIndexed { i, z ->
                val col = i % 2
                val row = i / 2
                val left = MARGIN + col * (cardW + 20f)
                val top = 98f + row * (cardH + 16f)
                val rect = RectF(left, top, left + cardW, top + cardH)
                c.drawRoundRect(rect, 10f, 10f, border)
                val qrSize = 130f
                drawQrOnCanvas(c, "dgszme://zone/${z.id}", left + (cardW - qrSize) / 2f, top + 16f, qrSize)
                c.drawText("ZONE ${z.id}", left + cardW / 2f, top + 166f, titleP)
                c.drawText(z.nameAr.take(36), left + cardW / 2f, top + 184f, subP)
                c.drawText("dgszme://zone/${z.id}", left + cardW / 2f, top + 204f, subP)
            }
            doc.finishPage(page)
        }
        return savePdf(context, doc, "dgs_zme_qr_signage.pdf")
    }

    fun generateQuizCertificatePdf(context: Context, attempt: PermitSafetyEngine.QuizAttemptRecord): File {
        val doc = PdfDocument()
        val page = doc.startPage(PdfDocument.PageInfo.Builder(PAGE_H, PAGE_W, 1).create()) // Landscape A4
        val c = page.canvas
        val bg = Paint().apply { color = Color.parseColor("#0C1729") }
        c.drawRect(0f, 0f, PAGE_H.toFloat(), PAGE_W.toFloat(), bg)
        val inner = Paint().apply { color = Color.WHITE }
        c.drawRoundRect(RectF(28f, 28f, PAGE_H - 28f, PAGE_W - 28f), 16f, 16f, inner)
        val gold = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#D97706")
            style = Paint.Style.STROKE
            strokeWidth = 4f
        }
        c.drawRoundRect(RectF(42f, 42f, PAGE_H - 42f, PAGE_W - 42f), 12f, 12f, gold)

        val center = PAGE_H / 2f
        val h1 = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#0C1729")
            textSize = 28f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val h2 = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#EA580C")
            textSize = 18f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val nameP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#0F172A")
            textSize = 24f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val body = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#334155")
            textSize = 13f
            textAlign = Paint.Align.CENTER
        }
        c.drawText("DGS ZME PTW SAFETY TRAINING", center, 130f, h2)
        c.drawText("CERTIFICATE OF COMPLETION", center, 175f, h1)
        c.drawText("شهادة إتمام تدريب السلامة وتصاريح العمل", center, 210f, body)
        c.drawText(attempt.traineeName.ifBlank { "Trainee" }, center, 290f, nameP)
        c.drawText("has successfully passed the ${attempt.level} assessment", center, 336f, body)
        c.drawText("Score: ${attempt.score}/${attempt.total} (${attempt.percent}%)", center, 370f, h2)
        c.drawText("Certificate ID: ${attempt.certificateId}  ·  Date: ${dateStr(attempt.timestampMs)}", center, 445f, body)
        drawQrOnCanvas(c, "PTW-CERT:${attempt.certificateId}", PAGE_H - 155f, PAGE_W - 155f, 84f)
        doc.finishPage(page)
        return savePdf(context, doc, "certificate_${attempt.certificateId}.pdf")
    }
}
