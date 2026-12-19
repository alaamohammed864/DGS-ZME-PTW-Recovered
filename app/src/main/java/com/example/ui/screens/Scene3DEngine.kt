package com.example.ui.screens

import android.graphics.Bitmap
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import com.example.data.*
import kotlin.math.*

data class Vec3(val x: Float, val y: Float, val z: Float)

data class FacePrim(
    val pts: Array<Vec3>,
    val colorInt: Int,
    val alpha: Float = 1f,
    val strokeInt: Int? = null,
    val shade: Float = 1f,
    val layer: Int, // 0=zone, 1=eq, 2=photo, 3=pipes, 4=prop
    val zoneId: Int = -1,
    val eqIndex: Int = -1,
    val interZoneKey: String? = null
)

data class LinePrim(
    val a: Vec3,
    val b: Vec3,
    val colorInt: Int,
    val widthPx: Float = 2f,
    val dashed: Boolean = false,
    val layer: Int // 0=zone, 1=eq, 2=photo, 3=pipes, 4=prop, 5=grid, 6=meas
)

data class LabelPrim(
    val pos: Vec3,
    val text: String,
    val kind: Int, // 0=zone circle, 1=POS tag, 2=B1 building, 3=inter-area badge
    val colorInt: Int,
    val zoneId: Int = -1,
    val eqIndex: Int = -1,
    val interZoneKey: String? = null,
    val subNums: List<Int> = emptyList()
)

data class HitTarget2D(
    val cx: Float,
    val cy: Float,
    val radius: Float,
    val depth: Float,
    val zoneId: Int,
    val eqIndex: Int = -1,
    val interZoneKey: String? = null
)

data class SceneCamera(
    val th: Float = 0.6f,
    val ph: Float = 0.95f,
    val ds: Float = 260f,
    val tx: Float = 0f,
    val tz: Float = 0f
)

data class SceneVisibility(
    val zones: Boolean = true,
    val equipment: Boolean = true,
    val labels: Boolean = true,
    val posTags: Boolean = false,
    val interArea: Boolean = true,
    val photoStructs: Boolean = false,
    val baseMap: Boolean = true,
    val grid: Boolean = false,
    val pipes: Boolean = false,
    val proposed: Boolean = false,
    val isolate: Boolean = false,
    val explode: Boolean = false,
    val measureMode: Boolean = false,
    val sectionPlaneEnabled: Boolean = false,
    val sectionPlaneY: Float = 8f,
    val colorMode: String = "CAD",
    val disciplineFilter: String = "ALL"
)

class Scene3DData(
    val faces: List<FacePrim>,
    val lines: List<LinePrim>,
    val labels: List<LabelPrim>
)

object Scene3DBuilder {
    private val AC = intArrayOf(
        0xFF607D8B.toInt(),
        0xFFC0392B.toInt(),
        0xFFE67E22.toInt(),
        0xFF2F80C8.toInt(),
        0xFFE0B400.toInt(),
        0xFF2E9E5B.toInt(),
        0xFF9AA7B0.toInt()
    )

    private val TRC = intArrayOf(
        0xFF2F80C8.toInt(),
        0xFFE67E22.toInt(),
        0xFF2E9E5B.toInt(),
        0xFFC0392B.toInt()
    )

    private val ZOOM3D = mapOf(
        1 to 0.90f, 3 to 0.90f, 4 to 0.90f, 5 to 0.90f, 6 to 0.90f,
        7 to 0.86f, 8 to 0.90f, 9 to 0.86f, 10 to 0.86f, 11 to 0.90f,
        12 to 0.86f, 13 to 0.90f, 14 to 0.90f, 16 to 0.90f, 17 to 0.78f,
        18 to 0.90f, 19 to 0.90f, 20 to 0.80f, 21 to 0.90f, 22 to 0.90f,
        23 to 0.82f, 24 to 0.90f, 26 to 0.90f, 27 to 0.90f
    )

    private val HT = mapOf(
        0 to 1.4f, 1 to 3.4f, 2 to 3f, 3 to 3f, 4 to 4.5f, 5 to 2f,
        6 to 2.6f, 7 to 4.5f, 8 to 0.6f, 9 to 0.6f, 10 to 13f, 11 to 7f
    )

    private val lightDir = normalize(Vec3(-90f, 160f, 70f))

    private fun normalize(v: Vec3): Vec3 {
        val l = sqrt(v.x * v.x + v.y * v.y + v.z * v.z).coerceAtLeast(1e-5f)
        return Vec3(v.x / l, v.y / l, v.z / l)
    }

    private fun computeShade(p0: Vec3, p1: Vec3, p2: Vec3): Float {
        val ax = p1.x - p0.x
        val ay = p1.y - p0.y
        val az = p1.z - p0.z
        val bx = p2.x - p0.x
        val by = p2.y - p0.y
        val bz = p2.z - p0.z
        val nx = ay * bz - az * by
        val ny = az * bx - ax * bz
        val nz = ax * by - ay * bx
        val len = sqrt(nx * nx + ny * ny + nz * nz).coerceAtLeast(1e-5f)
        val dot = abs((nx / len) * lightDir.x + (ny / len) * lightDir.y + (nz / len) * lightDir.z)
        return (0.52f + 0.48f * dot).coerceIn(0.45f, 1.0f)
    }

    private fun rotY(p: Vec3, cosA: Float, sinA: Float): Vec3 {
        return Vec3(p.x * cosA + p.z * sinA, p.y, -p.x * sinA + p.z * cosA)
    }

