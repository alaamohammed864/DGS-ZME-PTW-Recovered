package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalTextToolbar
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import com.example.data.*
import com.example.ui.components.*
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.PtwOkGreen

@Composable
fun AreaGuideScreen(
    dataset: PlantDataset,
    equipmentRows: List<EquipmentRecord>,
    englishOf: (String) -> String?,
    onOpenZone: (Int) -> Unit,
    onOpenInterZone: (String) -> Unit,
    onOpenPhoto: (albumId: String, index: Int) -> Unit
) {
    var query by remember { mutableStateOf("") }
    var selectedType by remember { mutableStateOf<String?>(null) }

    val eqCountByZone = remember(equipmentRows) {
        equipmentRows.filter { !it.isDeleted }.groupingBy { it.areaId }.eachCount()
    }

    val filteredZones = remember(dataset.zones, query, selectedType) {
        val q = query.trim()
        dataset.zones.filter { z ->
            val typeMatch = selectedType == null || z.type == selectedType
            val qMatch = q.isEmpty() || z.id.toString() == q || z.nameAr.contains(q, true) || z.summaryAr.contains(q, true)
            typeMatch && qMatch
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            SearchBarField(
                query = query,
                onQueryChange = { query = it },
                placeholder = "ابحث عن منطقة بالرقم أو الاسم أو الوظيفة...",
                testTag = "guide_search_input"
            )
        }
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                FilterChip(
                    selected = selectedType == null,
                    onClick = { selectedType = null },
                    label = { Text("الكل (${dataset.zones.size})") },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                )
                dataset.types.values.forEach { t ->
                    FilterChip(
                        selected = selectedType == t.code,
                        onClick = { selectedType = if (selectedType == t.code) null else t.code },
                        leadingIcon = {
                            Box(
                                modifier = Modifier
                                    .size(10.dp)
                                    .clip(CircleShape)
                                    .background(t.color)
                            )
                        },
                        label = { Text(t.labelAr) },
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                    )
                }
            }
        }

        // Inter-Zone Photo Galleries
        if (dataset.interZoneGalleries.isNotEmpty() && query.isBlank() && selectedType == null) {
            item {
                Text(
                    text = "معارض الترابط بين المناطق / Inter-Area Galleries",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.primary
                )
            }
            items(dataset.interZoneGalleries.values.toList(), key = { it.key }) { gal ->
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onOpenInterZone(gal.key) }
                        .testTag("inter_gallery_${gal.key}"),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f))
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(Icons.Default.PhotoLibrary, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Column(modifier = Modifier.weight(1f)) {
                                Text(gal.titleAr, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold))
                                Text(gal.relationAr, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Surface(shape = RoundedCornerShape(8.dp), color = MaterialTheme.colorScheme.primaryContainer) {
                                Text(
                                    "${gal.photos.size} صور",
                                    style = MaterialTheme.typography.labelSmall,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }
                        if (gal.photos.isNotEmpty()) {
                            GuidePhotoStrip(
                                photos = gal.photos,
                                albumId = gal.key,
                                onOpenPhoto = onOpenPhoto
                            )
                        }
                    }
                }
            }
        }

        items(filteredZones, key = { it.id }) { zone ->
            val tInfo = dataset.types[zone.type]
            val zColor = dataset.zoneColor(zone.id)
            val zTextColor = if (isDarkColor(zColor)) Color.White else Color(0xFF111111)
            val photos = dataset.zonePhotos[zone.id].orEmpty()
            val relatedGalleries = remember(dataset, zone.id) { dataset.relatedInterGalleries(zone.id) }
            val eqCount = eqCountByZone[zone.id] ?: 0
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onOpenZone(zone.id) }
                    .testTag("guide_zone_card_${zone.id}"),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(42.dp)
                                .clip(CircleShape)
                                .background(zColor)
                                .border(1.5.dp, Color(0xFF111111), CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "${zone.id}",
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontWeight = FontWeight.Bold
                                ),
                                color = zTextColor
                            )
                        }
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            BiText(
                                ar = zone.nameAr,
                                en = englishOf(zone.nameAr),
                                arStyle = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                            )
                            BiText(
                                ar = zone.summaryAr,
                                en = englishOf(zone.summaryAr),
                                arStyle = MaterialTheme.typography.bodySmall,
                                arColor = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 4.dp)) {
                                if (tInfo != null) {
                                    Text(tInfo.labelAr, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                }
                                Text("•  $eqCount معدة", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                if (photos.isNotEmpty()) {
                                    Text("•  ${photos.size} صور", style = MaterialTheme.typography.labelSmall, color = PtwOkGreen)
                                } else if (relatedGalleries.isNotEmpty()) {
                                    Text("•  صور ربط (${relatedGalleries.sumOf { it.photos.size }})", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                } else {
                                    Text("•  بلا صور ميدانية", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }

                    if (photos.isNotEmpty()) {
                        GuidePhotoStrip(
                            photos = photos,
                            albumId = zone.id.toString(),
                            onOpenPhoto = onOpenPhoto
                        )
                    } else if (relatedGalleries.isNotEmpty()) {
                        val firstGal = relatedGalleries.first()
                        GuidePhotoStrip(
                            photos = firstGal.photos,
                            albumId = firstGal.key,
                            onOpenPhoto = onOpenPhoto
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun GuidePhotoStrip(
    photos: List<PhotoItem>,
    albumId: String,
    onOpenPhoto: (albumId: String, index: Int) -> Unit
) {
    val maxThumbs = 4
    val shown = photos.take(maxThumbs)
    val extra = photos.size - shown.size
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        shown.forEachIndexed { idx, photo ->
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(56.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(8.dp))
                    .clickable { onOpenPhoto(albumId, idx) }
                    .testTag("guide_thumb_${albumId}_$idx")
            ) {
                AssetPhotoImage(
                    assetPath = "photos/thumb/${photo.file}.webp",
                    contentDescription = photo.captionAr.ifEmpty { "صورة ${idx + 1}" },
                    modifier = Modifier.fillMaxSize()
                )
                if (idx == shown.lastIndex && extra > 0) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black.copy(alpha = 0.56f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "+$extra",
                            style = MaterialTheme.typography.labelLarge.copy(
                                fontFamily = JetBrainsMonoFontFamily,
                                fontWeight = FontWeight.Bold
                            ),
                            color = Color.White
                        )
                    }
                }
            }
        }
        repeat(maxThumbs - shown.size) {
            Spacer(modifier = Modifier.weight(1f))
        }
    }
}

@Composable
fun EquipmentSearchScreen(
    dataset: PlantDataset,
    equipmentRows: List<EquipmentRecord>,
    onJumpMap: (zoneId: Int, eqIndex: Int) -> Unit,
    onOpenZone: (zoneId: Int, eqIndex: Int) -> Unit,
    onOpenPhoto: (albumId: String, index: Int) -> Unit
) {
    var query by remember { mutableStateOf("") }
    var filterArea by remember { mutableStateOf<Int?>(null) }

    val activeRows = remember(equipmentRows, query, filterArea) {
        val q = query.trim()
        equipmentRows.filter { r ->
            !r.isDeleted &&
                (filterArea == null || r.areaId == filterArea) &&
                (q.isEmpty() || r.pos.contains(q, true) || r.tag.contains(q, true) || r.desc.contains(q, true) || r.areaId.toString() == q)
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surface)
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            SearchBarField(
                query = query,
                onQueryChange = { query = it },
                placeholder = "ابحث بـ POS أو Tag أو الوصف (${equipmentRows.count { !it.isDeleted }} معدة)...",
                testTag = "eq_search_input"
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                FilterChip(
                    selected = filterArea == null,
                    onClick = { filterArea = null },
                    label = { Text("كل المناطق (${equipmentRows.count { !it.isDeleted }})") },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                )
                dataset.zones.forEach { z ->
                    FilterChip(
                        selected = filterArea == z.id,
                        onClick = { filterArea = if (filterArea == z.id) null else z.id },
                        label = { Text("م ${z.id}") },
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                    )
                }
            }
        }
        HorizontalDivider()

        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(activeRows, key = { if (it.isAdded) "add_${it.addedIdx}" else "orig_${it.index}" }) { eq ->
                val zoneName = dataset.zones.getOrNull(eq.areaId - 1)?.nameAr ?: ""
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Surface(shape = RoundedCornerShape(6.dp), color = MaterialTheme.colorScheme.primaryContainer) {
                                Text(
                                    text = "POS ${eq.pos}",
                                    style = MaterialTheme.typography.labelLarge.copy(
                                        fontFamily = JetBrainsMonoFontFamily,
                                        fontWeight = FontWeight.Bold
                                    ),
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                            Text(
                                text = eq.tag,
                                style = MaterialTheme.typography.titleSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                modifier = Modifier.weight(1f)
                            )
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = if (eq.hasModel) PtwOkGreen.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surfaceVariant
                            ) {
                                Text(
                                    text = if (eq.hasModel) "مجسّمة 3D" else "سجل فقط",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (eq.hasModel) PtwOkGreen else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                                )
                            }
                        }
                        Text(eq.desc, style = MaterialTheme.typography.bodyMedium)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "المنطقة ${eq.areaId} — $zoneName",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f)
                            )
                            val directPhotos = dataset.zonePhotos[eq.areaId].orEmpty()
                            val relatedGal = remember(dataset, eq.areaId) { dataset.relatedInterGalleries(eq.areaId).firstOrNull() }
                            val photoAlbum = when {
                                directPhotos.isNotEmpty() -> eq.areaId.toString() to directPhotos.size
                                relatedGal != null && relatedGal.photos.isNotEmpty() -> relatedGal.key to relatedGal.photos.size
                                else -> null
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                if (photoAlbum != null) {
                                    TextButton(
                                        onClick = { onOpenPhoto(photoAlbum.first, 0) },
                                        modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                                    ) { Text("الصور (${photoAlbum.second})") }
                                }
                                TextButton(
                                    onClick = { onOpenZone(eq.areaId, eq.index) },
                                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                                ) { Text("البطاقة") }
                                OutlinedButton(
                                    onClick = { onJumpMap(eq.areaId, eq.index) },
                                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                                ) { Text("الخريطة") }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun EquipmentRegisterScreen(
    dataset: PlantDataset,
    equipmentRows: List<EquipmentRecord>,
    activeModels3d: List<Model3DItem>,
    logs: List<RegisterChangeLog>,
    isDuplicatePos: (String, Int, Int) -> Boolean,
    onAdd: (String, String, String, Int, String) -> Unit,
    onEdit: (EquipmentRecord, String, String, String, Int, String) -> Unit,
    onToggleDelete: (EquipmentRecord, String) -> Unit,
    onUpdateModelDims: (eqIndex: Int, pos: String, oldA: Float, oldB: Float, a: Float, b: Float, rotDeg: Float, reason: String) -> Unit,
    onRestoreBaseline: (String) -> Unit,
    onImportRows: (List<List<String>>, String) -> Unit,
    onShowMessage: (String) -> Unit
) {
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val textToolbar = LocalTextToolbar.current
    var query by remember { mutableStateOf("") }
    var addDialogOpen by remember { mutableStateOf(false) }
    var editingRecord by remember { mutableStateOf<EquipmentRecord?>(null) }
    var deletingRecord by remember { mutableStateOf<EquipmentRecord?>(null) }
    var modelEditTarget by remember { mutableStateOf<Pair<EquipmentRecord, Model3DItem>?>(null) }
    var restoreDialogOpen by remember { mutableStateOf(false) }
    var pendingImportRows by remember { mutableStateOf<List<List<String>>?>(null) }

    val anyDialogOpen = addDialogOpen || editingRecord != null || deletingRecord != null ||
        modelEditTarget != null || restoreDialogOpen || pendingImportRows != null
    LaunchedEffect(anyDialogOpen) {
        if (anyDialogOpen) {
            textToolbar.hide()
            focusManager.clearFocus(force = true)
        }
    }

    val csvExportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/csv")
    ) { uri: Uri? ->
        if (uri != null) {
            runCatching {
                val bytes = PlantExportHelper.buildRegisterCsv(equipmentRows, logs)
                context.contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
                onShowMessage("تم تصدير سجل المعدات (CSV)")
            }.onFailure { onShowMessage("فشل التصدير: ${it.message}") }
        }
    }

    val xlsxExportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")
    ) { uri: Uri? ->
        if (uri != null) {
            runCatching {
                val bytes = PlantExportHelper.buildRegisterXlsx(equipmentRows, logs)
                context.contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
                onShowMessage("تم تصدير سجل المعدات (XLSX)")
            }.onFailure { onShowMessage("فشل التصدير: ${it.message}") }
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            runCatching {
                val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: byteArrayOf()
                val rows = if (bytes.size >= 2 && bytes[0] == 0x50.toByte() && bytes[1] == 0x4B.toByte()) {
                    PlantExportHelper.parseXlsx(bytes)
                } else {
                    PlantExportHelper.parseCsv(bytes.toString(Charsets.UTF_8))
                }
                if (rows.size < 2) onShowMessage("الملف فارغ أو غير صالح")
                else pendingImportRows = rows
            }.onFailure { onShowMessage("تعذّرت قراءة الملف: ${it.message}") }
        }
    }

    val filtered = remember(equipmentRows, query) {
        val q = query.trim()
        if (q.isEmpty()) equipmentRows else equipmentRows.filter {
            it.pos.contains(q, true) || it.tag.contains(q, true) || it.desc.contains(q, true) || it.areaId.toString() == q
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "سجل المعدات والتعديلات (${equipmentRows.count { !it.isDeleted }} نشط / ${equipmentRows.size} إجمالي)",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                    )
                    Text(
                        "كل تعديل أو إضافة أو حذف يتطلب ذكر السبب ويُحفظ محلياً في سجل التغييرات.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = { addDialogOpen = true },
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("reg_add_btn")
                        ) {
                            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("إضافة معدة")
                        }
                        OutlinedButton(
                            onClick = { csvExportLauncher.launch("PTW_Equipment_Register.csv") },
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                        ) { Text("تصدير CSV") }
                        OutlinedButton(
                            onClick = { xlsxExportLauncher.launch("PTW_Equipment_Register.xlsx") },
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                        ) { Text("تصدير Excel") }
                        OutlinedButton(
                            onClick = { importLauncher.launch(arrayOf("*/*")) },
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                        ) { Text("استيراد CSV/XLSX") }
                        OutlinedButton(
                            onClick = { restoreDialogOpen = true },
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                        ) { Text("استعادة الأصل") }
                    }
                    SearchBarField(
                        query = query,
                        onQueryChange = { query = it },
                        placeholder = "تصفية السجل...",
                        testTag = "reg_search_input"
                    )
                }
            }
        }

        // Change log collapsible card
        item {
            CollapsibleInfoCard(
                titleAr = "سجل التغييرات (${logs.size})",
                titleEn = "Audit Change Log",
                initiallyExpanded = false
            ) {
                if (logs.isEmpty()) {
                    Text("لا توجد تعديلات مسجلة بعد.", style = MaterialTheme.typography.bodySmall)
                } else {
                    logs.take(50).forEach { log ->
                        Column(modifier = Modifier.padding(vertical = 4.dp)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(log.action, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                                Text("POS ${log.pos}", style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMonoFontFamily))
                                Text(log.timestamp, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Text("${log.detail} — السبب: ${log.reason}", style = MaterialTheme.typography.bodySmall)
                            HorizontalDivider(modifier = Modifier.padding(top = 4.dp))
                        }
                    }
                }
            }
        }

        items(filtered, key = { if (it.isAdded) "add_${it.addedIdx}" else "orig_${it.index}" }) { eq ->
            val model = remember(eq.index, activeModels3d) {
                if (eq.index >= 0) activeModels3d.firstOrNull { it.eqIndex == eq.index } else null
            }
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = if (eq.isDeleted) MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.25f) else MaterialTheme.colorScheme.surface
                ),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = eq.pos,
                            style = MaterialTheme.typography.labelLarge.copy(
                                fontFamily = JetBrainsMonoFontFamily,
                                fontWeight = FontWeight.Bold,
                                textDecoration = if (eq.isDeleted) TextDecoration.LineThrough else TextDecoration.None
                            ),
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = eq.tag,
                            style = MaterialTheme.typography.titleSmall.copy(
                                fontFamily = JetBrainsMonoFontFamily,
                                textDecoration = if (eq.isDeleted) TextDecoration.LineThrough else TextDecoration.None
                            ),
                            modifier = Modifier.weight(1f)
                        )
                        val badgeText = when {
                            eq.isDeleted -> "ملغاة"
                            eq.isAdded -> "مضافة"
                            eq.isModified -> "معدّلة"
                            else -> "أصلية"
                        }
                        Text(badgeText, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.secondary)
                    }
                    Text("${eq.desc}  •  منطقة ${eq.areaId}", style = MaterialTheme.typography.bodySmall)
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = { editingRecord = eq },
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                        ) { Text("تعديل") }
                        if (model != null) {
                            OutlinedButton(
                                onClick = { modelEditTarget = eq to model },
                                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                            ) { Text("أبعاد 3D") }
                        }
                        OutlinedButton(
                            onClick = { deletingRecord = eq },
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                        ) { Text(if (eq.isDeleted) "استرجاع" else "حذف") }
                    }
                }
            }
        }
    }

    if (addDialogOpen) {
        EditEquipmentDialog(
            initialRecord = null,
            zones = dataset.zones,
            isDuplicatePos = { p -> isDuplicatePos(p, -1, -1) },
            onDismiss = { addDialogOpen = false },
            onSave = { p, t, d, a, r ->
                onAdd(p, t, d, a, r)
                addDialogOpen = false
            }
        )
    }

    editingRecord?.let { rec ->
        EditEquipmentDialog(
            initialRecord = rec,
            zones = dataset.zones,
            isDuplicatePos = { p -> isDuplicatePos(p, if (rec.isAdded) -1 else rec.index, if (rec.isAdded) rec.addedIdx else -1) },
            onDismiss = { editingRecord = null },
            onSave = { p, t, d, a, r ->
                onEdit(rec, p, t, d, a, r)
                editingRecord = null
            }
        )
    }

    deletingRecord?.let { rec ->
        ReasonPromptDialog(
            title = if (rec.isDeleted) "استرجاع المعدة ${rec.pos}" else "حذف المعدة ${rec.pos}",
            subtitle = "${rec.tag} — ${rec.desc}",
            confirmLabel = if (rec.isDeleted) "استرجاع" else "تأكيد الحذف",
            onDismiss = { deletingRecord = null },
            onConfirm = { r ->
                onToggleDelete(rec, r)
                deletingRecord = null
            }
        )
    }

    modelEditTarget?.let { (rec, m) ->
        EditModelDimsDialog(
            pos = rec.pos,
            model = m,
            onDismiss = { modelEditTarget = null },
            onSave = { a, b, rotDeg, r ->
                onUpdateModelDims(rec.index, rec.pos, m.a, m.b, a, b, rotDeg, r)
                modelEditTarget = null
            }
        )
    }

    if (restoreDialogOpen) {
        ReasonPromptDialog(
            title = "استعادة السجل الأصلي",
            subtitle = "سيتم إلغاء جميع الإضافات والتعديلات وإرجاع السجل الافتراضي.",
            confirmLabel = "استعادة",
            onDismiss = { restoreDialogOpen = false },
            onConfirm = { r ->
                onRestoreBaseline(r)
                restoreDialogOpen = false
            }
        )
    }

    pendingImportRows?.let { rows ->
        ReasonPromptDialog(
            title = "استيراد بيانات المعدات",
            subtitle = "تمت قراءة ${rows.size - 1} صف. أدخل سبب الاستيراد لتطبيق التحديثات.",
            confirmLabel = "تطبيق الاستيراد",
            onDismiss = { pendingImportRows = null },
            onConfirm = { r ->
                onImportRows(rows, r)
                pendingImportRows = null
            }
        )
    }
}
