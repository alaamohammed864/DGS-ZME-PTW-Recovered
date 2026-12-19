package com.example.ui.components

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.ViewInAr
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.ZoomOutMap
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.*
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.viewmodel.LightboxState
import kotlin.math.abs

@Composable
fun ZoneDetailModal(
    zoneId: Int,
    selectedEqIndex: Int?,
    dataset: PlantDataset,
    equipmentRows: List<EquipmentRecord>,
    englishOf: (String) -> String?,
    onDismiss: () -> Unit,
    onOpenPhoto: (albumId: String, index: Int) -> Unit,
    onFocusMap: (zoneId: Int, eqIndex: Int) -> Unit,
    onFocus3D: (zoneId: Int, eqIndex: Int?) -> Unit
) {
    val zone = dataset.zones.firstOrNull { it.id == zoneId } ?: return
    val typeInfo = dataset.types[zone.type]
    val photos = dataset.zonePhotos[zoneId].orEmpty()
    val relatedGalleries = remember(dataset, zoneId) { dataset.relatedInterGalleries(zoneId) }
    val survey = dataset.zoneSurvey[zoneId].orEmpty()
    val desc = dataset.zoneDesc[zoneId]
    val eqs = remember(equipmentRows, zoneId) {
        equipmentRows.filter { !it.isDeleted && it.areaId == zoneId }
    }
    val precautions = dataset.checklists[zone.type].orEmpty()
    val areaRefs = dataset.areaRef[zoneId].orEmpty()
    val hazardNote = dataset.hazards[zoneId]
    val context = LocalContext.current

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.56f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss
            )
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 10.dp, vertical = 14.dp)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxSize()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {}
                ),
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.background,
            tonalElevation = 4.dp
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surface)
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    val zoneBadgeColor = dataset.zoneColor(zoneId)
                    val zoneBadgeTextColor = if (isDarkColor(zoneBadgeColor)) Color.White else Color(0xFF111111)
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(zoneBadgeColor)
                            .border(1.5.dp, Color(0xFF111111), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "${zone.id}",
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontFamily = JetBrainsMonoFontFamily,
                                fontWeight = FontWeight.Bold
                            ),
                            color = zoneBadgeTextColor
                        )
                    }
                    BiText(
                        ar = "المنطقة ${zone.id} — ${zone.nameAr}",
                        en = englishOf("المنطقة ${zone.id} — ${zone.nameAr}"),
                        arStyle = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(
                        onClick = {
                            runCatching {
                                val file = com.example.core.safety.PermitPdfGenerator.generateZoneReport(context, dataset, zone, eqs)
                                com.example.core.safety.PermitPdfGenerator.sharePdf(context, file, "Zone ${zone.id} Safety Report")
                            }
                        },
                        modifier = Modifier.testTag("zone_modal_pdf")
                    ) {
                        Icon(Icons.Default.PictureAsPdf, contentDescription = "تصدير تقرير PDF / Export PDF")
                    }
                    IconButton(
                        onClick = {
                            val deepLink = "dgszme://zone/$zoneId"
                            val shareText = buildString {
                                append("المنطقة ${zone.id} — ${zone.nameAr}")
                                englishOf("المنطقة ${zone.id} — ${zone.nameAr}")?.let { append("\n$it") }
                                append("\n\n$deepLink")
                            }
                            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_SUBJECT, "DGS ZME PTW — Area ${zone.id}")
                                putExtra(Intent.EXTRA_TEXT, shareText)
                            }
                            context.startActivity(Intent.createChooser(sendIntent, "مشاركة رابط المنطقة / Share zone"))
                        },
                        modifier = Modifier.testTag("zone_modal_share")
                    ) {
                        Icon(Icons.Default.Share, contentDescription = "مشاركة رابط المنطقة / Share zone link")
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.testTag("zone_modal_close")
                    ) {
                        Icon(Icons.Default.Close, contentDescription = "إغلاق / Close")
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                LazyColumn(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentPadding = PaddingValues(14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // Type & quick actions
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (typeInfo != null) {
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = typeInfo.color.copy(alpha = 0.14f),
                                    border = BorderStroke(1.dp, typeInfo.color.copy(alpha = 0.5f))
                                ) {
                                    Text(
                                        text = typeInfo.labelAr,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.weight(1f))
                            OutlinedButton(
                                onClick = { onFocus3D(zoneId, selectedEqIndex) },
                                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                            ) {
                                Icon(Icons.Default.ViewInAr, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("3D")
                            }
                            Button(
                                onClick = { onFocusMap(zoneId, selectedEqIndex ?: -1) },
                                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                            ) {
                                Icon(Icons.Default.Map, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("الخريطة")
                            }
                        }
                    }

                    if (!hazardNote.isNullOrBlank()) {
                        item {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.errorContainer,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.error)
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(Icons.Default.Warning, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                                    Text(
                                        text = hazardNote,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onErrorContainer
                                    )
                                }
                            }
                        }
                    }

                    // Summary
                    item {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            BiText(
                                ar = zone.summaryAr,
                                en = englishOf(zone.summaryAr),
                                arStyle = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }

                    // Zone Photos Grid (placed prominently before long text sections)
                    item {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(Icons.Default.PhotoLibrary, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                    Text(
                                        text = "صور المنطقة الميدانية (${photos.size})",
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                        modifier = Modifier.weight(1f)
                                    )
                                    if (photos.isNotEmpty()) {
                                        TextButton(
                                            onClick = { onOpenPhoto(zoneId.toString(), 0) },
                                            modifier = Modifier
                                                .defaultMinSize(minHeight = 48.dp)
                                                .testTag("zone_open_all_photos_$zoneId")
                                        ) {
                                            Text("عرض الكل")
                                        }
                                    }
                                }
                                if (photos.isEmpty()) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
                                            .padding(10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Icon(
                                            Icons.Default.Info,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Text(
                                            text = "لا توجد صور ميدانية مخصصة لهذه المنطقة في المسح الميداني (المناطق غير المصورة: 2، 15، 25، 28، 29).",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                } else {
                                    val rows = photos.chunked(3)
                                    rows.forEachIndexed { rIdx, chunk ->
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            chunk.forEachIndexed { cIdx, photo ->
                                                val pIdx = rIdx * 3 + cIdx
                                                Box(
                                                    modifier = Modifier
                                                        .weight(1f)
                                                        .aspectRatio(1.25f)
                                                        .clip(RoundedCornerShape(8.dp))
                                                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(8.dp))
                                                        .clickable { onOpenPhoto(zoneId.toString(), pIdx) }
                                                        .testTag("zone_photo_${zoneId}_$pIdx")
                                                ) {
                                                    AssetPhotoImage(
                                                        assetPath = "photos/thumb/${photo.file}.webp",
                                                        contentDescription = photo.captionAr.ifEmpty { "صورة ${pIdx + 1}" },
                                                        contentScale = ContentScale.Crop,
                                                        modifier = Modifier.fillMaxSize()
                                                    )
                                                    Surface(
                                                        color = Color.Black.copy(alpha = 0.62f),
                                                        shape = RoundedCornerShape(bottomEnd = 6.dp),
                                                        modifier = Modifier.align(Alignment.TopStart)
                                                    ) {
                                                        Text(
                                                            text = "${pIdx + 1}",
                                                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                                            color = Color.White,
                                                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                                                        )
                                                    }
                                                }
                                            }
                                            repeat(3 - chunk.size) {
                                                Spacer(modifier = Modifier.weight(1f))
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Related Inter-Zone Galleries linked to this zone
                    if (relatedGalleries.isNotEmpty()) {
                        item {
                            Card(
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f))
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    relatedGalleries.forEach { gal ->
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Icon(Icons.Default.PhotoLibrary, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = "صور الترابط المشتركة: ${gal.titleAr}",
                                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold)
                                                )
                                                Text(
                                                    text = "${gal.relationAr} (${gal.photos.size} صور)",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                            TextButton(
                                                onClick = { onOpenPhoto(gal.key, 0) },
                                                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                                            ) {
                                                Text("فتح")
                                            }
                                        }
                                        val previewPhotos = gal.photos.take(3)
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            previewPhotos.forEachIndexed { idx, p ->
                                                Box(
                                                    modifier = Modifier
                                                        .weight(1f)
                                                        .aspectRatio(1.33f)
                                                        .clip(RoundedCornerShape(8.dp))
                                                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(8.dp))
                                                        .clickable { onOpenPhoto(gal.key, idx) }
                                                ) {
                                                    AssetPhotoImage(
                                                        assetPath = "photos/thumb/${p.file}.webp",
                                                        contentDescription = p.captionAr.ifEmpty { gal.titleAr },
                                                        contentScale = ContentScale.Crop,
                                                        modifier = Modifier.fillMaxSize()
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Area 1 ordered building survey
                    if (survey.isNotEmpty()) {
                        item {
                            CollapsibleInfoCard(
                                titleAr = "ترتيب المباني والمنشآت (${survey.size})",
                                titleEn = "Facility Layout Order",
                                initiallyExpanded = true
                            ) {
                                survey.forEachIndexed { idx, s ->
                                    Row(
                                        modifier = Modifier.padding(vertical = 3.dp),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Text(
                                            text = "${idx + 1}.",
                                            style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMonoFontFamily),
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                        BiText(ar = s, en = englishOf(s), modifier = Modifier.weight(1f))
                                    }
                                }
                            }
                        }
                    }

                    // Detailed Description
                    if (!desc.isNullOrBlank()) {
                        item {
                            CollapsibleInfoCard(
                                titleAr = "الوصف الميداني التفصيلي",
                                titleEn = "Field Observation Description",
                                initiallyExpanded = true
                            ) {
                                BiText(ar = desc, en = englishOf(desc))
                            }
                        }
                    }

                    // Equipment list
                    item {
                        CollapsibleInfoCard(
                            titleAr = "المعدات المسجلة (${eqs.size})",
                            titleEn = "Registered Equipment",
                            initiallyExpanded = true
                        ) {
                            if (eqs.isEmpty()) {
                                Text(
                                    "لا توجد معدات مرقمة في سجل المنطقة.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            } else {
                                val modeledCount = eqs.count { it.hasModel }
                                Text(
                                    text = "إجمالي: ${eqs.size} · مجسّمة: $modeledCount · غير مجسّمة: ${eqs.size - modeledCount}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(bottom = 8.dp)
                                )
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    eqs.forEach { eq ->
                                        val isHi = selectedEqIndex != null && eq.index == selectedEqIndex
                                        Surface(
                                            shape = RoundedCornerShape(10.dp),
                                            color = if (isHi) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                                            border = BorderStroke(
                                                if (isHi) 1.5.dp else 1.dp,
                                                if (isHi) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                                            ),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clickable {
                                                    if (eq.index >= 0) onFocusMap(zoneId, eq.index)
                                                }
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(10.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                                            ) {
                                                Surface(
                                                    shape = RoundedCornerShape(6.dp),
                                                    color = MaterialTheme.colorScheme.secondaryContainer
                                                ) {
                                                    Text(
                                                        text = eq.pos,
                                                        style = MaterialTheme.typography.labelMedium.copy(
                                                            fontFamily = JetBrainsMonoFontFamily,
                                                            fontWeight = FontWeight.Bold
                                                        ),
                                                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                                    )
                                                }
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(
                                                        text = eq.tag,
                                                        style = MaterialTheme.typography.labelLarge.copy(fontFamily = JetBrainsMonoFontFamily),
                                                        color = MaterialTheme.colorScheme.onSurface
                                                    )
                                                    Text(
                                                        text = eq.desc,
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                }
                                                Icon(
                                                    Icons.Default.LocationOn,
                                                    contentDescription = "تحديد على الخريطة",
                                                    tint = MaterialTheme.colorScheme.primary
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Precautions
                    if (precautions.isNotEmpty()) {
                        item {
                            CollapsibleInfoCard(
                                titleAr = "اشتراطات تصريح العمل (${precautions.size})",
                                titleEn = "PTW Safety Precautions",
                                initiallyExpanded = false
                            ) {
                                precautions.forEach { item ->
                                    Row(
                                        modifier = Modifier.padding(vertical = 3.dp),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text("•", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                                        BiText(ar = item, en = englishOf(item), modifier = Modifier.weight(1f))
                                    }
                                }
                            }
                        }
                    }

                    // Risk Assessment & Controls (OSHA/NEBOSH 5 steps + Area Notes + References)
                    item {
                        CollapsibleInfoCard(
                            titleAr = "تقييم المخاطر والضوابط (OSHA / NEBOSH)",
                            titleEn = "5-Step Risk Assessment & Controls",
                            initiallyExpanded = false
                        ) {
                            if (areaRefs.isNotEmpty()) {
                                Text(
                                    "ملاحظات المنطقة الهندسية:",
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(bottom = 4.dp)
                                )
                                areaRefs.forEach { note ->
                                    Text("• $note", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(bottom = 2.dp))
                                }
                                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                            }
                            dataset.riskSteps.forEach { step ->
                                Text(
                                    step.title,
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    step.text,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(bottom = 6.dp)
                                )
                            }
                            if (dataset.riskReferences.isNotEmpty()) {
                                HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp))
                                Text(
                                    "مراجع معيارية:",
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold)
                                )
                                dataset.riskReferences.forEach { ref ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .defaultMinSize(minHeight = 48.dp)
                                            .clickable {
                                                runCatching {
                                                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(ref.url)))
                                                }
                                            }
                                            .padding(vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = ref.title,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Icon(
                                            Icons.AutoMirrored.Filled.OpenInNew,
                                            contentDescription = "فتح الرابط",
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun InterZoneGalleryModal(
    gallery: InterZoneGallery,
    onDismiss: () -> Unit,
    onOpenPhoto: (index: Int) -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.56f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss
            )
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 12.dp, vertical = 18.dp)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxSize()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {}
                ),
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.background,
            tonalElevation = 4.dp
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surface)
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(gallery.titleAr, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
                        Text(gallery.relationAr, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = "إغلاق / Close")
                    }
                }
                HorizontalDivider()
                LazyVerticalGrid(
                    columns = GridCells.Fixed(2),
                    contentPadding = PaddingValues(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    itemsIndexed(gallery.photos) { idx, photo ->
                        Card(
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onOpenPhoto(idx) }
                        ) {
                            Column {
                                AssetPhotoImage(
                                    assetPath = "photos/thumb/${photo.file}.webp",
                                    contentDescription = photo.captionAr.ifEmpty { gallery.titleAr },
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .aspectRatio(1.33f)
                                )
                                if (photo.captionAr.isNotEmpty()) {
                                    Text(
                                        text = photo.captionAr,
                                        style = MaterialTheme.typography.bodySmall,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.padding(8.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun PhotoLightboxOverlay(
    lightbox: LightboxState,
    onIndexChange: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    val current = lightbox.photos.getOrNull(lightbox.index) ?: return
    var scale by remember(lightbox.index) { mutableFloatStateOf(1f) }
    var offsetX by remember(lightbox.index) { mutableFloatStateOf(0f) }
    var offsetY by remember(lightbox.index) { mutableFloatStateOf(0f) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.95f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {}
            )
    ) {
        AssetPhotoImage(
            assetPath = "photos/full/${current.file}.webp",
            contentDescription = current.captionAr.ifEmpty { "صورة كاملة" },
            contentScale = ContentScale.Fit,
            placeholderColor = Color.Transparent,
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(lightbox.index, lightbox.photos.size) {
                    detectTapGestures(
                        onDoubleTap = {
                            if (scale > 1.1f) {
                                scale = 1f
                                offsetX = 0f
                                offsetY = 0f
                            } else {
                                scale = 2.5f
                            }
                        }
                    )
                }
                .pointerInput(lightbox.index, lightbox.photos.size) {
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false)
                        var swipeDx = 0f
                        var didPinch = false
                        do {
                            val event = awaitPointerEvent()
                            val zoomChange = event.calculateZoom()
                            val panChange = event.calculatePan()
                            if (event.changes.size > 1 || abs(zoomChange - 1f) > 0.01f) {
                                didPinch = true
                                val newScale = (scale * zoomChange).coerceIn(1f, 5f)
                                scale = newScale
                                if (newScale > 1f) {
                                    offsetX += panChange.x
                                    offsetY += panChange.y
                                } else {
                                    offsetX = 0f
                                    offsetY = 0f
                                }
                            } else if (scale > 1.05f) {
                                offsetX += panChange.x
                                offsetY += panChange.y
                            } else {
                                swipeDx += panChange.x
                            }
                            event.changes.forEach { if (it.pressed) it.consume() }
                        } while (event.changes.any { it.pressed })

                        if (!didPinch && scale <= 1.05f && lightbox.photos.size > 1) {
                            if (swipeDx > 90f) onIndexChange(lightbox.index - 1)
                            else if (swipeDx < -90f) onIndexChange(lightbox.index + 1)
                        }
                    }
                }
                .graphicsLayer(
                    scaleX = scale,
                    scaleY = scale,
                    translationX = offsetX,
                    translationY = offsetY
                )
        )

        // Top Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color.Black.copy(alpha = 0.62f))
                .statusBarsPadding()
                .padding(horizontal = 12.dp, vertical = 8.dp)
                .align(Alignment.TopCenter),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = lightbox.title,
                    style = MaterialTheme.typography.titleSmall,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${lightbox.index + 1} / ${lightbox.photos.size}  •  ${current.file}",
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                    color = Color.White.copy(alpha = 0.78f)
                )
            }
            if (scale > 1.05f) {
                IconButton(
                    onClick = {
                        scale = 1f
                        offsetX = 0f
                        offsetY = 0f
                    }
                ) {
                    Icon(Icons.Default.ZoomOutMap, contentDescription = "إعادة ضبط التكبير / Reset zoom", tint = Color.White)
                }
            }
            IconButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("lightbox_close")
            ) {
                Icon(Icons.Default.Close, contentDescription = "إغلاق العارض / Close lightbox", tint = Color.White)
            }
        }

        // Prev / Next controls
        if (lightbox.photos.size > 1) {
            IconButton(
                onClick = { onIndexChange(lightbox.index - 1) },
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .padding(start = 6.dp)
                    .background(Color.Black.copy(alpha = 0.52f), CircleShape)
                    .testTag("lightbox_prev")
            ) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "الصورة السابقة / Previous", tint = Color.White)
            }
            IconButton(
                onClick = { onIndexChange(lightbox.index + 1) },
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = 6.dp)
                    .background(Color.Black.copy(alpha = 0.52f), CircleShape)
                    .testTag("lightbox_next")
            ) {
                Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = "الصورة التالية / Next", tint = Color.White)
            }
        }

        // Bottom Caption
        if (current.captionAr.isNotEmpty() || current.captionEn.isNotEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color.Black.copy(alpha = 0.74f))
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 10.dp)
                    .align(Alignment.BottomCenter)
            ) {
                if (current.captionAr.isNotEmpty()) {
                    Text(current.captionAr, style = MaterialTheme.typography.bodyMedium, color = Color.White)
                }
                if (current.captionEn.isNotEmpty()) {
                    Text(
                        current.captionEn,
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.78f)
                    )
                }
            }
        }
    }
}