    private class LocalGroup(
        val zoneId: Int,
        val eqIndex: Int,
        val layer: Int,
        val scale: Float = 1f,
        val posX: Float = 0f,
        val posY: Float = 0f,
        val posZ: Float = 0f,
        val rotRad: Float = 0f,
        val explodeOffset: Boolean = false
    ) {
        data class Part(val center: Vec3, val faces: MutableList<FacePrim> = mutableListOf(), val lines: MutableList<LinePrim> = mutableListOf())
        val parts = mutableListOf<Part>()

        fun addBox(w: Float, h: Float, d: Float, colorInt: Int, cx: Float, cy: Float, cz: Float, rz: Float = 0f, ry: Float = 0f, alpha: Float = 1f) {
            val hw = w / 2f; val hh = h / 2f; val hd = d / 2f
            val verts = arrayOf(
                Vec3(-hw, -hh, -hd), Vec3(hw, -hh, -hd), Vec3(hw, hh, -hd), Vec3(-hw, hh, -hd),
                Vec3(-hw, -hh, hd), Vec3(hw, -hh, hd), Vec3(hw, hh, hd), Vec3(-hw, hh, hd)
            ).map { v ->
                var p = v
                if (rz != 0f) {
                    val c = cos(rz); val s = sin(rz)
                    p = Vec3(p.x * c - p.y * s, p.x * s + p.y * c, p.z)
                }
                if (ry != 0f) {
                    val c = cos(ry); val s = sin(ry)
                    p = rotY(p, c, s)
                }
                Vec3(p.x + cx, p.y + cy, p.z + cz)
            }
            val indices = arrayOf(
                intArrayOf(3, 2, 6, 7), // top
                intArrayOf(4, 5, 6, 7), // front
                intArrayOf(1, 0, 3, 2), // back
                intArrayOf(5, 1, 2, 6), // right
                intArrayOf(0, 4, 7, 3)  // left
            )
            val part = Part(Vec3(cx, cy, cz))
            for (idx in indices) {
                val quad = Array(4) { i -> verts[idx[i]] }
                val shade = computeShade(quad[0], quad[1], quad[2])
                part.faces.add(
                    FacePrim(
                        pts = quad,
                        colorInt = colorInt,
                        alpha = alpha,
                        shade = shade,
                        layer = layer,
                        zoneId = zoneId,
                        eqIndex = eqIndex
                    )
                )
            }
            parts.add(part)
        }

        fun addCyl(r: Float, h: Float, colorInt: Int, cx: Float, cy: Float, cz: Float, horizontalX: Boolean = false, segs: Int = 8, alpha: Float = 1f) {
            val part = Part(Vec3(cx, cy, cz))
            val hh = h / 2f
            val topPts = Array(segs) { i ->
                val a = (2.0 * PI * i / segs).toFloat()
                val u = r * cos(a)
                val v = r * sin(a)
                if (horizontalX) Vec3(cx + hh, cy + u, cz + v) else Vec3(cx + u, cy + hh, cz + v)
            }
            val botPts = Array(segs) { i ->
                val a = (2.0 * PI * i / segs).toFloat()
                val u = r * cos(a)
                val v = r * sin(a)
                if (horizontalX) Vec3(cx - hh, cy + u, cz + v) else Vec3(cx + u, cy - hh, cz + v)
            }
            for (i in 0 until segs) {
                val ni = (i + 1) % segs
                val q = arrayOf(botPts[i], botPts[ni], topPts[ni], topPts[i])
                part.faces.add(
                    FacePrim(
                        pts = q,
                        colorInt = colorInt,
                        alpha = alpha,
                        shade = computeShade(q[0], q[1], q[2]),
                        layer = layer,
                        zoneId = zoneId,
                        eqIndex = eqIndex
                    )
                )
            }
            part.faces.add(
                FacePrim(
                    pts = topPts,
                    colorInt = colorInt,
                    alpha = alpha,
                    shade = if (horizontalX) 0.85f else 1.0f,
                    layer = layer,
                    zoneId = zoneId,
                    eqIndex = eqIndex
                )
            )
            if (horizontalX) {
                part.faces.add(
                    FacePrim(
                        pts = botPts,
                        colorInt = colorInt,
                        alpha = alpha,
                        shade = 0.72f,
                        layer = layer,
                        zoneId = zoneId,
                        eqIndex = eqIndex
                    )
                )
            }
            parts.add(part)
        }

        fun addCone(r: Float, h: Float, colorInt: Int, cx: Float, cy: Float, cz: Float, segs: Int = 8) {
            val part = Part(Vec3(cx, cy, cz))
            val apex = Vec3(cx, cy + h / 2f, cz)
            val base = Array(segs) { i ->
                val a = (2.0 * PI * i / segs).toFloat()
                Vec3(cx + r * cos(a), cy - h / 2f, cz + r * sin(a))
            }
            for (i in 0 until segs) {
                val ni = (i + 1) % segs
                val tri = arrayOf(base[i], base[ni], apex)
                part.faces.add(
                    FacePrim(
                        pts = tri,
                        colorInt = colorInt,
                        shade = computeShade(tri[0], tri[1], tri[2]),
                        layer = layer,
                        zoneId = zoneId,
                        eqIndex = eqIndex
                    )
                )
            }
            parts.add(part)
        }

        fun addLine(a: Vec3, b: Vec3, colorInt: Int, widthPx: Float = 2f) {
            val part = Part(Vec3((a.x + b.x) / 2f, (a.y + b.y) / 2f, (a.z + b.z) / 2f))
            part.lines.add(LinePrim(a, b, colorInt, widthPx, false, layer))
            parts.add(part)
        }

        fun emitInto(outFaces: MutableList<FacePrim>, outLines: MutableList<LinePrim>) {
            val expCenter = if (explodeOffset && parts.isNotEmpty()) {
                var sx = 0f; var sy = 0f; var sz = 0f
                for (p in parts) {
                    sx += p.center.x; sy += p.center.y; sz += p.center.z
                }
                Vec3(sx / parts.size, sy / parts.size, sz / parts.size)
            } else null

            val c = cos(-rotRad)
            val s = sin(-rotRad)

            fun xform(pt: Vec3, expVec: Vec3): Vec3 {
                val px = (pt.x + expVec.x) * scale
                val py = (pt.y + expVec.y) * scale
                val pz = (pt.z + expVec.z) * scale
                val r = rotY(Vec3(px, py, pz), c, s)
                return Vec3(r.x + posX, r.y + posY, r.z + posZ)
            }

            for (part in parts) {
                val expVec = if (expCenter != null) {
                    var dx = part.center.x - expCenter.x
                    var dy = (part.center.y - expCenter.y) * 1.5f
                    var dz = part.center.z - expCenter.z
                    var len = sqrt(dx * dx + dy * dy + dz * dz)
                    if (len < 0.01f) {
                        dx = 0f; dy = 1f; dz = 0f; len = 1f
                    }
                    Vec3(dx / len * 1.2f, dy / len * 1.2f, dz / len * 1.2f)
                } else Vec3(0f, 0f, 0f)

                for (f in part.faces) {
                    outFaces.add(f.copy(pts = Array(f.pts.size) { i -> xform(f.pts[i], expVec) }))
                }
                for (l in part.lines) {
                    outLines.add(l.copy(a = xform(l.a, expVec), b = xform(l.b, expVec)))
                }
            }
        }
    }

