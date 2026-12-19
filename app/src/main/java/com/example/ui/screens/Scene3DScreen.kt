package com.example.ui.screens

import android.graphics.Bitmap
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.*
import com.example.ui.theme.JetBrainsMonoFontFamily
import kotlin.math.*

@Composable
fun Scene3DScreen(
    dataset: PlantDataset,
    equipmentRows: List<EquipmentRecord>,
    activeModels3d: List<Model3DItem>,
    mapBitmap: Bitmap?,
    selectedZoneId: Int?,
    selectedEqIndex: Int?,
    onPickZoneOrEq: (zoneId: Int?, eqIndex: Int?, openModal: Boolean) -> Unit,
    onOpenInterZone: (String) -> Unit,
    onOpenPhoto: (albumId: String, index: Int) -> Unit,
    onFocusMap: (zoneId: Int, eqIndex: Int) -> Unit,
    onShowMessage: (String) -> Unit,
    glbState: com.example.viewmodel.GlbUiState = com.example.viewmodel.GlbUiState(),
    permits: List<com.example.core.safety.PermitSafetyEngine.PermitRecord> = emptyList(),
    calibratedMetersPerUnit: Double? = null,
    onInspectGlbBytes: (ByteArray) -> com.example.core.glb.GlbEngine.GlbInspection = {
        com.example.core.glb.GlbEngine.GlbInspection(valid = false, error = "Unavailable")
    },
    onSaveViewpoint: (zoneId: Int, name: String, cam: SceneCamera) -> Unit = { _, _, _ -> },
    onDeleteViewpoint: (id: String) -> Unit = {}
) {
    var cam by remember { mutableStateOf(SceneCamera()) }
    var vis by remember { mutableStateOf(SceneVisibility()) }
    var toolsExpanded by remember { mutableStateOf(false) }
    var measurePoints by remember { mutableStateOf<List<Pair<Float, Float>>>(emptyList()) }
    var canvasSize by remember { mutableStateOf(IntSize(1, 1)) }
    val hitTargets = remember { mutableListOf<HitTarget2D>() }

    val sceneData = remember(
        dataset,
        activeModels3d,
        equipmentRows,
        selectedZoneId,
        selectedEqIndex,
        vis.isolate,
        vis.explode
    ) {
        Scene3DBuilder.buildScene(
            dataset = dataset,
            models3d = activeModels3d,
            equipmentRows = equipmentRows,
            selectedZoneId = selectedZoneId,
            selectedEqIndex = selectedEqIndex,
            isolate = vis.isolate,
            explode = vis.explode
        )
    }

    val selZone = selectedZoneId?.let { id -> dataset.zones.firstOrNull { it.id == id } }
    val selEq = selectedEqIndex?.let { idx -> equipmentRows.firstOrNull { it.index == idx } }

    Column(modifier = Modifier.fillMaxSize()) {
        // Primary Toolbar
        Surface(
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 1.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ToolbarChipButton(
                        label = "+",
                        contentDesc = "تكبير / Zoom In",
                        tag = "m3_zoom_in",
                        active = false
                    ) { cam = cam.copy(ds = (cam.ds * 0.8f).coerceAtLeast(15f)) }

                    ToolbarChipButton(
                        label = "-",
                        contentDesc = "تصغير / Zoom Out",
                        tag = "m3_zoom_out",
                        active = false
                    ) { cam = cam.copy(ds = (cam.ds * 1.25f).coerceAtMost(600f)) }

                    ToolbarChipButton(
                        label = "أيزومتري / Iso",
                        tag = "m3_view_iso",
                        active = abs(cam.ph - 0.95f) < 0.08f && abs(cam.th - 0.6f) < 0.08f
                    ) { cam = SceneCamera(th = 0.6f, ph = 0.95f, ds = 260f, tx = 0f, tz = 0f) }

                    ToolbarChipButton(
                        label = "علوي / Top",
                        tag = "m3_view_top",
                        active = cam.ph < 0.12f
                    ) { cam = SceneCamera(th = 0f, ph = 0.05f, ds = 300f, tx = 0f, tz = 0f) }

                    ToolbarChipButton(
                        label = "أمامي / Front",
                        tag = "m3_view_front",
                        active = cam.ph > 1.35f && abs(cam.th) < 0.1f
                    ) { cam = SceneCamera(th = 0f, ph = 1.45f, ds = 260f, tx = 0f, tz = 0f) }

                    ToolbarChipButton(
                        label = "جانبي / Side",
                        tag = "m3_view_side",
                        active = cam.ph > 1.35f && abs(cam.th - (PI / 2f).toFloat()) < 0.1f
                    ) { cam = SceneCamera(th = (PI / 2f).toFloat(), ph = 1.45f, ds = 260f, tx = 0f, tz = 0f) }

                    ToolbarChipButton(
                        label = if (toolsExpanded) "إخفاء الأدوات" else "الأدوات والطبقات",
                        tag = "m3_tools_toggle",
                        active = toolsExpanded
                    ) { toolsExpanded = !toolsExpanded }
                }

                // Expandable Layer & Tools Panel
                AnimatedVisibility(visible = toolsExpanded) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            ToolbarChipButton("المناطق / Zones", active = vis.zones, tag = "m3_tg_zones") {
                                vis = vis.copy(zones = !vis.zones)
                            }
                            ToolbarChipButton("المعدات / Equip", active = vis.equipment, tag = "m3_tg_eq") {
                                vis = vis.copy(equipment = !vis.equipment)
                            }
                            ToolbarChipButton("الأرقام / Labels", active = vis.labels, tag = "m3_tg_labels") {
                                vis = vis.copy(labels = !vis.labels)
                            }
                            ToolbarChipButton("POS", active = vis.posTags, tag = "m3_tg_pos") {
                                vis = vis.copy(posTags = !vis.posTags)
                            }
                            ToolbarChipButton("روابط / Inter", active = vis.interArea, tag = "m3_tg_inter") {
                                vis = vis.copy(interArea = !vis.interArea)
                            }
                            ToolbarChipButton("هياكل الصور", active = vis.photoStructs, tag = "m3_tg_photo") {
                                vis = vis.copy(photoStructs = !vis.photoStructs)
                            }
                            ToolbarChipButton("الخريطة / Map", active = vis.baseMap, tag = "m3_tg_map") {
                                vis = vis.copy(baseMap = !vis.baseMap)
                            }
                            ToolbarChipButton("الشبكة / Grid", active = vis.grid, tag = "m3_tg_grid") {
                                vis = vis.copy(grid = !vis.grid)
                            }
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            ToolbarChipButton("الأنابيب / Pipes", active = vis.pipes, tag = "m3_tg_pipes") {
                                vis = vis.copy(pipes = !vis.pipes)
                            }
                            ToolbarChipButton("المقترحات / Props", active = vis.proposed, tag = "m3_tg_props") {
                                vis = vis.copy(proposed = !vis.proposed)
                            }
                            ToolbarChipButton("عزل / Isolate", active = vis.isolate, tag = "m3_tg_isolate") {
                                vis = vis.copy(isolate = !vis.isolate)
                            }
                            ToolbarChipButton("تفكيك / Explode", active = vis.explode, tag = "m3_tg_explode") {
                                if (!vis.explode && selectedZoneId == null && selectedEqIndex == null) {
                                    onShowMessage("اختر معدة أو منطقة أولاً للتفكيك")
                                } else {
                                    vis = vis.copy(explode = !vis.explode)
                                }
                            }
                            ToolbarChipButton("قياس / Measure", active = vis.measureMode, tag = "m3_tg_meas") {
                                vis = vis.copy(measureMode = !vis.measureMode)
                            }
                            if (measurePoints.isNotEmpty() || vis.measureMode) {
                                ToolbarChipButton("مسح القياس", active = false, tag = "m3_clear_meas") {
                                    measurePoints = emptyList()
                                }
                            }
                        }
                        Scene3DPhaseB2Controls(
                            vis = vis,
                            onVisChange = { vis = it },
                            cam = cam,
                            onCamChange = { cam = it },
                            selectedZoneId = selectedZoneId,
                            glbState = glbState,
                            onInspectGlbBytes = onInspectGlbBytes,
                            onSaveViewpoint = onSaveViewpoint,
                            onDeleteViewpoint = onDeleteViewpoint,
                            onShowMessage = onShowMessage
                        )
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }
        }

        // 3D Viewport
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .onSizeChanged { canvasSize = it }
                    .pointerInput(vis.measureMode) {
                        detectTransformGestures { _, pan, zoom, _ ->
                            if (zoom != 1f) {
                                val newDs = (cam.ds / zoom).coerceIn(15f, 600f)
                                val k = newDs * 0.0006f
                                val ntx = cam.tx - (pan.x * cos(cam.th) + pan.y * sin(cam.th)) * k
                                val ntz = cam.tz - (-pan.x * sin(cam.th) + pan.y * cos(cam.th)) * k
                                cam = cam.copy(ds = newDs, tx = ntx.coerceIn(-120f, 120f), tz = ntz.coerceIn(-140f, 140f))
                            } else {
                                val newTh = cam.th - pan.x * 0.0055f
                                val newPh = (cam.ph - pan.y * 0.0045f).coerceIn(0.05f, 1.50f)
                                cam = cam.copy(th = newTh, ph = newPh)
                            }
                        }
                    }
                    .pointerInput(vis.measureMode, hitTargets.size) {
                        detectTapGestures { pos ->
                            if (vis.measureMode) {
                                val proj = SceneProjection.fromCamera(
                                    cam,
                                    canvasSize.width.toFloat(),
                                    canvasSize.height.toFloat()
                                )
                                proj.groundHit(pos.x, pos.y)?.let { (gx, gz) ->
                                    measurePoints = measurePoints + Pair(gx, gz)
                                }
                                return@detectTapGestures
                            }

                            val best = hitTargets
                                .filter { ht ->
                                    hypot(pos.x - ht.cx, pos.y - ht.cy) <= ht.radius
                                }
                                .minByOrNull { it.depth }

                            if (best != null) {
                                if (best.interZoneKey != null) {
                                    onOpenInterZone(best.interZoneKey)
                                } else if (best.zoneId > 0) {
                                    onPickZoneOrEq(best.zoneId, best.eqIndex.takeIf { it >= 0 }, true)
                                }
                            } else {
                                // Check ground zone polygon fallback
                                val proj = SceneProjection.fromCamera(
                                    cam,
                                    canvasSize.width.toFloat(),
                                    canvasSize.height.toFloat()
                                )
                                proj.groundHit(pos.x, pos.y)?.let { (gx, gz) ->
                                    val hitZone = dataset.zonePolygons.values
                                        .sortedBy { PlantMath.polygonArea(it.points) }
                                        .firstOrNull { PlantMath.pointInPolygon(gx, gz, it.points) }
                                    if (hitZone != null) {
                                        onPickZoneOrEq(hitZone.id, null, true)
                                    } else {
                                        onPickZoneOrEq(null, null, false)
                                    }
                                }
                            }
                        }
                    }
                    .testTag("scene_3d_canvas")
            ) {
                val colorOverrides = when (vis.colorMode) {
                    "RISK" -> dataset.zones.associate { z ->
                        z.id to com.example.core.glb.GlbEngine.riskColorInt(z.id, dataset.hazards[z.id])
                    }
                    "PERMIT" -> dataset.zones.associate { z ->
                        val p = permits.firstOrNull { it.areaId == z.id && it.status.code == "ACTIVE" }
                            ?: permits.firstOrNull { it.areaId == z.id && it.status.code == "APPROVED" }
                            ?: permits.firstOrNull { it.areaId == z.id && it.status.code == "DRAFT" }
                            ?: permits.firstOrNull { it.areaId == z.id }
                        z.id to com.example.core.glb.GlbEngine.permitStatusColorInt(p?.status?.code)
                    }
                    else -> emptyMap()
                }
                render3DScene(
                    scene = sceneData,
                    cam = cam,
                    vis = vis,
                    mapBitmap = mapBitmap,
                    measurePoints = measurePoints,
                    hitTargetsOut = hitTargets,
                    zoneColorOverrides = colorOverrides,
                    eqLayerMap = glbState.eqLayerMap
                )
            }

            // North Arrow & Scale Bar HUD (Top-Start)
            val density = LocalDensity.current
            val ppm = if (canvasSize.height > 0) {
                canvasSize.height.toFloat() / (2f * cam.ds * tan(Math.toRadians(20.0)).toFloat())
            } else 1f
            val niceSteps = listOf(1, 2, 5, 10, 20, 50, 100, 200, 500)
            val scaleMeters = niceSteps.lastOrNull { it * ppm <= 140f } ?: 1
            val scaleBarDp = with(density) { (scaleMeters * ppm).toDp() }

            Surface(
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.88f),
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(10.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            imageVector = Icons.Default.Navigation,
                            contentDescription = "الشمال / North",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier
                                .size(20.dp)
                                .rotate((cam.th * 180f / PI.toFloat()))
                        )
                        Text("N", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                    }
                    Column {
                        Box(
                            modifier = Modifier
                                .width(scaleBarDp.coerceIn(28.dp, 120.dp))
                                .height(6.dp)
                                .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.15f))
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(2.dp)
                                    .align(Alignment.BottomCenter)
                                    .background(MaterialTheme.colorScheme.onSurface)
                            )
                        }
                        Text(
                            text = "~$scaleMeters م",
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily)
                        )
                    }
                }
            }

            // Target Coordinates HUD (Top-End)
            Surface(
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(10.dp)
            ) {
                Text(
                    text = "X %.1f · Z %.1f".format(cam.tx, cam.tz),
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                )
            }

            // Measurement Banner
            if (vis.measureMode) {
                var totalDist = 0.0
                for (i in 1 until measurePoints.size) {
                    val a = measurePoints[i - 1]; val b = measurePoints[i]
                    totalDist += hypot((b.first - a.first).toDouble(), (b.second - a.second).toDouble())
                }
                val areaVal = if (measurePoints.size > 2) PlantMath.polygonArea(measurePoints) else 0.0
                val perim = if (measurePoints.size > 2) {
                    val a = measurePoints.first(); val b = measurePoints.last()
                    totalDist + hypot((b.first - a.first).toDouble(), (b.second - a.second).toDouble())
                } else 0.0

                Surface(
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, Color(0xFFE11D48)),
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(12.dp)
                        .fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(10.dp)) {
                        if (measurePoints.isEmpty()) {
                            Text(
                                "المس نقاطاً على الأرض لقياس المسافة والمساحة (وحدات النموذج)",
                                style = MaterialTheme.typography.bodySmall
                            )
                        } else {
                            val meters = com.example.core.glb.GlbEngine.worldUnitsToMeters(totalDist.toFloat(), calibratedMetersPerUnit)
                            val unitNote = if (calibratedMetersPerUnit != null) "م (معاير)" else "م (تقديري)"
                            Text(
                                "المسافة: %.1f %s (نقاط: %d)".format(meters, unitNote, measurePoints.size),
                                style = MaterialTheme.typography.labelMedium,
                                color = Color(0xFFE11D48)
                            )
                            if (measurePoints.size > 2) {
                                Text(
                                    "المساحة: %.1f · المحيط: %.1f".format(areaVal, perim),
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                        }
                    }
                }
            }

            // Pipes Legend
            if (vis.pipes && !vis.measureMode) {
                Surface(
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.93f),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(10.dp)
                        .widthIn(max = 320.dp)
                ) {
                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            "طبقة الأنابيب: توضيحية غير معتمدة",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold)
                        )
                        Text(
                            "لا تمثل مسارات أو أقطاراً أو اتجاه تدفق حقيقياً؛ لا يوجد P&ID في ملفات المشروع.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            dataset.pipes.forEach { p ->
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Box(
                                        modifier = Modifier
                                            .size(10.dp)
                                            .background(Color(0xFF000000L or p.colorInt.toLong()))
                                    )
                                    Text(p.nameAr, style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }
                    }
                }
            }
        }

        // Selected Zone / Equipment Bottom Action Strip
        if (selZone != null) {
            val directPhotos = dataset.zonePhotos[selZone.id].orEmpty()
            val relatedGal = remember(dataset, selZone.id) { dataset.relatedInterGalleries(selZone.id).firstOrNull() }
            val photoAlbum = when {
                directPhotos.isNotEmpty() -> selZone.id.toString() to directPhotos.size
                relatedGal != null && relatedGal.photos.isNotEmpty() -> relatedGal.key to relatedGal.photos.size
                else -> null
            }
            Surface(
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (selEq != null) "POS ${selEq.pos} — ${selEq.tag}" else "المنطقة ${selZone.id} — ${selZone.nameAr}",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            maxLines = 1
                        )
                        Text(
                            text = if (selEq != null) selEq.desc else selZone.summaryAr,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1
                        )
                    }
                    if (photoAlbum != null) {
                        OutlinedButton(
                            onClick = { onOpenPhoto(photoAlbum.first, 0) },
                            modifier = Modifier
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("m3_zone_photos_btn"),
                            contentPadding = PaddingValues(horizontal = 10.dp)
                        ) {
                            Icon(Icons.Default.PhotoLibrary, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("${photoAlbum.second}")
                        }
                    }
                    OutlinedButton(
                        onClick = { onFocusMap(selZone.id, selEq?.index ?: -1) },
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp)
                    ) {
                        Text("خريطة")
                    }
                    Button(
                        onClick = { onPickZoneOrEq(selZone.id, selEq?.index, true) },
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp)
                    ) {
                        Text("التفاصيل")
                    }
                }
            }
        }
    }
}

@Composable
internal fun ToolbarChipButton(
    label: String,
    active: Boolean,
    tag: String,
    contentDesc: String = label,
    onClick: () -> Unit
) {
    val bg = if (active) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)
    val fg = if (active) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
    val border = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = bg,
        border = BorderStroke(1.dp, border),
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .heightIn(min = 38.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .testTag(tag)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium.copy(fontSize = 12.sp),
                color = fg
            )
        }
    }
}
