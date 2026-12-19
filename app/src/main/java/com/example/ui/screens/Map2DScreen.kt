package com.example.ui.screens

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalTextToolbar
import androidx.compose.ui.platform.TextToolbar
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import android.provider.Settings
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.data.*
import com.example.ui.components.CollapsibleInfoCard
import com.example.ui.components.ProvideSafeTextToolbar
import com.example.ui.components.SearchBarField
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.viewmodel.PtwUiState
import kotlin.math.*

@Composable
fun Map2DScreen(
    dataset: PlantDataset,
    uiState: PtwUiState,
    mapBitmap: Bitmap?,
    onSelectZoneAndEq: (zoneId: Int, eqIndex: Int, openModal: Boolean) -> Unit,
    onOpenZoneModal: (Int) -> Unit,
    onOpenPhoto: (albumId: String, index: Int) -> Unit,
    onToggleGps: () -> Unit,
    onToggleCompass: () -> Unit,
    onToggleRecord: () -> Unit,
    onSetFollow: (Boolean?) -> Unit,
    onClearTrack: () -> Unit,
    onAddCalPoint: (wx: Double, wy: Double, lat: Double, lon: Double) -> Unit,
    onSetSingleCalPoint: (wx: Double, wy: Double, lat: Double, lon: Double) -> Unit,
    onRemoveCalPoint: (Int) -> Unit,
    onResetCalRef: () -> Unit,
    onClearCal: () -> Unit,
    onAveragedGps: () -> Pair<Double, Double>?,
    onRefreshPerms: () -> Unit,
    onGoPermissions: () -> Unit,
    onUpdatePrefs: (GeoPrefs) -> Unit = {},
    onShowMessage: (String) -> Unit
) {
    val context = LocalContext.current
    val density = LocalDensity.current.density
    val focusManager = LocalFocusManager.current
    val textToolbar = LocalTextToolbar.current
    var canvasSize by remember { mutableStateOf(IntSize(1, 1)) }
    var viewX by remember { mutableFloatStateOf(2190f) }
    var viewY by remember { mutableFloatStateOf(1240f) }
    var viewScale by remember { mutableFloatStateOf(0.3f) }
    var hasFittedOnce by remember { mutableStateOf(false) }

    var searchQuery by remember { mutableStateOf("") }
    var calPanelOpen by remember { mutableStateOf(false) }
    var pendingCalWorld by remember { mutableStateOf<Pair<Double, Double>?>(null) }
    var manualCalDialogOpen by remember { mutableStateOf(false) }
    var gpsStatusExpanded by remember { mutableStateOf(false) }
    var windPanelOpen by remember { mutableStateOf(false) }
    val calAnalysis = remember(uiState.calibrationPoints) {
        com.example.core.math.PurePlantMath.analyzeCalibration(
            uiState.calibrationPoints.map {
                com.example.core.math.PurePlantMath.CalPoint(it.wx, it.wy, it.lat, it.lon)
            }
        )
    }

    LaunchedEffect(manualCalDialogOpen) {
        if (manualCalDialogOpen) {
            textToolbar.hide()
            focusManager.clearFocus(force = true)
        }
    }

    val fitAll: () -> Unit = {
        if (canvasSize.width > 0 && canvasSize.height > 0) {
            viewScale = min(canvasSize.width / 1700f, canvasSize.height / 2250f).coerceAtLeast(0.05f)
            viewX = 2190f
            viewY = 1240f
        }
    }

    LaunchedEffect(canvasSize) {
        if (!hasFittedOnce && canvasSize.width > 10 && canvasSize.height > 10) {
            fitAll()
            hasFittedOnce = true
        }
    }

    // Center on selected zone when focused from another screen
    LaunchedEffect(uiState.mapSelectedZoneId, uiState.mapSelectedEqIndex) {
        val zid = uiState.mapSelectedZoneId
        if (zid > 0) {
            val zp = dataset.zonePolygons[zid]
            if (zp != null) {
                if (uiState.mapSelectedEqIndex >= 0) {
                    val m = uiState.activeModels3d.firstOrNull { it.eqIndex == uiState.mapSelectedEqIndex }
                    if (m != null) {
                        viewX = 2190f + 10f * m.x
                        viewY = 1240f + 10f * m.z
                        viewScale = max(viewScale, 0.85f)
                        return@LaunchedEffect
                    }
                }
                viewX = 2190f + 10f * zp.labelPos.first
                viewY = 1240f + 10f * zp.labelPos.second
            }
        }
    }

    // Auto-start GPS once on entering Map screen if permission and location services are already enabled
    var autoStartAttempted by remember { mutableStateOf(false) }
    LaunchedEffect(uiState.hasLocationPerm, uiState.isLocationServicesEnabled) {
        if (!autoStartAttempted && uiState.hasLocationPerm && uiState.isLocationServicesEnabled && !uiState.gpsOn) {
            autoStartAttempted = true
            onToggleGps()
        }
    }

    // Follow GPS fix (only pan when inside plant bounds)
    LaunchedEffect(uiState.gpsFix, uiState.followUser) {
        val fix = uiState.gpsFix
        if (uiState.followUser && fix?.wx != null && fix.wy != null && PlantMath.isInsidePlantBounds(fix.wx, fix.wy)) {
            viewX = fix.wx.toFloat()
            viewY = fix.wy.toFloat()
        }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val obs = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                onRefreshPerms()
            }
        }
        lifecycleOwner.lifecycle.addObserver(obs)
        onDispose { lifecycleOwner.lifecycle.removeObserver(obs) }
    }

    var pendingFollowAfterPerm by remember { mutableStateOf(false) }
    val permLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        onRefreshPerms()
        val ok = grants[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            grants[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        if (ok) {
            if (!uiState.gpsOn) onToggleGps()
            if (pendingFollowAfterPerm) {
                pendingFollowAfterPerm = false
                onSetFollow(true)
            }
        } else {
            pendingFollowAfterPerm = false
            onShowMessage("يلزم إذن الموقع لتشغيل GPS")
        }
    }

    val gpxExportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/gpx+xml")
    ) { uri: Uri? ->
        if (uri != null) {
            runCatching {
                val gpx = PlantExportHelper.buildGpxXml(uiState.trackPoints, "PTW_Track")
                context.contentResolver.openOutputStream(uri)?.use { it.write(gpx.toByteArray(Charsets.UTF_8)) }
                onShowMessage("تم تصدير ملف GPX بنجاح")
            }.onFailure {
                onShowMessage("تعذّر حفظ GPX: ${it.message}")
            }
        }
    }

    val searchMatches = remember(searchQuery, dataset.zones, uiState.equipmentRows) {
        val q = searchQuery.trim()
        if (q.isEmpty()) emptyList()
        else {
            val zHits = dataset.zones.filter {
                it.id.toString() == q || it.nameAr.contains(q, true) || it.summaryAr.contains(q, true)
            }.take(6).map { "zone" to it }
            val eqHits = uiState.equipmentRows.filter {
                !it.isDeleted && (it.pos.contains(q, true) || it.tag.contains(q, true) || it.desc.contains(q, true))
            }.take(12).map { "eq" to it }
            zHits + eqHits
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // Search Bar
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surface)
                .padding(horizontal = 10.dp, vertical = 6.dp)
        ) {
            SearchBarField(
                query = searchQuery,
                onQueryChange = { searchQuery = it },
                placeholder = "ابحث عن منطقة، رقم POS أو Tag...",
                testTag = "map_search_input"
            )
            if (searchMatches.isNotEmpty()) {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 200.dp)
                        .padding(top = 4.dp),
                    elevation = CardDefaults.cardElevation(defaultElevation = 4.dp)
                ) {
                    LazyColumn {
                        items(searchMatches) { (kind, obj) ->
                            if (kind == "zone") {
                                val z = obj as ZoneInfo
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .defaultMinSize(minHeight = 48.dp)
                                        .clickable {
                                            textToolbar.hide()
                                            focusManager.clearFocus(force = true)
                                            searchQuery = ""
                                            onSelectZoneAndEq(z.id, -1, false)
                                        }
                                        .padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text("منطقة ${z.id}", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                                    Text(z.nameAr, style = MaterialTheme.typography.bodyMedium)
                                }
                            } else {
                                val eq = obj as EquipmentRecord
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .defaultMinSize(minHeight = 48.dp)
                                        .clickable {
                                            textToolbar.hide()
                                            focusManager.clearFocus(force = true)
                                            searchQuery = ""
                                            onSelectZoneAndEq(eq.areaId, eq.index, false)
                                        }
                                        .padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        eq.pos,
                                        style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMonoFontFamily),
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Text("${eq.tag} — ${eq.desc}", style = MaterialTheme.typography.bodySmall, maxLines = 1)
                                }
                            }
                            HorizontalDivider()
                        }
                    }
                }
            }
        }

        // Location Services Disabled Banner
        if (!uiState.isLocationServicesEnabled || uiState.locationNeedsSystemSettings) {
            Surface(
                color = MaterialTheme.colorScheme.tertiaryContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Default.LocationOff, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                    Text(
                        text = "خدمات الموقع (GPS) على الجهاز مطفأة — يجب تفعيلها لاستقبال الإحداثيات.",
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        onClick = {
                            runCatching {
                                context.startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))
                            }
                        },
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                    ) {
                        Text("تفعيل الموقع")
                    }
                }
            }
        }

        // Hazard Alert Banner
        if (!uiState.hazardAlertText.isNullOrBlank()) {
            Surface(
                color = MaterialTheme.colorScheme.errorContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.error),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Default.Warning, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                    Text(
                        text = uiState.hazardAlertText,
                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onErrorContainer
                    )
                }
            }
        }

        // Controls Row
        Surface(color = MaterialTheme.colorScheme.surface) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                MapToolBtn(
                    label = if (uiState.gpsOn) "إيقاف GPS" else "تشغيل GPS",
                    active = uiState.gpsOn,
                    tag = "map_gps_toggle"
                ) {
                    if (uiState.gpsOn || uiState.hasLocationPerm) {
                        onToggleGps()
                    } else {
                        permLauncher.launch(
                            arrayOf(
                                Manifest.permission.ACCESS_FINE_LOCATION,
                                Manifest.permission.ACCESS_COARSE_LOCATION
                            )
                        )
                    }
                }
                MapToolBtn(
                    label = if (uiState.compassOn) "بوصلة ✓" else "البوصلة",
                    active = uiState.compassOn,
                    tag = "map_compass_toggle"
                ) { onToggleCompass() }

                MapToolBtn(
                    label = "معايرة (${uiState.calibrationPoints.size})",
                    active = calPanelOpen,
                    tag = "map_cal_toggle"
                ) { calPanelOpen = !calPanelOpen }

                MapToolBtn(
                    label = if (uiState.isRecording) "إيقاف التسجيل" else "تسجيل مسار",
                    active = uiState.isRecording,
                    tag = "map_rec_toggle"
                ) { onToggleRecord() }

                if (uiState.trackPoints.size > 1) {
                    MapToolBtn("تصدير GPX (${uiState.trackPoints.size})", active = false, tag = "map_export_gpx") {
                        gpxExportLauncher.launch("PTW_Track.gpx")
                    }
                    MapToolBtn("مسح المسار", active = false, tag = "map_clear_track") {
                        onClearTrack()
                    }
                }
                MapToolBtn(
                    label = if (uiState.geoPrefs.windOverlayEnabled) "رياح ${uiState.geoPrefs.windFromDeg.toInt()}°" else "الرياح",
                    active = windPanelOpen || uiState.geoPrefs.windOverlayEnabled,
                    tag = "map_wind_toggle"
                ) { windPanelOpen = !windPanelOpen }

                MapToolBtn("الأذونات", active = false, tag = "map_perms_btn") { onGoPermissions() }
            }
        }

        // Wind Direction Control Sub-Panel (Item 28)
        AnimatedVisibility(visible = windPanelOpen) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    FilterChip(
                        selected = uiState.geoPrefs.windOverlayEnabled,
                        onClick = {
                            onUpdatePrefs(uiState.geoPrefs.copy(windOverlayEnabled = !uiState.geoPrefs.windOverlayEnabled))
                        },
                        label = { Text(if (uiState.geoPrefs.windOverlayEnabled) "مخروط الرياح: مفعّل" else "مخروط الرياح: مطفأ") },
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                    )
                    listOf(
                        "NW 315°" to 315f,
                        "N 0°" to 0f,
                        "NE 45°" to 45f,
                        "E 90°" to 90f,
                        "SE 135°" to 135f,
                        "S 180°" to 180f,
                        "W 270°" to 270f
                    ).forEach { (lbl, deg) ->
                        FilterChip(
                            selected = abs(uiState.geoPrefs.windFromDeg - deg) < 1f,
                            onClick = {
                                onUpdatePrefs(uiState.geoPrefs.copy(windOverlayEnabled = true, windFromDeg = deg))
                            },
                            label = { Text(lbl) },
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                        )
                    }
                }
            }
        }

        // Calibration Sub-Panel
        AnimatedVisibility(visible = calPanelOpen) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = if (pendingCalWorld == null)
                            "المس موقعك الفعلي على الخريطة ثم اضغط «استخدام GPS الحالي» (نقطة واحدة تكفي بمقياس المخطط، ونقطتان متباعدتان ≥50م لأعلى دقة)."
                        else
                            "تم تحديد نقطة على الخريطة (${pendingCalWorld!!.first.toInt()}, ${pendingCalWorld!!.second.toInt()}). اختر طريقة الإدخال:",
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    if (pendingCalWorld == null && uiState.gpsFix != null) {
                        val quickNote = if (uiState.transform == null)
                            "معايرة سريعة على مركز المحطة (GPS الحالي)"
                        else
                            "إعادة ربط مركز المحطة بـ GPS الحالي"
                        OutlinedButton(
                            onClick = {
                                val avg = onAveragedGps() ?: (uiState.gpsFix.lat to uiState.gpsFix.lon)
                                onSetSingleCalPoint(2190.0, 1240.0, avg.first, avg.second)
                                viewX = 2190f
                                viewY = 1240f
                                calPanelOpen = false
                            },
                            modifier = Modifier
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("map_quick_cal_center")
                        ) {
                            Icon(Icons.Default.MyLocation, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(quickNote)
                        }
                    }
                    if (pendingCalWorld != null) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = {
                                    val avg = onAveragedGps()
                                    val pt = pendingCalWorld!!
                                    if (avg != null) {
                                        onAddCalPoint(pt.first, pt.second, avg.first, avg.second)
                                        pendingCalWorld = null
                                    } else {
                                        onShowMessage("شغّل GPS وانتظر قراءة صالحة أو استخدم الإدخال اليدوي")
                                    }
                                },
                                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                            ) {
                                Text("استخدام GPS الحالي")
                            }
                            OutlinedButton(
                                onClick = { manualCalDialogOpen = true },
                                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                            ) {
                                Text("إدخال Lat / Lon يدوياً")
                            }
                        }
                    }
                    uiState.transform?.let { tf ->
                        val outlierCount = calAnalysis.outlierIndices.size
                        val calStatusText = when {
                            uiState.calibrationPoints.size <= 1 ->
                                "حالة المعايرة: نشطة ✓ (نقطة واحدة بمقياس المخطط) — أضف نقطة ثانية بعيدة ≥50م لأعلى دقة"
                            outlierCount > 0 ->
                                "حالة المعايرة: تحذير ($outlierCount نقطة شاذة) · خطأ RMS ≈ %.1f م (أقصى %.1f م)".format(calAnalysis.rmsMeters, calAnalysis.maxMeters)
                            else ->
                                "حالة المعايرة: نشطة ✓ · خطأ RMS ≈ %.1f م (أقصى %.1f م)".format(calAnalysis.rmsMeters, calAnalysis.maxMeters)
                        }
                        Text(
                            text = calStatusText,
                            style = MaterialTheme.typography.labelMedium,
                            color = if (outlierCount > 0) MaterialTheme.colorScheme.error else Color(0xFF15803D)
                        )
                    }
                    uiState.geoStatusNote?.let { note ->
                        Text(note, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
                    }
                    if (uiState.calibrationPoints.isNotEmpty()) {
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            uiState.calibrationPoints.forEachIndexed { idx, cp ->
                                val isRestRef = PlantMath.distanceMeters(
                                    cp.lat, cp.lon,
                                    PlantMath.DEFAULT_REFERENCE_POINT.lat,
                                    PlantMath.DEFAULT_REFERENCE_POINT.lon
                                ) < 5.0
                                val isOutlier = idx in calAnalysis.outlierIndices
                                val resMeters = calAnalysis.residuals.getOrNull(idx)?.residualMeters
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = if (isOutlier) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.surface,
                                    border = BorderStroke(1.dp, if (isOutlier) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.outline)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.padding(start = 8.dp)
                                    ) {
                                        Text(
                                            buildString {
                                                append(if (isRestRef) "الاستراحة #${idx + 1}" else "#${idx + 1}")
                                                append(" (${"%.5f".format(cp.lat)}, ${"%.5f".format(cp.lon)})")
                                                if (uiState.calibrationPoints.size >= 2 && resMeters != null) {
                                                    append(" · ±${"%.1f".format(resMeters)}م")
                                                }
                                                if (isOutlier) append(" ⚠شاذة")
                                            },
                                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                            color = if (isOutlier) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSurface
                                        )
                                        IconButton(onClick = { onRemoveCalPoint(idx) }) {
                                            Icon(Icons.Default.Close, contentDescription = "حذف نقطة المعايرة", modifier = Modifier.size(16.dp))
                                        }
                                    }
                                }
                            }
                            TextButton(
                                onClick = onResetCalRef,
                                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                            ) { Text("مرجع الاستراحة") }
                            TextButton(
                                onClick = onClearCal,
                                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                            ) { Text("مسح الكل") }
                        }
                    } else {
                        OutlinedButton(
                            onClick = onResetCalRef,
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                        ) {
                            Text("استعادة نقطة الاستراحة المرجعية (30.41317, 47.60917)")
                        }
                    }
                }
            }
        }

        // Map Viewport
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .onSizeChanged { canvasSize = it }
                    .pointerInput(calPanelOpen) {
                        detectTransformGestures { centroid, pan, zoom, _ ->
                            val w = canvasSize.width.toFloat()
                            val h = canvasSize.height.toFloat()
                            if (zoom != 1f) {
                                val oldScale = viewScale
                                val newScale = (oldScale * zoom).coerceIn(0.08f, 4.0f)
                                val wx = (centroid.x - w / 2f) / oldScale + viewX
                                val wy = (centroid.y - h / 2f) / oldScale + viewY
                                viewScale = newScale
                                viewX = wx - (centroid.x - w / 2f) / newScale
                                viewY = wy - (centroid.y - h / 2f) / newScale
                            }
                            viewX -= pan.x / viewScale
                            viewY -= pan.y / viewScale
                        }
                    }
                    .pointerInput(calPanelOpen, viewX, viewY, viewScale) {
                        detectTapGestures { pos ->
                            val w = canvasSize.width.toFloat()
                            val h = canvasSize.height.toFloat()
                            val wx = (pos.x - w / 2f) / viewScale + viewX
                            val wy = (pos.y - h / 2f) / viewScale + viewY
                            if (calPanelOpen) {
                                pendingCalWorld = Pair(wx.toDouble(), wy.toDouble())
                            } else {
                                val hitZone = PlantMath.zoneAt(wx, wy, dataset.zonePolygons)
                                if (hitZone > 0) {
                                    onSelectZoneAndEq(hitZone, -1, false)
                                }
                            }
                        }
                    }
                    .testTag("map_2d_canvas")
            ) {
                drawRect(Color(0xFFDFE4E7))
                val w = size.width
                val h = size.height
                fun w2sX(x: Float) = (x - viewX) * viewScale + w / 2f
                fun w2sY(y: Float) = (y - viewY) * viewScale + h / 2f

                drawIntoCanvas { canvas ->
                    val nc = canvas.nativeCanvas
                    if (mapBitmap != null) {
                        val ox = w2sX(1360f)
                        val oy = w2sY(140f)
                        val dst = RectF(ox, oy, ox + 1660f * viewScale, oy + 2200f * viewScale)
                        nc.drawBitmap(mapBitmap, null, dst, Paint(Paint.FILTER_BITMAP_FLAG))
                    }

                    val fillP = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
                    val strokeP = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
                    val polyPath = Path()

                    // Polygons
                    dataset.zonePolygons.values.sortedByDescending { PlantMath.polygonArea(PlantMath.mapPolygon(it)) }.forEach { zp ->
                        val mp = PlantMath.mapPolygon(zp)
                        polyPath.reset()
                        mp.forEachIndexed { idx, (px, py) ->
                            val sx = w2sX(px); val sy = w2sY(py)
                            if (idx == 0) polyPath.moveTo(sx, sy) else polyPath.lineTo(sx, sy)
                        }
                        polyPath.close()
                        val col = Scene3DBuilder.parseColorInt(zp.colorHex)
                        val isSel = zp.id == uiState.mapSelectedZoneId
                        val alpha = if (isSel) 136 else if (zp.id == 25) 42 else 82
                        fillP.color = (alpha shl 24) or (col and 0x00FFFFFF)
                        nc.drawPath(polyPath, fillP)
                        strokeP.color = if (isSel) 0xFF000000.toInt() else 0x80000000.toInt()
                        strokeP.strokeWidth = (if (isSel) 3f else 1.2f) * density
                        nc.drawPath(polyPath, strokeP)
                    }

                    // Zone labels
                    val textP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        textAlign = Paint.Align.CENTER
                        isFakeBoldText = true
                    }
                    if (viewScale > 0.1f) {
                        dataset.zonePolygons.values.forEach { zp ->
                            if (zp.id == 25) return@forEach
                            val sx = w2sX(2190f + 10f * zp.labelPos.first)
                            val sy = w2sY(1240f + 10f * zp.labelPos.second)
                            val r = 11f * density
                            val circleCol = Scene3DBuilder.parseColorInt(zp.colorHex)
                            fillP.color = circleCol
                            nc.drawCircle(sx, sy, r, fillP)
                            strokeP.color = 0xFF111111.toInt()
                            strokeP.strokeWidth = 2f * density
                            nc.drawCircle(sx, sy, r, strokeP)
                            textP.color = if (isDarkColorInt(circleCol)) 0xFFFFFFFF.toInt() else 0xFF111111.toInt()
                            textP.textSize = 12f * density
                            nc.drawText(zp.id.toString(), sx, sy + 4.5f * density, textP)
                        }
                    }

                    // Equipment markers in selected zone
                    if (uiState.mapSelectedZoneId > 0) {
                        val eqByIdx = uiState.equipmentRows.associateBy { it.index }
                        uiState.activeModels3d.filter { it.areaId == uiState.mapSelectedZoneId }.forEach { q ->
                            val sx = w2sX(2190f + 10f * q.x)
                            val sy = w2sY(1240f + 10f * q.z)
                            val on = q.eqIndex == uiState.mapSelectedEqIndex && q.eqIndex >= 0
                            fillP.color = if (on) 0xFFEE1111.toInt() else 0xFF111111.toInt()
                            nc.drawCircle(sx, sy, (if (on) 9f else 4f) * density, fillP)
                            strokeP.color = 0xFFFFFFFF.toInt()
                            strokeP.strokeWidth = 1.5f * density
                            nc.drawCircle(sx, sy, (if (on) 9f else 4f) * density, strokeP)
                            val posText = eqByIdx[q.eqIndex]?.pos ?: ""
                            if (posText.isNotEmpty() && (on || viewScale > 0.5f)) {
                                textP.color = 0xFF111111.toInt()
                                textP.textSize = 11f * density
                                nc.drawText(posText, sx, sy - 11f * density, textP)
                            }
                        }
                    }

                    // Track polyline
                    val tf = uiState.transform
                    if (tf != null && uiState.trackPoints.size > 1) {
                        val trkPath = Path()
                        var prevTime = 0L
                        uiState.trackPoints.forEachIndexed { idx, pt ->
                            val (wx, wy) = PlantMath.toWorld(pt.lat, pt.lon, tf)
                            val sx = w2sX(wx.toFloat()); val sy = w2sY(wy.toFloat())
                            if (idx > 0 && pt.timeMs - prevTime <= 60_000L) trkPath.lineTo(sx, sy) else trkPath.moveTo(sx, sy)
                            prevTime = pt.timeMs
                        }
                        strokeP.color = 0xFF7C3AED.toInt()
                        strokeP.strokeWidth = 3f * density
                        nc.drawPath(trkPath, strokeP)
                    }

                    // Calibration markers
                    uiState.calibrationPoints.forEachIndexed { idx, cp ->
                        val sx = w2sX(cp.wx.toFloat()); val sy = w2sY(cp.wy.toFloat())
                        strokeP.color = 0xFFC2410C.toInt()
                        strokeP.strokeWidth = 2.5f * density
                        nc.drawCircle(sx, sy, 7f * density, strokeP)
                        textP.color = 0xFFC2410C.toInt()
                        textP.textSize = 11f * density
                        nc.drawText("#${idx + 1}", sx, sy - 9f * density, textP)
                    }
                    pendingCalWorld?.let { (wx, wy) ->
                        val sx = w2sX(wx.toFloat()); val sy = w2sY(wy.toFloat())
                        fillP.color = 0xFFFF9800.toInt()
                        nc.drawCircle(sx, sy, 8f * density, fillP)
                    }

                    // Wind direction plume cone from Zone 26 Flare (Item 28)
                    val tfForOverlays = uiState.transform
                    if (uiState.geoPrefs.windOverlayEnabled) {
                        val fSx = w2sX(com.example.core.math.PurePlantMath.FLARE_ZONE_26_WX.toFloat())
                        val fSy = w2sY(com.example.core.math.PurePlantMath.FLARE_ZONE_26_WY.toFloat())
                        val ppmW = tfForOverlays?.let { hypot(it.p, it.q).toFloat() }
                            ?: com.example.core.math.PurePlantMath.DEFAULT_WORLD_UNITS_PER_METER.toFloat()
                        val coneR = 260f * ppmW * viewScale
                        val blowToRad = Math.toRadians(((uiState.geoPrefs.windFromDeg + 180f) % 360f).toDouble())
                        val angDeg = if (tfForOverlays != null) {
                            val dx = tfForOverlays.p * sin(blowToRad) + tfForOverlays.q * cos(blowToRad)
                            val dy = tfForOverlays.q * sin(blowToRad) - tfForOverlays.p * cos(blowToRad)
                            Math.toDegrees(atan2(dy, dx)).toFloat()
                        } else {
                            Math.toDegrees(atan2(-cos(blowToRad), sin(blowToRad))).toFloat()
                        }
                        fillP.color = 0x2EEA580C
                        nc.drawArc(RectF(fSx - coneR, fSy - coneR, fSx + coneR, fSy + coneR), angDeg - 32f, 64f, true, fillP)
                        strokeP.color = 0xAAEA580C.toInt()
                        strokeP.strokeWidth = 1.8f * density
                        nc.drawArc(RectF(fSx - coneR, fSy - coneR, fSx + coneR, fSy + coneR), angDeg - 32f, 64f, true, strokeP)
                        val arrowR = Math.toRadians(angDeg.toDouble())
                        val ax = fSx + (min(coneR, 90f * density)) * cos(arrowR).toFloat()
                        val ay = fSy + (min(coneR, 90f * density)) * sin(arrowR).toFloat()
                        strokeP.strokeWidth = 2.5f * density
                        nc.drawLine(fSx, fSy, ax, ay, strokeP)
                        textP.color = 0xFF9A3412.toInt()
                        textP.textSize = 10f * density
                        nc.drawText("رياح من ${uiState.geoPrefs.windFromDeg.toInt()}°", ax, ay - 8f * density, textP)
                    }

                    // Schematic Muster Points (E2) & Nearest route line (Item 27)
                    com.example.core.math.PurePlantMath.SCHEMATIC_MUSTER_POINTS.forEach { mp ->
                        val mx = w2sX(mp.wx.toFloat()); val my = w2sY(mp.wy.toFloat())
                        fillP.color = 0xFF15803D.toInt()
                        nc.drawCircle(mx, my, 10f * density, fillP)
                        strokeP.color = 0xFFFFFFFF.toInt()
                        strokeP.strokeWidth = 2f * density
                        nc.drawCircle(mx, my, 10f * density, strokeP)
                        textP.color = 0xFFFFFFFF.toInt()
                        textP.textSize = 8.5f * density
                        nc.drawText("E2", mx, my + 3f * density, textP)
                    }

                    // Live GPS position + accuracy halo + heading cone
                    val fix = uiState.gpsFix
                    if (tf != null && fix?.wx != null && fix.wy != null && PlantMath.isInsidePlantBounds(fix.wx, fix.wy)) {
                        val pureTf = com.example.core.math.PurePlantMath.Helmert(
                            tf.p, tf.q, tf.tx, tf.ty, tf.originLat, tf.originLon, tf.errorMeters
                        )
                        val nearestMp = com.example.core.math.PurePlantMath.nearestMusterPoint(fix.wx, fix.wy, pureTf)
                        val mpX = w2sX(nearestMp.point.wx.toFloat())
                        val mpY = w2sY(nearestMp.point.wy.toFloat())
                        val dashP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                            style = Paint.Style.STROKE
                            color = 0xCC15803D.toInt()
                            strokeWidth = 2.4f * density
                            pathEffect = android.graphics.DashPathEffect(floatArrayOf(10f * density, 8f * density), 0f)
                        }
                        nc.drawLine(w2sX(fix.wx.toFloat()), w2sY(fix.wy.toFloat()), mpX, mpY, dashP)
                    }
                    if (tf != null && fix?.wx != null && fix.wy != null && PlantMath.isInsidePlantBounds(fix.wx, fix.wy)) {
                        val sx = w2sX(fix.wx.toFloat()); val sy = w2sY(fix.wy.toFloat())
                        val ppm = hypot(tf.p, tf.q).toFloat()
                        val ar = max(8f * density, fix.acc * ppm * viewScale)
                        fillP.color = 0x2E2563EB
                        nc.drawCircle(sx, sy, ar, fillP)

                        val hdgDeg = if (fix.heading != null && (fix.speed ?: 0f) > 0.5f) fix.heading else uiState.compassHeading
                        if (hdgDeg != null) {
                            val hr = Math.toRadians(hdgDeg.toDouble())
                            val dx = tf.p * sin(hr) + tf.q * cos(hr)
                            val dy = tf.q * sin(hr) - tf.p * cos(hr)
                            val angDeg = Math.toDegrees(atan2(dy, dx)).toFloat()
                            val coneR = 26f * density
                            fillP.color = 0x732563EB
                            val arcRect = RectF(sx - coneR, sy - coneR, sx + coneR, sy + coneR)
                            nc.drawArc(arcRect, angDeg - 28f, 56f, true, fillP)
                        }
                        fillP.color = 0xFF2563EB.toInt()
                        nc.drawCircle(sx, sy, 8f * density, fillP)
                        strokeP.color = 0xFFFFFFFF.toInt()
                        strokeP.strokeWidth = 3f * density
                        nc.drawCircle(sx, sy, 8f * density, strokeP)
                    }
                }
            }

            // Floating Map Zoom / Fit / Follow Buttons
            Column(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                FilledTonalIconButton(onClick = { viewScale = (viewScale * 1.25f).coerceAtMost(4f) }) {
                    Icon(Icons.Default.Add, contentDescription = "تكبير الخريطة / Zoom in")
                }
                FilledTonalIconButton(onClick = { viewScale = (viewScale * 0.8f).coerceAtLeast(0.08f) }) {
                    Icon(Icons.Default.Remove, contentDescription = "تصغير الخريطة / Zoom out")
                }
                FilledTonalIconButton(onClick = fitAll) {
                    Icon(Icons.Default.FitScreen, contentDescription = "عرض كامل الخريطة / Fit all")
                }
                FilledTonalIconButton(
                    onClick = {
                        val fix = uiState.gpsFix
                        if (!uiState.gpsOn) {
                            if (uiState.hasLocationPerm) {
                                onToggleGps()
                                onSetFollow(true)
                                if (fix?.wx != null && fix.wy != null && PlantMath.isInsidePlantBounds(fix.wx, fix.wy)) {
                                    viewX = fix.wx.toFloat()
                                    viewY = fix.wy.toFloat()
                                    viewScale = max(viewScale, 0.75f)
                                }
                            } else {
                                pendingFollowAfterPerm = true
                                permLauncher.launch(
                                    arrayOf(
                                        Manifest.permission.ACCESS_FINE_LOCATION,
                                        Manifest.permission.ACCESS_COARSE_LOCATION
                                    )
                                )
                            }
                            return@FilledTonalIconButton
                        }
                        if (uiState.transform == null) {
                            onResetCalRef()
                            onSetFollow(true)
                        } else if (fix?.wx != null && fix.wy != null && !PlantMath.isInsidePlantBounds(fix.wx, fix.wy)) {
                            calPanelOpen = true
                            onShowMessage("موقع GPS الحالي خارج حدود المخطط — أعد المعايرة لموقعك الحالي")
                        } else {
                            val nextFollow = !uiState.followUser
                            onSetFollow(nextFollow)
                            if (nextFollow && fix?.wx != null && fix.wy != null) {
                                viewX = fix.wx.toFloat()
                                viewY = fix.wy.toFloat()
                                viewScale = max(viewScale, 0.75f)
                            }
                        }
                    },
                    colors = IconButtonDefaults.filledTonalIconButtonColors(
                        containerColor = if (uiState.followUser) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.secondaryContainer
                    )
                ) {
                    Icon(Icons.Default.MyLocation, contentDescription = "متابعة موقعي / Follow GPS")
                }
            }
        }

        // Collapsible GPS Status Card
        if (uiState.gpsOn || uiState.gpsFix != null) {
            CollapsibleInfoCard(
                titleAr = "بيانات الموقع المباشر (GPS)",
                titleEn = "Live GPS Telemetry",
                initiallyExpanded = gpsStatusExpanded,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
            ) {
                val fix = uiState.gpsFix
                if (fix == null) {
                    Text("بانتظار قراءة GPS...", style = MaterialTheme.typography.bodySmall)
                } else {
                    val utm = com.example.core.math.PurePlantMath.toUtm(fix.lat, fix.lon)
                    val ageMs = (System.currentTimeMillis() - fix.timeMs).coerceAtLeast(0L)
                    val conf = com.example.core.math.PurePlantMath.gpsConfidence(fix.acc, ageMs)
                    val confColor = when (conf.level) {
                        "EXCELLENT" -> Color(0xFF15803D)
                        "GOOD" -> Color(0xFF0284C7)
                        "FAIR" -> Color(0xFFD97706)
                        else -> MaterialTheme.colorScheme.error
                    }
                    Text(
                        text = "%.7f, %.7f  (±%.0f م · %s)".format(fix.lat, fix.lon, fix.acc, fix.provider),
                        style = MaterialTheme.typography.bodyMedium.copy(fontFamily = JetBrainsMonoFontFamily)
                    )
                    Text(
                        text = "UTM ${utm.first}N  E ${utm.second.toInt()}  N ${utm.third.toInt()}",
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    // GPS Confidence bar (Item 29)
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(vertical = 4.dp)
                    ) {
                        LinearProgressIndicator(
                            progress = { conf.scorePercent / 100f },
                            color = confColor,
                            trackColor = MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier.weight(1f).height(6.dp)
                        )
                        Text(
                            text = "ثقة الإشارة: ${conf.labelAr}",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = confColor
                        )
                    }
                    if (conf.isWeakOrStale) {
                        Text(
                            "⚠ إشارة GPS ضعيفة أو متوقفة — لا تعتمد حدود المنطقة لإصدار التصاريح.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                    val inBounds = fix.wx != null && fix.wy != null && PlantMath.isInsidePlantBounds(fix.wx, fix.wy)
                    val distRefM = PlantMath.distanceMeters(
                        fix.lat, fix.lon,
                        PlantMath.DEFAULT_REFERENCE_POINT.lat,
                        PlantMath.DEFAULT_REFERENCE_POINT.lon
                    )
                    val zName = when {
                        fix.wx == null || fix.wy == null -> "الخريطة غير معايرة — يلزم ربط نقطة واحدة على الأقل"
                        !inBounds -> "خارج حدود المخطط (بعيد عن نقطة المعايرة بـ %.0f م)".format(distRefM)
                        distRefM <= 35.0 -> "قرب جملون / بناية الاستراحة — المنطقة 1 (%.0f م)".format(distRefM)
                        else -> {
                            val zid = PlantMath.zoneAt(fix.wx.toFloat(), fix.wy.toFloat(), dataset.zonePolygons)
                            if (zid > 0) "المنطقة $zid — ${dataset.zones.getOrNull(zid - 1)?.nameAr ?: ""}"
                            else "داخل حدود المحطة (خارج المناطق المرقمة)"
                        }
                    }
                    Text("الموقع: $zName", style = MaterialTheme.typography.bodySmall)
                    if (inBounds && fix.wx != null && fix.wy != null) {
                        val pureTf = uiState.transform?.let {
                            com.example.core.math.PurePlantMath.Helmert(
                                it.p, it.q, it.tx, it.ty, it.originLat, it.originLon, it.errorMeters
                            )
                        }
                        val muster = com.example.core.math.PurePlantMath.nearestMusterPoint(fix.wx, fix.wy, pureTf)
                        Text(
                            "أقرب نقطة تجمع (${muster.point.id} - تخطيطي): ${muster.distanceMeters.toInt()} م · اتجاه ${muster.bearingDeg.toInt()}° (${muster.cardinalAr})",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = Color(0xFF15803D)
                        )
                        if (uiState.geoPrefs.windOverlayEnabled && com.example.core.math.PurePlantMath.isDownwindOfFlare(
                                fix.wx, fix.wy, uiState.geoPrefs.windFromDeg.toDouble(), pureTf
                            )
                        ) {
                            Text(
                                "⚠ أنت في اتجاه الريح من المشاعل (Zone 26) — راقب الغاز والإشعاع الحراري!",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                    if (fix.wx == null || fix.wy == null || !inBounds) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(top = 6.dp)
                        ) {
                            Button(
                                onClick = { calPanelOpen = true },
                                modifier = Modifier
                                    .defaultMinSize(minHeight = 48.dp)
                                    .testTag("gps_card_open_cal")
                            ) {
                                Text(if (fix.wx == null) "تحديد نقطتي على الخريطة" else "إعادة المعايرة")
                            }
                            OutlinedButton(
                                onClick = onResetCalRef,
                                modifier = Modifier
                                    .defaultMinSize(minHeight = 48.dp)
                                    .testTag("gps_card_quick_cal")
                            ) {
                                Text("معايرة بمرجع الاستراحة")
                            }
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 6.dp)) {
                        OutlinedButton(
                            onClick = {
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                cm.setPrimaryClip(ClipData.newPlainText("GPS", "${fix.lat}, ${fix.lon}"))
                                onShowMessage("تم نسخ الإحداثيات")
                            },
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                        ) { Text("نسخ الإحداثيات") }
                        OutlinedButton(
                            onClick = {
                                runCatching {
                                    val uri = Uri.parse("geo:${fix.lat},${fix.lon}?q=${fix.lat},${fix.lon}")
                                    context.startActivity(Intent(Intent.ACTION_VIEW, uri))
                                }
                            },
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                        ) {
                            Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("فتح في Maps")
                        }
                    }
                }
            }
        }

        // Selected Area Card
        if (uiState.mapSelectedZoneId > 0) {
            val z = dataset.zones.firstOrNull { it.id == uiState.mapSelectedZoneId }
            if (z != null) {
                val directPhotos = dataset.zonePhotos[z.id].orEmpty()
                val relatedGal = remember(dataset, z.id) { dataset.relatedInterGalleries(z.id).firstOrNull() }
                val photoAlbum = when {
                    directPhotos.isNotEmpty() -> z.id.toString() to directPhotos.size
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
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "المنطقة ${z.id} — ${z.nameAr}",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                            )
                            Text(
                                text = z.summaryAr,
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
                                    .testTag("map_zone_photos_btn")
                            ) {
                                Icon(Icons.Default.PhotoLibrary, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("الصور (${photoAlbum.second})")
                            }
                        }
                        Button(
                            onClick = { onOpenZoneModal(z.id) },
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                        ) {
                            Text("البطاقة")
                        }
                    }
                }
            }
        }
    }

    if (manualCalDialogOpen && pendingCalWorld != null) {
        ManualCalPointDialog(
            onDismiss = { manualCalDialogOpen = false },
            onSave = { lat, lon ->
                val pt = pendingCalWorld!!
                onAddCalPoint(pt.first, pt.second, lat, lon)
                pendingCalWorld = null
                manualCalDialogOpen = false
            }
        )
    }
}