    fun buildScene(
        dataset: PlantDataset,
        models3d: List<Model3DItem>,
        equipmentRows: List<EquipmentRecord>,
        selectedZoneId: Int?,
        selectedEqIndex: Int?,
        isolate: Boolean,
        explode: Boolean
    ): Scene3DData {
        val faces = mutableListOf<FacePrim>()
        val lines = mutableListOf<LinePrim>()
        val labels = mutableListOf<LabelPrim>()

        // 0. Grid (240x240, 24 divisions centered at 16, 0.12, 0)
        for (i in 0..24) {
            val t = -120f + i * 10f
            val col = if (i == 12) 0xFF444444.toInt() else 0xFF888888.toInt()
            lines.add(LinePrim(Vec3(16f + t, 0.12f, -120f), Vec3(16f + t, 0.12f, 120f), col, 1.2f, false, 5))
            lines.add(LinePrim(Vec3(16f - 120f, 0.12f, t), Vec3(16f + 120f, 0.12f, t), col, 1.2f, false, 5))
        }

        // 1. Zone plates sorted largest-first
        val sortedZones = dataset.zonePolygons.values.sortedByDescending { PlantMath.polygonArea(it.points) }
        sortedZones.forEachIndexed { idx, zp ->
            val y = 0.08f + idx * 0.004f
            val colInt = parseColorInt(zp.colorHex)
            val isSel = selectedZoneId == zp.id && selectedEqIndex == null
            faces.add(
                FacePrim(
                    pts = Array(zp.points.size) { i -> Vec3(zp.points[i].first, y, zp.points[i].second) },
                    colorInt = colInt,
                    alpha = if (isSel) 0.58f else if (zp.id == 25) 0.16f else 0.35f,
                    strokeInt = if (isSel) 0xFFC2410C.toInt() else if (zp.id == 25) 0xFF666666.toInt() else 0xFF222222.toInt(),
                    shade = 1f,
                    layer = 0,
                    zoneId = zp.id
                )
            )
            labels.add(
                LabelPrim(
                    pos = Vec3(zp.labelPos.first, 7f, zp.labelPos.second),
                    text = zp.id.toString(),
                    kind = 0,
                    colorInt = colInt,
                    zoneId = zp.id
                )
            )
        }

        // 2. U3 3D Equipment models
        val seenEqPos = mutableSetOf<Int>()
        val eqByIdx = equipmentRows.associateBy { it.index }
        for (q in models3d) {
            val eqRec = if (q.eqIndex >= 0) eqByIdx[q.eqIndex] else null
            val isTarget = when {
                selectedEqIndex != null -> q.eqIndex == selectedEqIndex
                selectedZoneId != null -> q.areaId == selectedZoneId
                else -> false
            }
            val visibleInIso = !isolate || (selectedZoneId == null && selectedEqIndex == null) || isTarget
            if (visibleInIso) {
                val baseScale = ZOOM3D[q.areaId] ?: 1f
                val tScale = if (q.type == 0 && q.a > 0f) baseScale * q.a else baseScale
                val lg = LocalGroup(
                    zoneId = q.areaId,
                    eqIndex = q.eqIndex,
                    layer = 1,
                    scale = tScale,
                    posX = q.x,
                    posZ = q.z,
                    rotRad = q.rot,
                    explodeOffset = explode && isTarget
                )
                buildEquipmentGeometry(lg, q, eqRec)
                lg.emitInto(faces, lines)
            }
            if (q.eqIndex >= 0 && seenEqPos.add(q.eqIndex)) {
                val posLabel = eqRec?.pos ?: ""
                if (posLabel.isNotEmpty()) {
                    labels.add(
                        LabelPrim(
                            pos = Vec3(q.x, (HT[q.type] ?: 2f) + 1.2f, q.z),
                            text = posLabel,
                            kind = 1,
                            colorInt = 0xFFFFFFFF.toInt(),
                            zoneId = q.areaId,
                            eqIndex = q.eqIndex
                        )
                    )
                }
            }
        }

        // Area 1 Buildings (BLD1)
        for (b in dataset.buildings1) {
            val isTarget = selectedZoneId == 1 && selectedEqIndex == null
            if (!isolate || selectedZoneId == null || isTarget) {
                val lg = LocalGroup(
                    zoneId = 1,
                    eqIndex = -1,
                    layer = 1,
                    scale = 0.90f,
                    posX = b.x,
                    posZ = b.z,
                    explodeOffset = explode && isTarget
                )
                val wh = if (b.kind == "c") 3.4f else 2.8f
                val rh = wh + 1f
                val o = 0.3f
                val gr = 0xFF1F7A4A.toInt()
                if (b.kind == "f") {
                    lg.addBox(b.w, wh * 0.72f, b.d * 0.35f, 0xFFF2F2EE.toInt(), 0f, wh * 0.36f, -b.d * 0.325f)
                    lg.addBox(b.w + 0.02f, wh * 0.28f, b.d * 0.35f + 0.02f, 0xFFE5DCC2.toInt(), 0f, wh * 0.86f, -b.d * 0.325f)
                    for (sx in listOf(-1f, 1f)) for (sz in listOf(-1f, 1f)) {
                        lg.addBox(0.18f, rh, 0.18f, gr, sx * (b.w / 2f - 0.1f), rh / 2f, sz * (b.d / 2f - 0.1f))
                    }
                    lg.addBox(b.w + 2 * o, 0.18f, b.d + 2 * o, 0xFFD8D8D0.toInt(), 0f, rh + 0.08f, 0f)
                    lg.addBox(1.1f, 1f, 2f, 0xFFC0392B.toInt(), -b.w * 0.22f, 0.55f, b.d * 0.14f)
                    lg.addBox(1.1f, 0.95f, 1.7f, 0xFFA93226.toInt(), b.w * 0.22f, 0.5f, b.d * 0.14f)
                } else {
                    lg.addBox(b.w, wh * 0.72f, b.d, 0xFFF2F2EE.toInt(), 0f, wh * 0.36f, 0f)
                    lg.addBox(b.w + 0.02f, wh * 0.28f, b.d + 0.02f, 0xFFE5DCC2.toInt(), 0f, wh * 0.86f, 0f)
                    lg.addBox(0.8f, 1.8f, 0.08f, 0xFF9AA4AD.toInt(), -b.w * 0.3f, 0.9f, b.d / 2f + 0.03f)
                    lg.addBox(b.w + 2 * o, 0.18f, b.d + 2 * o, 0xFFD8D8D0.toInt(), 0f, rh + 0.08f, 0f)
                    lg.addBox(b.w + 2 * o, 0.1f, 0.14f, gr, 0f, wh + 0.9f, b.d / 2f + o)
                }
                lg.emitInto(faces, lines)
            }
            labels.add(
                LabelPrim(
                    pos = Vec3(b.x, (if (b.kind == "c") 3.4f else 2.8f) + 2.6f, b.z),
                    text = b.label,
                    kind = 2,
                    colorInt = 0xFF1F7A4A.toInt(),
                    zoneId = 1
                )
            )
        }

        // Fire cabinet in Zone 26
        if (!isolate || selectedZoneId == null || (selectedZoneId == 26 && selectedEqIndex == null)) {
            val lg = LocalGroup(zoneId = 26, eqIndex = -1, layer = 1, posX = -6f, posZ = -47.5f)
            lg.addBox(1.8f, 2.2f, 0.65f, 0xFFB3261E.toInt(), 0f, 1.1f, 0f)
            lg.addBox(0.5f, 0.8f, 0.12f, 0xFF8B1714.toInt(), 0f, 1.2f, 0.39f)
            lg.addCyl(0.2f, 1.4f, 0xFFC0392B.toInt(), 2f, 0.7f, 0.4f)
            lg.emitInto(faces, lines)
        }

        // 3. Photo-derived Structures (PHG)
        buildPhotoStructures(dataset, selectedZoneId, isolate, faces, lines)

        // 4. Pipes (PP)
        dataset.pipes.forEachIndexed { si, net ->
            val col = (0xFF000000 or net.colorInt.toLong()).toInt()
            for (pl in net.paths) {
                for (i in 1 until pl.size) {
                    val a = pl[i - 1]
                    val b = pl[i]
                    val dx = b.first - a.first
                    val dz = b.second - a.second
                    val len = hypot(dx, dz)
                    if (len < 0.01f) continue
                    val lg = LocalGroup(
                        zoneId = -1,
                        eqIndex = -1,
                        layer = 3,
                        posX = (a.first + b.first) / 2f,
                        posY = 0.35f + si * 0.12f,
                        posZ = (a.second + b.second) / 2f,
                        rotRad = atan2(dz, dx)
                    )
                    lg.addBox(len, 0.35f, 0.35f, col, 0f, 0f, 0f)
                    lg.emitInto(faces, lines)
                }
            }
        }

        // 5. Proposed / Illustrative props (PR)
        buildProposedProps(dataset, faces, lines)

        // 6. Inter-area badges (IZ3D)
        labels.add(
            LabelPrim(
                pos = Vec3(11.5f, 7.3f, 2.5f),
                text = "أنابيب ربط حقن المياه والنفط",
                kind = 3,
                colorInt = 0xFFC76522.toInt(),
                interZoneKey = "inter_pipes",
                subNums = listOf(10, 18, 21, 25, 20, 17)
            )
        )
        labels.add(
            LabelPrim(
                pos = Vec3(50f, 7.3f, 25f),
                text = "المولدات والمحولات الكهربائية",
                kind = 3,
                colorInt = 0xFF315B80.toInt(),
                interZoneKey = "inter_generators",
                subNums = listOf(11, 12, 14, 19)
            )
        )

        return Scene3DData(faces, lines, labels)
    }

    private fun buildEquipmentGeometry(lg: LocalGroup, q: Model3DItem, eq: EquipmentRecord?) {
        val ac = AC[q.colorIdx.coerceIn(0, AC.lastIndex)]
        val t = q.type
        val a = q.a
        val b = q.b
        when (t) {
            0 -> {
                lg.addBox(1.8f, 0.12f, 0.9f, 0xFF4A535A.toInt(), 0f, 0.06f, 0f)
                lg.addCyl(0.32f, 0.9f, 0xFF37474F.toInt(), -0.4f, 0.5f, 0f, horizontalX = true)
                lg.addCyl(0.34f, 0.12f, ac, -0.85f, 0.5f, 0f, horizontalX = true)
                lg.addCyl(0.30f, 0.45f, ac, 0.5f, 0.5f, 0f, horizontalX = true)
                lg.addCyl(0.07f, 0.6f, 0xFF9AA5AD.toInt(), 0.55f, 0.9f, 0f)
                lg.addBox(0.3f, 0.3f, 0.3f, 0xFF2B343A.toInt(), 0.1f, 0.95f, 0f)
                lg.addBox(0.3f, 0.35f, 0.5f, 0xFFE0B400.toInt(), -0.05f, 0.55f, 0f)
            }
            1 -> {
                val r = a; val h = b
                lg.addCyl(r * 1.03f, 0.15f, 0xFF888F94.toInt(), 0f, 0.07f, 0f, segs = 12)
                lg.addCyl(r, h, 0xFFE9EEF1.toInt(), 0f, h / 2f, 0f, segs = 12)
                if (q.colorIdx == 1 || q.colorIdx == 2 || q.colorIdx == 3) {
                    lg.addCyl(r * 1.005f, 0.35f, ac, 0f, h * 0.72f, 0f, segs = 12)
                }
                lg.addCone(r, h * 0.07f + 0.15f, 0xFF9AA5AD.toInt(), 0f, h + h * 0.035f, 0f, segs = 12)
                lg.addBox(0.14f, h, 0.5f, 0xFF6B747B.toInt(), r + 0.1f, h / 2f, 0f)
                lg.addCyl(0.12f, 0.8f, 0xFF6B747B.toInt(), -r * 0.6f, h + 0.4f, 0f)
            }
            2, 3 -> {
                val l = a; val r = b
                val bodyCol = if (t == 3) 0xFFA9B4BD.toInt() else 0xFFB9C3CB.toInt()
                lg.addCyl(r, l, bodyCol, 0f, r + 0.45f, 0f, horizontalX = true, segs = 10)
                if (t == 2) {
                    lg.addCyl(r * 0.85f, r * 0.6f, bodyCol, -l / 2f - r * 0.25f, r + 0.45f, 0f, horizontalX = true, segs = 8)
                    lg.addCyl(r * 0.85f, r * 0.6f, bodyCol, l / 2f + r * 0.25f, r + 0.45f, 0f, horizontalX = true, segs = 8)
                    if (q.colorIdx > 0) {
                        lg.addCyl(r * 1.02f, 0.18f, ac, l * 0.3f, r + 0.45f, 0f, horizontalX = true, segs = 10)
                    }
                } else {
                    lg.addCyl(r * 1.18f, l * 0.14f, ac, -l / 2f + l * 0.07f, r + 0.45f, 0f, horizontalX = true, segs = 10)
                    lg.addCyl(r * 1.05f, 0.12f, 0xFF777F86.toInt(), l / 2f, r + 0.45f, 0f, horizontalX = true, segs = 10)
                }
                val sr = r + 0.45f
                lg.addBox(0.35f, sr * 0.9f, sr * 1.6f, 0xFF555E66.toInt(), -0.32f * l, sr * 0.45f, 0f)
                lg.addBox(0.35f, sr * 0.9f, sr * 1.6f, 0xFF555E66.toInt(), 0.32f * l, sr * 0.45f, 0f)
                lg.addCyl(0.12f, 0.7f, 0xFF6B747B.toInt(), -l * 0.2f, 2 * r + 0.85f, 0f)
                lg.addCyl(0.12f, 0.7f, 0xFF6B747B.toInt(), l * 0.22f, 2 * r + 0.85f, 0f)
            }
            4 -> {
                val r = a; val h = b
                for (i in 0..2) {
                    val an = i * 2.094f
                    lg.addBox(0.12f, 0.7f, 0.12f, 0xFF555E66.toInt(), cos(an) * r * 0.8f, 0.35f, sin(an) * r * 0.8f)
                }
                lg.addCyl(r, h, 0xFFB9C3CB.toInt(), 0f, h / 2f + 0.7f, 0f, segs = 10)
                if (q.colorIdx > 0) lg.addCyl(r * 1.02f, 0.2f, ac, 0f, h * 0.6f + 0.7f, 0f, segs = 10)
                lg.addBox(0.1f, h * 0.8f, 0.35f, 0xFF6B747B.toInt(), r + 0.05f, h * 0.45f + 0.7f, 0f)
                lg.addCyl(0.1f, 0.6f, 0xFF6B747B.toInt(), 0f, h + 1.3f, 0f)
            }
            5 -> {
                val w = a; val d = b
                lg.addBox(w, 0.2f, d, ac, 0f, 0.1f, 0f)
                for (sx in listOf(-1f, 1f)) for (sz in listOf(-1f, 1f)) {
                    lg.addBox(0.1f, 1.5f, 0.1f, ac, sx * (w / 2f - 0.1f), 0.95f, sz * (d / 2f - 0.1f))
                }
                lg.addBox(w, 0.1f, d, ac, 0f, 1.7f, 0f)
                lg.addCyl(min(d, w) * 0.22f, 1.2f, 0xFFEEF1F3.toInt(), -w * 0.22f, 0.8f, 0f)
                lg.addCyl(min(d, w) * 0.16f, 1.0f, 0xFFDFE5E8.toInt(), w * 0.12f, 0.7f, -d * 0.15f)
                lg.addBox(w * 0.18f, 1.0f, d * 0.25f, 0xFF37474F.toInt(), w * 0.32f, 0.7f, d * 0.2f)
            }
            6 -> {
                val w = a; val d = b
                lg.addBox(w, 1.9f, d, 0xFFE6DFD0.toInt(), 0f, 0.95f, 0f)
                lg.addBox(w + 0.3f, 0.2f, d + 0.3f, 0xFF8C8F91.toInt(), 0f, 2.0f, 0f)
                lg.addBox(0.9f, 1.3f, 0.1f, 0xFF4A535A.toInt(), -w / 4f, 0.65f, d / 2f + 0.02f)
                lg.addBox(1.1f, 0.5f, 1.1f, 0xFFAAB3BA.toInt(), w / 4f, 2.35f, 0f)
            }
            7 -> {
                val w = a; val d = b
                lg.addBox(w, 2.3f, d, 0xFF3F6F5F.toInt(), 0f, 1.35f, 0f)
                lg.addBox(w, 0.15f, d, 0xFF2F4F45.toInt(), 0f, 0.1f, 0f)
                lg.addCyl(0.18f, 1.8f, 0xFF333B40.toInt(), w / 3f, 3.2f, 0f)
                lg.addCyl(0.26f, 0.12f, 0xFF333B40.toInt(), w / 3f, 4.15f, 0f)
            }
            8 -> {
                val w = a; val d = b
                lg.addBox(w, 0.12f, d, 0xFF37474F.toInt(), 0f, 0.06f, 0f)
                lg.addBox(w + 0.2f, 0.3f, 0.2f, 0xFF8C8F91.toInt(), 0f, 0.15f, d / 2f)
                lg.addBox(w + 0.2f, 0.3f, 0.2f, 0xFF8C8F91.toInt(), 0f, 0.15f, -d / 2f)
                lg.addCyl(0.45f, 0.15f, 0xFF555E66.toInt(), 0f, 0.28f, 0f)
            }
            9 -> {
                val w = a; val d = b
                lg.addBox(w, 0.12f, d, 0xFF2F80C8.toInt(), 0f, 0.06f, 0f)
                lg.addBox(w + 0.5f, 0.5f, 0.4f, 0xFF7A6F5C.toInt(), 0f, 0.25f, d / 2f)
                lg.addBox(w + 0.5f, 0.5f, 0.4f, 0xFF7A6F5C.toInt(), 0f, 0.25f, -d / 2f)
                lg.addBox(0.4f, 0.5f, d, 0xFF7A6F5C.toInt(), w / 2f, 0.25f, 0f)
                lg.addBox(0.4f, 0.5f, d, 0xFF7A6F5C.toInt(), -w / 2f, 0.25f, 0f)
            }
            10 -> {
                val h = a
                lg.addBox(2.2f, 0.4f, 2.2f, 0xFF555E66.toInt(), 0f, 0.2f, 0f)
                lg.addCyl(0.28f, h, 0xFFC8C8C8.toInt(), 0f, h / 2f, 0f)
                for (i in 0..2) {
                    val an = i * 2.094f
                    lg.addLine(Vec3(0f, h * 0.8f, 0f), Vec3(cos(an) * 5f, 0f, sin(an) * 5f), 0xFF666666.toInt(), 1.5f)
                }
                lg.addCone(0.55f, 1.9f, 0xFFFF7A1A.toInt(), 0f, h + 0.9f, 0f)
                lg.addCone(0.30f, 1.2f, 0xFFFFE066.toInt(), 0f, h + 0.65f, 0f)
            }
            11 -> {
                val r = a; val h = b
                lg.addCyl(r, h, 0xFFB5651D.toInt(), 0f, h / 2f, 0f, segs = 10)
                lg.addCyl(0.38f, 3f, 0xFF555E66.toInt(), 0f, h + 1.5f, 0f)
                lg.addBox(1.2f, 0.8f, 1.2f, 0xFF37474F.toInt(), r + 0.3f, 0.6f, 0f)
                lg.addBox(0.12f, h * 0.7f, 0.4f, 0xFF6B747B.toInt(), -r - 0.1f, h * 0.4f, 0f)
            }
        }
        // Train color band (d17)
        if (eq != null) {
            val s = "${eq.tag} ${eq.desc}".uppercase()
            val match = Regex("TRAIN\\s+(\\d)").find(s)
            val trainNum = match?.groupValues?.getOrNull(1)?.toIntOrNull()
            if (trainNum != null) {
                val tc = TRC[(trainNum - 1) % 4]
                if (t == 2 || t == 3) {
                    lg.addCyl(b * 1.1f, 0.25f, tc, -a * 0.3f, b + 0.45f, 0f, horizontalX = true, segs = 10)
                } else if (t == 5) {
                    lg.addBox(a, 0.1f, 0.14f, tc, 0f, 1.78f, b / 2f)
                }
            }
        }
    }