@Composable
private fun MapToolBtn(
    label: String,
    active: Boolean,
    tag: String,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = if (active) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
        border = BorderStroke(1.dp, if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline),
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .heightIn(min = 38.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .testTag(tag)
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = if (active) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@Composable
private fun ManualCalPointDialog(
    onDismiss: () -> Unit,
    onSave: (Double, Double) -> Unit
) {
    var input by remember { mutableStateOf("") }
    var err by remember { mutableStateOf<String?>(null) }

    fun normalizeDigits(s: String): String {
        val arabicDigits = "٠١٢٣٤٥٦٧٨٩"
        val sb = StringBuilder()
        for (ch in s) {
            val idx = arabicDigits.indexOf(ch)
            when {
                idx >= 0 -> sb.append('0' + idx)
                ch == '،' || ch == '؛' -> sb.append(',')
                else -> sb.append(ch)
            }
        }
        return sb.toString()
    }

    var dialogToolbar by remember { mutableStateOf<TextToolbar?>(null) }
    var dialogFocusManager by remember { mutableStateOf<FocusManager?>(null) }
    fun cleanup() {
        dialogToolbar?.hide()
        dialogFocusManager?.clearFocus(force = true)
    }

    AlertDialog(
        onDismissRequest = {
            cleanup()
            onDismiss()
        },
        title = { Text("إدخال إحداثيات المعايرة", style = MaterialTheme.typography.titleMedium) },
        text = {
            ProvideSafeTextToolbar(
                onToolbarReady = { tb, fm ->
                    dialogToolbar = tb
                    dialogFocusManager = fm
                }
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "أدخل خط العرض وخط الطول مفصولين بفاصلة أو مسافة (مثال: 25.123456, 55.123456)",
                        style = MaterialTheme.typography.bodySmall
                    )
                    OutlinedTextField(
                        value = input,
                        onValueChange = { input = it; err = null },
                        label = { Text("Lat, Lon") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (err != null) Text(err!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            Button(onClick = {
                val norm = normalizeDigits(input).trim()
                val parts = norm.split(Regex("[,\\s]+")).filter { it.isNotEmpty() }
                val lat = parts.getOrNull(0)?.toDoubleOrNull()
                val lon = parts.getOrNull(1)?.toDoubleOrNull()
                if (lat == null || lon == null || lat !in -90.0..90.0 || lon !in -180.0..180.0) {
                    err = "صيغة غير صحيحة — أدخل رقمين: خط العرض ثم خط الطول"
                } else {
                    cleanup()
                    onSave(lat, lon)
                }
            }) { Text("إضافة / Add") }
        },
        dismissButton = {
            TextButton(onClick = {
                cleanup()
                onDismiss()
            }) { Text("إلغاء") }
        }
    )
}