    private fun buildPhotoStructures(
        dataset: PlantDataset,
        selectedZoneId: Int?,
        isolate: Boolean,
        faces: MutableList<FacePrim>,
        lines: MutableList<LinePrim>
    ) {
        val green = 0xFF286B4D.toInt()
        val steel = 0xFF9BA8AD.toInt()
        for (rk in dataset.photoRacks) {
            if (isolate && selectedZoneId != null && rk.areaId != selectedZoneId) continue
            val lg = LocalGroup(rk.areaId, -1, 2, posX = rk.cx, posZ = rk.cz, rotRad = rk.turn)
            val n = rk.len.div(6f).roundToInt().coerceIn(2, 6)
            val step = rk.len / n
            for (i in 0..n) {
                val x = -rk.len / 2f + i * step
                for (z in listOf(-rk.depth / 2f, rk.depth / 2f)) {
                    lg.addBox(0.24f, rk.h, 0.24f, green, x, rk.h / 2f, z)
                }
                lg.addBox(0.24f, 0.26f, rk.depth, green, x, rk.h, 0f)
            }
            for (z in listOf(-rk.depth / 2f, rk.depth / 2f)) {
                lg.addBox(rk.len, 0.22f, 0.22f, green, 0f, rk.h, z)
            }
            for (j in 0 until rk.levels) {
                val y = rk.h + 0.45f + j * 0.7f
                val off = (j - (rk.levels - 1) / 2f) * min(1.25f, rk.depth / (rk.levels + 1f))
                lg.addCyl(0.18f + j * 0.03f, rk.len - 0.4f, steel, 0f, y, off, horizontalX = true)
            }
            lg.emitInto(faces, lines)
        }

        // Photo sheds (8, 11, 12) + g23
        data class ShedSpec(val id: Int, val cx: Float, val cz: Float, val w: Float, val d: Float, val h: Float, val cabs: Int, val raised: Boolean)
        val sheds = listOf(
            ShedSpec(8, 0.3f, 37.5f, 8.4f, 8.5f, 4.3f, 5, false),
            ShedSpec(11, 37.3f, 28f, 7.6f, 21f, 5f, 8, true),
            ShedSpec(12, 48f, 44.8f, 10.2f, 14.5f, 5.1f, 6, true)
        )
        for (sh in sheds) {
            if (!isolate || selectedZoneId == null || sh.id == selectedZoneId) {
                val lg = LocalGroup(sh.id, -1, 2, posX = sh.cx, posZ = sh.cz)
                for (x in listOf(-sh.w / 2f, sh.w / 2f)) for (z in listOf(-sh.d / 2f, sh.d / 2f)) {
                    lg.addBox(0.22f, sh.h, 0.22f, green, x, sh.h / 2f, z)
                }
                lg.addBox(sh.w, 0.18f, sh.d, 0xFF61766B.toInt(), 0f, sh.h, 0f)
                lg.addBox(sh.w, 0.12f, sh.d, 0xFFE4E6E5.toInt(), 0f, sh.h + 0.18f, 0f)
                if (sh.raised) {
                    lg.addBox(sh.w, 2.1f, sh.d * 0.42f, 0xFFE4E6E5.toInt(), 0f, sh.h + 1.28f, -sh.d * 0.28f)
                }
                lg.emitInto(faces, lines)

                if (sh.cabs > 0) {
                    val eqG = LocalGroup(sh.id, -1, 1, posX = sh.cx, posZ = sh.cz)
                    for (i in 0 until sh.cabs) {
                        val x0 = -sh.w * 0.38f + i * (sh.w * 0.76f / max(1, sh.cabs - 1))
                        eqG.addBox(min(1.25f, sh.w / (sh.cabs + 1)), 2.1f, 0.75f, 0xFF1976B9.toInt(), x0, 1.15f, sh.d * 0.12f)
                    }
                    eqG.emitInto(faces, lines)
                }
            }
        }

        // Wall in Zone 13
        if (!isolate || selectedZoneId == null || selectedZoneId == 13) {
            val wallSegs = listOf(listOf(58f, 34f, 76f, 34f), listOf(58f, 34f, 58f, 48f), listOf(76f, 34f, 76f, 48f))
            val lg = LocalGroup(13, -1, 2)
            for (q in wallSegs) {
                val dx = q[2] - q[0]; val dz = q[3] - q[1]
                lg.addBox(hypot(dx, dz), 1.1f, 0.45f, 0xFFAAA9A2.toInt(), (q[0] + q[2]) / 2f, 0.55f, (q[1] + q[3]) / 2f, ry = -atan2(dz, dx))
            }
            lg.emitInto(faces, lines)
        }

        // Fence in Zone 19
        if (!isolate || selectedZoneId == null || selectedZoneId == 19) {
            val lg = LocalGroup(19, -1, 2, posX = 53.2f, posZ = 1.2f)
            val w = 34f; val d = 22f
            lg.addBox(w, 0.08f, 0.08f, 0xFF68736E.toInt(), 0f, 1.8f, -d / 2f)
            lg.addBox(w, 0.08f, 0.08f, 0xFF68736E.toInt(), 0f, 1.8f, d / 2f)
            lg.addBox(0.08f, 0.08f, d, 0xFF68736E.toInt(), -w / 2f, 1.8f, 0f)
            lg.addBox(0.08f, 0.08f, d, 0xFF68736E.toInt(), w / 2f, 1.8f, 0f)
            lg.emitInto(faces, lines)
        }

        // Zone 23 Open Gable
        if (!isolate || selectedZoneId == null || selectedZoneId == 23) {
            val lg = LocalGroup(23, -1, 2, posX = 8.7f, posZ = -23f)
            lg.addBox(13.6f, 0.14f, 8f, 0xFF7B8589.toInt(), 0f, 0.07f, 0f)
            for (x in listOf(-6.6f, 6.6f)) for (z in listOf(-3.7f, 3.7f)) {
                lg.addBox(0.18f, 4.2f, 0.18f, green, x, 2.1f, z)
            }
            lg.addBox(7f, 0.22f, 8f, 0xFF3D765D.toInt(), -3.4f, 4.65f, 0f, rz = 0.13f)
            lg.addBox(7f, 0.22f, 8f, 0xFF3D765D.toInt(), 3.4f, 4.65f, 0f, rz = -0.13f)
            lg.emitInto(faces, lines)
        }
    }

    private fun buildProposedProps(
        dataset: PlantDataset,
        faces: MutableList<FacePrim>,
        lines: MutableList<LinePrim>
    ) {
        val lg = LocalGroup(-1, -1, 4)
        // Area 4 pig traps + manifolds
        for (z in listOf(55.5f, 68f)) {
            lg.addCyl(0.5f, 8f, 0xFF8D99A3.toInt(), 60f, 0.9f, z, horizontalX = true, alpha = 0.7f)
            lg.addBox(0.4f, 0.7f, 0.9f, 0xFF555E66.toInt(), 57f, 0.35f, z, alpha = 0.7f)
            lg.addBox(0.4f, 0.7f, 0.9f, 0xFF555E66.toInt(), 63f, 0.35f, z, alpha = 0.7f)
        }
        for (z in listOf(69.4f, 70.2f)) {
            lg.addCyl(0.25f, 27f, 0xFF8D99A3.toInt(), 55.5f, 0.7f, z, horizontalX = true, alpha = 0.7f)
        }
        // Area 5 oil trunk lines
        for (z in listOf(73.5f, 75.5f, 77.5f, 79.5f)) {
            lg.addCyl(0.22f, 56f, 0xFFE67E22.toInt(), 40f, 0.5f, z, horizontalX = true, alpha = 0.7f)
            for (x in listOf(20f, 36f, 52f)) {
                lg.addBox(0.6f, 0.9f, 0.6f, 0xFF555E66.toInt(), x, 0.5f, z, alpha = 0.7f)
            }
        }
        // Future loops 15, 27, 29, 26 + tank circles
        fun addDashedLoop(pts: List<Pair<Float, Float>>, col: Int, y: Float) {
            for (i in pts.indices) {
                val a = pts[i]
                val b = pts[(i + 1) % pts.size]
                lines.add(LinePrim(Vec3(a.first, y, a.second), Vec3(b.first, y, b.second), col, 2.2f, true, 4))
            }
        }
        for ((cx, cz) in listOf(70.5f to 17.5f, 70.5f to 23f)) {
            val circlePts = List(16) { i ->
                val a = (i * PI / 8.0).toFloat()
                Pair(cx + 2f * cos(a), cz + 2f * sin(a))
            }
            addDashedLoop(circlePts, 0xFF8E24AA.toInt(), 0.3f)
        }
        dataset.zonePolygons[15]?.let { addDashedLoop(it.points, 0xFF8E24AA.toInt(), 0.3f) }
        dataset.zonePolygons[27]?.let { addDashedLoop(it.points, 0xFF607D8B.toInt(), 0.3f) }
        dataset.zonePolygons[29]?.let { addDashedLoop(it.points, 0xFF00897B.toInt(), 0.3f) }
        dataset.zonePolygons[26]?.let { zp ->
            addDashedLoop(zp.points, 0xFFFF0000.toInt(), 0.4f)
            zp.points.take(4).forEach { (x, z) ->
                lg.addCyl(0.12f, 2.6f, 0xFFFF0000.toInt(), x, 1.3f, z, alpha = 0.8f)
                lg.addBox(1.4f, 0.8f, 0.1f, 0xFFFFFFFF.toInt(), x, 2.6f, z, alpha = 0.9f)
            }
        }
        // Hydrants along fire ring (pipes[3])
        dataset.pipes.getOrNull(3)?.paths?.forEach { pl ->
            for (i in 1 until pl.size) {
                val a = pl[i - 1]; val b = pl[i]
                val len = hypot(b.first - a.first, b.second - a.second)
                val n = (len / 20f).toInt()
                for (k in 1..n) {
                    val t = k.toFloat() / (n + 1)
                    val x = a.first + (b.first - a.first) * t
                    val z = a.second + (b.second - a.second) * t
                    lg.addCyl(0.22f, 1.1f, 0xFFC0392B.toInt(), x, 0.55f, z, alpha = 0.75f)
                }
            }
        }
        lg.emitInto(faces, lines)
    }

    fun parseColorInt(hex: String): Int {
        val clean = hex.trim().removePrefix("#")
        return try {
            val v = clean.toLong(16)
            when (clean.length) {
                6 -> (0xFF000000L or v).toInt()
                8 -> v.toInt()
                else -> 0xFF607D8B.toInt()
            }
        } catch (_: Exception) {
            0xFF607D8B.toInt()
        }
    }
}

class SceneProjection(
    private val camPos: Vec3,
    private val right: Vec3,
    private val up: Vec3,
    private val fwd: Vec3,
    private val width: Float,
    private val height: Float
) {
    private val focal = (height / 2f) / tan(Math.toRadians(20.0)).toFloat()

    companion object {
        fun fromCamera(cam: SceneCamera, width: Float, height: Float): SceneProjection {
            val sp = sin(cam.ph)
            val cp = cos(cam.ph)
            val st = sin(cam.th)
            val ct = cos(cam.th)
            val cx = cam.tx + cam.ds * sp * st
            val cy = cam.ds * cp
            val cz = cam.tz + cam.ds * sp * ct

            val fx = cam.tx - cx
            val fy = -cy
            val fz = cam.tz - cz
            val fl = sqrt(fx * fx + fy * fy + fz * fz).coerceAtLeast(1e-5f)
            val fwd = Vec3(fx / fl, fy / fl, fz / fl)

            // cross(fwd, (0, 1, 0)) = (-fwd.z, 0, fwd.x)
            var rx = -fwd.z
            var rz = fwd.x
            val rl = sqrt(rx * rx + rz * rz)
            val right = if (rl > 1e-4f) Vec3(rx / rl, 0f, rz / rl) else Vec3(1f, 0f, 0f)

            // cross(right, fwd)
            val up = Vec3(
                right.y * fwd.z - right.z * fwd.y,
                right.z * fwd.x - right.x * fwd.z,
                right.x * fwd.y - right.y * fwd.x
            )
            return SceneProjection(Vec3(cx, cy, cz), right, up, fwd, width, height)
        }
    }

    fun project(p: Vec3, out: FloatArray): Boolean {
        val dx = p.x - camPos.x
        val dy = p.y - camPos.y
        val dz = p.z - camPos.z
        val vz = dx * fwd.x + dy * fwd.y + dz * fwd.z
        if (vz <= 1.2f) return false
        val vx = dx * right.x + dy * right.y + dz * right.z
        val vy = dx * up.x + dy * up.y + dz * up.z
        out[0] = width / 2f + (vx / vz) * focal
        out[1] = height / 2f - (vy / vz) * focal
        out[2] = vz
        return true
    }

    fun groundHit(screenX: Float, screenY: Float): Pair<Float, Float>? {
        val ndcX = (screenX - width / 2f) / focal
        val ndcY = -(screenY - height / 2f) / focal
        val dirX = fwd.x + right.x * ndcX + up.x * ndcY
        val dirY = fwd.y + right.y * ndcX + up.y * ndcY
        val dirZ = fwd.z + right.z * ndcX + up.z * ndcY
        if (abs(dirY) < 1e-4f) return null
        val t = -camPos.y / dirY
        if (t <= 0f) return null
        return Pair(camPos.x + dirX * t, camPos.z + dirZ * t)
    }
}

fun DrawScope.render3DScene(
    scene: Scene3DData,
    cam: SceneCamera,
    vis: SceneVisibility,
    mapBitmap: Bitmap?,
    measurePoints: List<Pair<Float, Float>>,
    hitTargetsOut: MutableList<HitTarget2D>,
    zoneColorOverrides: Map<Int, Int> = emptyMap(),
    eqLayerMap: Map<Int, String> = emptyMap()
) {
    hitTargetsOut.clear()
    val w = size.width
    val h = size.height
    if (w <= 10f || h <= 10f) return

    val proj = SceneProjection.fromCamera(cam, w, h)
    val tmp = FloatArray(3)

    // 1. Background sky + ground earth plane
    drawRect(Color(0xFFD5DDE2))
    drawEarthGround(proj, tmp)

    // 2. Plant base map (166 x 220 centered at 0,0,0 -> X[-83..83], Z[-110..110]) using 4x4 perspective patches
    if (vis.baseMap && mapBitmap != null) {
        drawPerspectiveBaseMap(proj, mapBitmap, tmp)
    }

    // 3. Zone ground plates (drawn right over base map before 3D volumes)
    if (vis.zones) {
        drawIntoCanvas { canvas ->
            val nc = canvas.nativeCanvas
            val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
            val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 2.2f
            }
            val path = Path()
            for (f in scene.faces) {
                if (f.layer != 0) continue
                path.reset()
                var anyOff = false
                var sumX = 0f; var sumY = 0f; var avgZ = 0f
                for (i in f.pts.indices) {
                    if (!proj.project(f.pts[i], tmp)) {
                        anyOff = true
                        break
                    }
                    if (i == 0) path.moveTo(tmp[0], tmp[1]) else path.lineTo(tmp[0], tmp[1])
                    sumX += tmp[0]; sumY += tmp[1]; avgZ += tmp[2]
                }
                if (anyOff) continue
                path.close()
                val baseColor = if (vis.colorMode != "CAD") (zoneColorOverrides[f.zoneId] ?: f.colorInt) else f.colorInt
                fillPaint.color = applyAlpha(baseColor, if (vis.colorMode != "CAD") 0.50f else f.alpha)
                nc.drawPath(path, fillPaint)
                f.strokeInt?.let { stCol ->
                    strokePaint.color = stCol
                    nc.drawPath(path, strokePaint)
                }
            }
        }
    }

    // 4. Painter's algorithm 3D primitives (faces & lines)
    class SortedDraw(val depth: Float, val face: FacePrim? = null, val line: LinePrim? = null, val sx: FloatArray, val sy: FloatArray)
    val draws = ArrayList<SortedDraw>(scene.faces.size + scene.lines.size)

    for (f in scene.faces) {
        if (f.layer == 0) continue
        if (f.layer == 1 && !vis.equipment) continue
        if (f.layer == 2 && !vis.photoStructs) continue
        if (f.layer == 3 && !vis.pipes) continue
        if (f.layer == 4 && !vis.proposed) continue
        if (vis.disciplineFilter != "ALL" && f.layer == 1) {
            val lyr = eqLayerMap[f.eqIndex] ?: "MECHANICAL"
            if (lyr != vis.disciplineFilter) continue
        }
        if (vis.sectionPlaneEnabled && f.pts.any { it.y > vis.sectionPlaneY }) continue

        val n = f.pts.size
        val sx = FloatArray(n)
        val sy = FloatArray(n)
        var sumD = 0f
        var ok = true
        var sumX = 0f; var sumY = 0f
        for (i in 0 until n) {
            if (!proj.project(f.pts[i], tmp)) {
                ok = false
                break
            }
            sx[i] = tmp[0]
            sy[i] = tmp[1]
            sumX += tmp[0]; sumY += tmp[1]
            sumD += tmp[2]
        }
        if (!ok) continue
        if (sx.all { it < -60f } || sx.all { it > w + 60f } || sy.all { it < -60f } || sy.all { it > h + 60f }) continue
        val avgD = sumD / n
        draws.add(SortedDraw(avgD, face = f, sx = sx, sy = sy))
        if (f.zoneId > 0) {
            hitTargetsOut.add(
                HitTarget2D(
                    cx = sumX / n,
                    cy = sumY / n,
                    radius = 28f,
                    depth = avgD,
                    zoneId = f.zoneId,
                    eqIndex = f.eqIndex,
                    interZoneKey = f.interZoneKey
                )
            )
        }
    }

    for (l in scene.lines) {
        if (l.layer == 5 && !vis.grid) continue
        if (l.layer == 1 && !vis.equipment) continue
        if (l.layer == 2 && !vis.photoStructs) continue
        if (l.layer == 4 && !vis.proposed) continue
        if (vis.sectionPlaneEnabled && (l.a.y > vis.sectionPlaneY || l.b.y > vis.sectionPlaneY)) continue
        if (!proj.project(l.a, tmp)) continue
        val ax = tmp[0]; val ay = tmp[1]; val az = tmp[2]
        if (!proj.project(l.b, tmp)) continue
        val bx = tmp[0]; val by = tmp[1]; val bz = tmp[2]
        draws.add(
            SortedDraw(
                depth = (az + bz) / 2f,
                line = l,
                sx = floatArrayOf(ax, bx),
                sy = floatArrayOf(ay, by)
            )
        )
    }

    draws.sortByDescending { it.depth }

    drawIntoCanvas { canvas ->
        val nc = canvas.nativeCanvas
        val facePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        val edgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 1f
            color = 0x24000000
        }
        val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
        val dashEffect = android.graphics.DashPathEffect(floatArrayOf(12f, 8f), 0f)
        val path = Path()

        for (d in draws) {
            if (d.face != null) {
                val f = d.face
                path.reset()
                path.moveTo(d.sx[0], d.sy[0])
                for (i in 1 until d.sx.size) path.lineTo(d.sx[i], d.sy[i])
                path.close()
                val drawColor = if (vis.colorMode != "CAD" && f.layer == 1 && f.zoneId > 0) {
                    zoneColorOverrides[f.zoneId] ?: f.colorInt
                } else f.colorInt
                facePaint.color = shadeAndAlpha(drawColor, f.shade, f.alpha)
                nc.drawPath(path, facePaint)
                if (f.layer == 1) nc.drawPath(path, edgePaint)
            } else if (d.line != null) {
                val l = d.line
                linePaint.color = l.colorInt
                linePaint.strokeWidth = l.widthPx
                linePaint.pathEffect = if (l.dashed) dashEffect else null
                nc.drawLine(d.sx[0], d.sy[0], d.sx[1], d.sy[1], linePaint)
            }
        }
    }

    // 5. Measurement overlay
    if (measurePoints.isNotEmpty()) {
        val pts2D = measurePoints.mapNotNull { (mx, mz) ->
            if (proj.project(Vec3(mx, 0.5f, mz), tmp)) Offset(tmp[0], tmp[1]) else null
        }
        if (pts2D.size > 1) {
            for (i in 1 until pts2D.size) {
                drawLine(Color(0xFFE11D48), pts2D[i - 1], pts2D[i], strokeWidth = 5f)
            }
            if (pts2D.size > 2) {
                drawLine(Color(0x88E11D48), pts2D.last(), pts2D.first(), strokeWidth = 3f)
            }
        }
        for (p in pts2D) {
            drawCircle(Color(0xFFE11D48), radius = 10f, center = p)
            drawCircle(Color.White, radius = 4f, center = p)
        }
    }

    // 6. Floating Labels & Badges
    drawIntoCanvas { canvas ->
        val nc = canvas.nativeCanvas
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.CENTER
            isFakeBoldText = true
        }

        for (lb in scene.labels) {
            val show = when (lb.kind) {
                0 -> vis.labels
                1 -> vis.posTags
                2 -> vis.labels
                3 -> vis.interArea
                else -> false
            }
            if (!show) continue
            if (!proj.project(lb.pos, tmp)) continue
            val sx = tmp[0]; val sy = tmp[1]; val depth = tmp[2]
            if (sx < -80f || sx > w + 80f || sy < -80f || sy > h + 80f) continue

            when (lb.kind) {
                0 -> {
                    val r = (1800f / depth).coerceIn(13f, 24f)
                    bgPaint.color = lb.colorInt
                    nc.drawCircle(sx, sy, r, bgPaint)
                    borderPaint.color = 0xFF111111.toInt()
                    borderPaint.strokeWidth = 2.5f
                    nc.drawCircle(sx, sy, r, borderPaint)
                    textPaint.color = if (isDarkColorInt(lb.colorInt)) 0xFFFFFFFF.toInt() else 0xFF111111.toInt()
                    textPaint.textSize = r * 1.15f
                    nc.drawText(lb.text, sx, sy + textPaint.textSize * 0.36f, textPaint)
                    hitTargetsOut.add(HitTarget2D(sx, sy, r + 14f, depth - 50f, lb.zoneId))
                }
                1 -> {
                    if (depth > 190f) continue
                    val tw = 64f; val th = 26f
                    bgPaint.color = 0xEBFFFFFF.toInt()
                    nc.drawRect(sx - tw / 2, sy - th / 2, sx + tw / 2, sy + th / 2, bgPaint)
                    borderPaint.color = 0xFF111111.toInt()
                    borderPaint.strokeWidth = 2f
                    nc.drawRect(sx - tw / 2, sy - th / 2, sx + tw / 2, sy + th / 2, borderPaint)
                    textPaint.color = 0xFF111111.toInt()
                    textPaint.textSize = 18f
                    nc.drawText(lb.text, sx, sy + 6f, textPaint)
                }
                2 -> {
                    if (depth > 230f) continue
                    textPaint.textSize = 19f
                    val tw = textPaint.measureText(lb.text) + 18f
                    val th = 30f
                    bgPaint.color = 0xF0FFFFFF.toInt()
                    nc.drawRoundRect(sx - tw / 2, sy - th / 2, sx + tw / 2, sy + th / 2, 6f, 6f, bgPaint)
                    borderPaint.color = lb.colorInt
                    borderPaint.strokeWidth = 2.5f
                    nc.drawRoundRect(sx - tw / 2, sy - th / 2, sx + tw / 2, sy + th / 2, 6f, 6f, borderPaint)
                    textPaint.color = 0xFF1D2A33.toInt()
                    nc.drawText(lb.text, sx, sy + 7f, textPaint)
                }
                3 -> {
                    textPaint.textSize = 20f
                    val tw = max(textPaint.measureText(lb.text) + 28f, 160f)
                    val th = 56f
                    bgPaint.color = 0xF2FFFFFF.toInt()
                    nc.drawRoundRect(sx - tw / 2, sy - th / 2, sx + tw / 2, sy + th / 2, 12f, 12f, bgPaint)
                    borderPaint.color = lb.colorInt
                    borderPaint.strokeWidth = 3f
                    nc.drawRoundRect(sx - tw / 2, sy - th / 2, sx + tw / 2, sy + th / 2, 12f, 12f, borderPaint)
                    textPaint.color = lb.colorInt
                    nc.drawText(lb.text, sx, sy - 4f, textPaint)
                    // Zone number dots
                    val nums = lb.subNums
                    val spacing = 22f
                    val startX = sx - ((nums.size - 1) * spacing) / 2f
                    nums.forEachIndexed { idx, n ->
                        val nx = startX + idx * spacing
                        val ny = sy + 15f
                        bgPaint.color = lb.colorInt
                        nc.drawCircle(nx, ny, 9.5f, bgPaint)
                        textPaint.color = 0xFFFFFFFF.toInt()
                        textPaint.textSize = 13f
                        nc.drawText(n.toString(), nx, ny + 4.5f, textPaint)
                    }
                    hitTargetsOut.add(
                        HitTarget2D(
                            cx = sx,
                            cy = sy,
                            radius = tw / 2f,
                            depth = depth - 100f,
                            zoneId = -1,
                            interZoneKey = lb.interZoneKey
                        )
                    )
                }
            }
        }
    }
}

private fun DrawScope.drawEarthGround(proj: SceneProjection, tmp: FloatArray) {
    val corners = arrayOf(
        Vec3(-350f, -0.1f, -350f),
        Vec3(350f, -0.1f, -350f),
        Vec3(350f, -0.1f, 350f),
        Vec3(-350f, -0.1f, 350f)
    )
    // Always fill bottom-ish canvas subtly if zoomed closely so ground looks warm beige
    drawIntoCanvas { canvas ->
        val nc = canvas.nativeCanvas
        val path = Path()
        var valid = true
        for (i in 0..3) {
            if (!proj.project(corners[i], tmp)) {
                valid = false
                break
            }
            if (i == 0) path.moveTo(tmp[0], tmp[1]) else path.lineTo(tmp[0], tmp[1])
        }
        if (valid) {
            path.close()
            val p = Paint().apply { color = 0xFFC4BFAE.toInt(); style = Paint.Style.FILL }
            nc.drawPath(path, p)
        } else {
            // horizon fill below camera target
            nc.drawRect(0f, size.height * 0.25f, size.width, size.height, Paint().apply { color = 0xFFC4BFAE.toInt() })
        }
    }
}

private fun DrawScope.drawPerspectiveBaseMap(proj: SceneProjection, bitmap: Bitmap, tmp: FloatArray) {
    val bmW = bitmap.width.toFloat()
    val bmH = bitmap.height.toFloat()
    val n = 4
    val mat = Matrix()
    val src = FloatArray(8)
    val dst = FloatArray(8)
    val clipPath = Path()
    val paint = Paint(Paint.FILTER_BITMAP_FLAG)

    drawIntoCanvas { canvas ->
        val nc = canvas.nativeCanvas
        for (ix in 0 until n) {
            val u0 = ix.toFloat() / n
            val u1 = (ix + 1).toFloat() / n
            val x0 = -83f + u0 * 166f
            val x1 = -83f + u1 * 166f
            for (iz in 0 until n) {
                val v0 = iz.toFloat() / n
                val v1 = (iz + 1).toFloat() / n
                val z0 = -110f + v0 * 220f
                val z1 = -110f + v1 * 220f

                if (!proj.project(Vec3(x0, 0f, z0), tmp)) continue
                val ax = tmp[0]; val ay = tmp[1]
                if (!proj.project(Vec3(x1, 0f, z0), tmp)) continue
                val bx = tmp[0]; val by = tmp[1]
                if (!proj.project(Vec3(x1, 0f, z1), tmp)) continue
                val cx = tmp[0]; val cy = tmp[1]
                if (!proj.project(Vec3(x0, 0f, z1), tmp)) continue
                val dx = tmp[0]; val dy = tmp[1]

                src[0] = u0 * bmW; src[1] = v0 * bmH
                src[2] = u1 * bmW; src[3] = v0 * bmH
                src[4] = u1 * bmW; src[5] = v1 * bmH
                src[6] = u0 * bmW; src[7] = v1 * bmH

                dst[0] = ax; dst[1] = ay
                dst[2] = bx; dst[3] = by
                dst[4] = cx; dst[5] = cy
                dst[6] = dx; dst[7] = dy

                if (mat.setPolyToPoly(src, 0, dst, 0, 4)) {
                    clipPath.reset()
                    clipPath.moveTo(ax, ay)
                    clipPath.lineTo(bx, by)
                    clipPath.lineTo(cx, cy)
                    clipPath.lineTo(dx, dy)
                    clipPath.close()
                    nc.save()
                    nc.clipPath(clipPath)
                    nc.drawBitmap(bitmap, mat, paint)
                    nc.restore()
                }
            }
        }
    }
}

private fun applyAlpha(colorInt: Int, alpha: Float): Int {
    val a = ((colorInt ushr 24) * alpha).toInt().coerceIn(0, 255)
    return (a shl 24) or (colorInt and 0x00FFFFFF)
}

private fun shadeAndAlpha(colorInt: Int, shade: Float, alpha: Float): Int {
    val r = (((colorInt ushr 16) and 0xFF) * shade).toInt().coerceIn(0, 255)
    val g = (((colorInt ushr 8) and 0xFF) * shade).toInt().coerceIn(0, 255)
    val b = ((colorInt and 0xFF) * shade).toInt().coerceIn(0, 255)
    val a = (255 * alpha).toInt().coerceIn(0, 255)
    return (a shl 24) or (r shl 16) or (g shl 8) or b
}
