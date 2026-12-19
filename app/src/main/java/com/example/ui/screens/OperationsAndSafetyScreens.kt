package com.example.ui.screens

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.data.*
import com.example.ui.components.BiText
import com.example.ui.components.CollapsibleInfoCard
import com.example.ui.components.SearchBarField
import com.example.ui.components.ZoneBadgeChip
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.PtwBadRed
import com.example.ui.theme.PtwOkGreen
import com.example.viewmodel.PtwUiState
import com.example.viewmodel.QuizState

@Composable
fun EngineeringAuditScreen(
    audit: AuditSummary?,
    onOpenZone: (Int) -> Unit
) {
    if (audit == null) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        return
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Text(
                "تدقيق النموذج الهندسي وسجل المعدات / Engineering Model Audit",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
            )
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AuditKpiCard("إجمالي المعدات", "${audit.totalRecords}", Modifier.weight(1f))
                    AuditKpiCard("مرتبطة بـ 3D", "${audit.linkedCount} (${audit.coveragePercent}%)", Modifier.weight(1f), PtwOkGreen)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AuditKpiCard("بلا مجسم", "${audit.missingItems.size}", Modifier.weight(1f), MaterialTheme.colorScheme.primary)
                    AuditKpiCard("وسوم مكررة", "${audit.duplicateTags.size}", Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AuditKpiCard("BY OTHERS", "${audit.byOthersCount}", Modifier.weight(1f))
                    AuditKpiCard("تداخل SAT (0.6 م)", "${audit.overlapCount}", Modifier.weight(1f), if (audit.overlapCount > 0) PtwBadRed else PtwOkGreen)
                }
            }
        }
        item {
            CollapsibleInfoCard(
                titleAr = "مصفوفة المناطق (${audit.areaRows.size})",
                titleEn = "Area Audit Matrix",
                initiallyExpanded = true
            ) {
                audit.areaRows.forEach { row ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                            .clickable { onOpenZone(row.id) }
                            .padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            "${row.id}",
                            style = MaterialTheme.typography.labelLarge.copy(fontFamily = JetBrainsMonoFontFamily),
                            color = MaterialTheme.colorScheme.primary
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(row.nameAr, style = MaterialTheme.typography.bodyMedium)
                            if (row.notes.isNotEmpty()) {
                                Text(row.notes.first(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                            }
                        }
                        Text(
                            "${row.linked}/${row.items}",
                            style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMonoFontFamily)
                        )
                    }
                    HorizontalDivider()
                }
            }
        }
        item {
            CollapsibleInfoCard(
                titleAr = "معدات بلا مجسم ثلاثي الأبعاد (${audit.missingItems.size})",
                titleEn = "Unlinked Equipment",
                initiallyExpanded = false
            ) {
                if (audit.missingItems.isEmpty()) {
                    Text("جميع المعدات مرتبطة بمجسمات.", style = MaterialTheme.typography.bodySmall)
                } else {
                    audit.missingItems.forEach { eq ->
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(eq.pos, style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMonoFontFamily), color = MaterialTheme.colorScheme.primary)
                            Text("${eq.tag} — ${eq.desc} (م ${eq.areaId})", style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        }
        item {
            CollapsibleInfoCard(
                titleAr = "مراجعة الوسوم المكررة (${audit.duplicateTags.size})",
                titleEn = "Duplicate Tag Names",
                initiallyExpanded = false
            ) {
                if (audit.duplicateTags.isEmpty()) {
                    Text("لا توجد وسوم مكررة.", style = MaterialTheme.typography.bodySmall)
                } else {
                    audit.duplicateTags.forEach { (tag, cnt) ->
                        Row(modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(tag, style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFontFamily))
                            Text("×$cnt", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AuditKpiCard(title: String, value: String, modifier: Modifier = Modifier, valueColor: Color = MaterialTheme.colorScheme.onSurface) {
    Card(
        modifier = modifier,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(title, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, style = MaterialTheme.typography.titleMedium.copy(fontFamily = JetBrainsMonoFontFamily, fontWeight = FontWeight.Bold), color = valueColor)
        }
    }
}

@Composable
fun ChecklistsScreen(
    dataset: PlantDataset,
    checkedItems: Set<String>,
    englishOf: (String) -> String?,
    onToggleCheck: (String) -> Unit,
    onOpenZone: (Int) -> Unit
) {
    var selectedPermitType by remember { mutableStateOf(com.example.core.safety.PermitSafetyEngine.PermitType.HOT_WORK) }
    val dynamicItems = remember(selectedPermitType) {
        com.example.core.safety.PermitSafetyEngine.checklistForType(selectedPermitType)
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "قوائم التحقق الديناميكية حسب نوع التصريح / Dynamic Permit Checklists",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        com.example.core.safety.PermitSafetyEngine.PermitType.entries.forEach { pt ->
                            FilterChip(
                                selected = selectedPermitType == pt,
                                onClick = { selectedPermitType = pt },
                                label = { Text(pt.labelAr) },
                                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                            )
                        }
                    }
                    dynamicItems.forEach { ck ->
                        val key = "ptw_${ck.key}"
                        val isDone = checkedItems.contains(key)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp)
                                .clickable { onToggleCheck(key) },
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(checked = isDone, onCheckedChange = { onToggleCheck(key) })
                            Column(modifier = Modifier.weight(1f)) {
                                Text(ck.textAr, style = MaterialTheme.typography.bodySmall)
                                Text(ck.textEn, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        }
        item {
            Text(
                "قوائم التحقق حسب تصنيف المنطقة / Zone Category Checklists",
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
            )
        }
        items(dataset.types.values.toList(), key = { it.code }) { tInfo ->
            val itemsList = dataset.checklists[tInfo.code].orEmpty()
            val zonesOfType = dataset.zones.filter { it.type == tInfo.code }
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(modifier = Modifier.size(14.dp).background(tInfo.color, RoundedCornerShape(4.dp)))
                        BiText(
                            ar = tInfo.labelAr,
                            en = englishOf(tInfo.labelAr),
                            arStyle = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        zonesOfType.forEach { z ->
                            ZoneBadgeChip(
                                zone = z,
                                typeInfo = tInfo,
                                zoneColor = dataset.zoneColor(z.id),
                                onClick = { onOpenZone(z.id) }
                            )
                        }
                    }
                    HorizontalDivider()
                    itemsList.forEachIndexed { idx, txt ->
                        val key = "${tInfo.code}_$idx"
                        val checked = checkedItems.contains(key)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp)
                                .clickable { onToggleCheck(key) }
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(checked = checked, onCheckedChange = { onToggleCheck(key) })
                            BiText(ar = txt, en = englishOf(txt), modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun SafetyEmergencyScreen(
    dataset: PlantDataset,
    emergencyContacts: List<com.example.core.safety.PermitSafetyEngine.EmergencyContact> =
        com.example.core.safety.PermitSafetyEngine.DEFAULT_EMERGENCY_CONTACTS,
    incidentReports: List<com.example.core.safety.PermitSafetyEngine.IncidentReport> = emptyList(),
    onUpdateContact: (id: String, newPhone: String) -> Unit = { _, _ -> },
    onAddIncident: (areaId: Int, typeCode: String, description: String, reporter: String) -> Unit = { _, _, _, _ -> }
) {
    val context = LocalContext.current
    var editingContact by remember { mutableStateOf<com.example.core.safety.PermitSafetyEngine.EmergencyContact?>(null) }
    var editPhoneText by remember { mutableStateOf("") }
    var incZoneText by remember { mutableStateOf("17") }
    var incType by remember { mutableStateOf("FIRE") }
    var incDesc by remember { mutableStateOf("") }
    var incReporter by remember { mutableStateOf("") }

    val evacSteps = listOf(
        "1. أوقف العمل ومصادر الاشتعال والمعدات بأمان فوراً.",
        "2. راقب اتجاه الرياح (كم الرياح F2) وابتعد عن اتجاه انتشار الغاز/الدخان.",
        "3. اسلك أقرب مسار هروب محدد (E3) وتجنّب منطقة المشاعل (Zone 26).",
        "4. توجّه إلى أقرب نقطة تجمع تخطيطية: MP-1 (الإدارة/الاستراحة - منطقة 1) أو MP-2 (البوابة الرئيسية - منطقة 28).",
        "5. بلّغ مشرف السلامة/CCR وتأكّد من تعداد الفريق (Headcount)."
    )
    val planNotes = listOf(
        "عرض مسارات الهروب الخارجية متر واحد على الأقل.",
        "طفايات: مسحوق جاف عجلات 50 كغ وأخرى 12 كغ (A,B,C) بغطاء حماية جوية.",
        "طفايات 12 كغ مسحوق جاف مع 5 كغ CO2 بغطاء حماية جوية في المواضع المحددة.",
        "لافتتا P1 وP2 تُركّبان مع لوحة الإجراءات الإلزامية.",
        "المخطط يخص مسارات الهروب ومعدات السلامة فقط."
    )
    val prePermit = listOf(
        "حدّد أقرب نقطة تجمع ومسار هروب لموقع العمل واذكرهما للفريق.",
        "حدّد أقرب طفاية ونقطة إنذار ودش طوارئ.",
        "راجع اتجاه الرياح السائدة (كم الرياح) لاختيار موضع التجمع.",
        "احترم لافتات التحذير في المنطقة (حرارة المشاعل، كيماويات، جهد عالٍ)."
    )

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.5f)),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.6f))
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "أرقام الطوارئ (قابلة للتعديل / Editable Placeholders)",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.error
                    )
                    Text(
                        "استبدل الأرقام النموذجية بأرقام غرفة التحكم والإطفاء المعتمدة لمحطتك.",
                        style = MaterialTheme.typography.labelSmall
                    )
                    emergencyContacts.forEach { c ->
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(c.roleAr, style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold))
                                Text(
                                    "${c.phone}${if (c.isPlaceholder) " (نموذجي)" else ""}",
                                    style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMonoFontFamily)
                                )
                            }
                            OutlinedButton(
                                onClick = {
                                    editingContact = c
                                    editPhoneText = c.phone
                                },
                                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                            ) { Text("تعديل") }
                            Button(
                                onClick = {
                                    runCatching {
                                        context.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:${c.phone}")))
                                    }
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                            ) { Text("اتصال") }
                        }
                    }
                }
            }
        }
        item {
            CollapsibleInfoCard("خطوات الإخلاء ونقاط التجمع (تخطيطي)", "Evacuation Steps", initiallyExpanded = true) {
                evacSteps.forEach { Text(it, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(vertical = 2.dp)) }
            }
        }
        item {
            Card(border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("بلاغ طوارئ سريع / Quick Incident Report", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold))
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf("FIRE" to "حريق", "GAS" to "تسرب غاز", "H2S" to "H2S", "MEDICAL" to "إسعاف", "SPILL" to "انسكاب").forEach { (code, lbl) ->
                            FilterChip(
                                selected = incType == code,
                                onClick = { incType = code },
                                label = { Text(lbl) },
                                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                            )
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = incZoneText,
                            onValueChange = { incZoneText = it.filter(Char::isDigit).take(2) },
                            label = { Text("المنطقة") },
                            singleLine = true,
                            modifier = Modifier.width(100.dp)
                        )
                        OutlinedTextField(
                            value = incReporter,
                            onValueChange = { incReporter = it },
                            label = { Text("المبلّغ") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    OutlinedTextField(
                        value = incDesc,
                        onValueChange = { incDesc = it },
                        label = { Text("وصف مختصر للحادث / الموقع") },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Button(
                        onClick = {
                            val z = (incZoneText.toIntOrNull() ?: 1).coerceIn(1, 29)
                            val desc = incDesc.trim().ifBlank { "بلاغ طوارئ سريع" }
                            onAddIncident(z, incType, desc, incReporter)
                            val msg = "🚨 بلاغ طوارئ DGS ZME PTW\nالنوع: $incType\nالمنطقة: $z\nالمبلّغ: ${incReporter.ifBlank { "-" }}\nالوصف: $desc"
                            runCatching {
                                context.startActivity(
                                    Intent.createChooser(
                                        Intent(Intent.ACTION_SEND).apply {
                                            type = "text/plain"
                                            putExtra(Intent.EXTRA_SUBJECT, "Emergency Report Zone $z")
                                            putExtra(Intent.EXTRA_TEXT, msg)
                                        },
                                        "مشاركة البلاغ / Share report"
                                    )
                                )
                            }
                            incDesc = ""
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                        modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp).testTag("quick_incident_btn")
                    ) {
                        Text("تسجيل ومشاركة البلاغ السريع")
                    }
                    if (incidentReports.isNotEmpty()) {
                        HorizontalDivider()
                        Text("آخر البلاغات المحلية (${incidentReports.size}):", style = MaterialTheme.typography.labelSmall)
                        incidentReports.take(5).forEach { r ->
                            Text("• [${r.typeCode}] منطقة ${r.areaId}: ${r.description}", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }
        item {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
                Text(
                    text = "مأخوذ من مفتاح مخطط مسارات الهروب ومعدات السلامة (وثيقة معتمدة للإنشاء). الكميات التي لم تظهر بوضوح في الصورة تُترك بلا رقم.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.padding(12.dp)
                )
            }
        }
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Text("رموز السلامة ومعدات الطوارئ (${dataset.safetySigns.size})", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), modifier = Modifier.padding(bottom = 8.dp))
                    dataset.safetySigns.forEach { sign ->
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Surface(shape = RoundedCornerShape(6.dp), color = MaterialTheme.colorScheme.primaryContainer) {
                                Text(
                                    sign.code,
                                    style = MaterialTheme.typography.labelLarge.copy(fontFamily = JetBrainsMonoFontFamily, fontWeight = FontWeight.Bold),
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                            Text(sign.descAr, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                            Text(sign.count, style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMonoFontFamily))
                        }
                        HorizontalDivider()
                    }
                }
            }
        }
        item {
            CollapsibleInfoCard("ملاحظات المخطط", "Escape Plan Notes", initiallyExpanded = true) {
                planNotes.forEach { Text("• $it", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(vertical = 2.dp)) }
            }
        }
        item {
            CollapsibleInfoCard("قبل البدء بأي تصريح", "Pre-Permit Safety Brief", initiallyExpanded = true) {
                prePermit.forEach { Text("• $it", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(vertical = 2.dp)) }
            }
        }
    }

    editingContact?.let { target ->
        AlertDialog(
            onDismissRequest = { editingContact = null },
            title = { Text("تعديل رقم: ${target.roleAr}") },
            text = {
                OutlinedTextField(
                    value = editPhoneText,
                    onValueChange = { editPhoneText = it },
                    label = { Text("رقم الهاتف / الداخلي") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onUpdateContact(target.id, editPhoneText)
                        editingContact = null
                    },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                ) { Text("حفظ") }
            },
            dismissButton = {
                TextButton(onClick = { editingContact = null }, modifier = Modifier.defaultMinSize(minHeight = 48.dp)) { Text("إلغاء") }
            }
        )
    }
}

@Composable
fun PaGaTagsScreen(dataset: PlantDataset) {
    var query by remember { mutableStateOf("") }
    val filtered = remember(dataset.pagaTags, query) {
        val q = query.trim()
        if (q.isEmpty()) dataset.pagaTags else dataset.pagaTags.filter {
            it.tag.contains(q, true) || it.typeAr.contains(q, true) || it.typeEn.contains(q, true)
        }
    }
    val speakers = dataset.pagaTags.count { it.typeEn.contains("Speaker", true) }
    val beacons = dataset.pagaTags.size - speakers

    Column(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.background(MaterialTheme.colorScheme.surface).padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("النداء العام والإنذار PA/GA (${dataset.pagaTags.size} وسم: $speakers مكبر · $beacons منارة)", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold))
            SearchBarField(query = query, onQueryChange = { query = it }, placeholder = "ابحث عن وسم PA/GA...", testTag = "paga_search_input")
        }
        HorizontalDivider()
        LazyColumn(modifier = Modifier.weight(1f), contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            items(filtered, key = { it.tag }) { item ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Row(modifier = Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Icon(
                            if (item.typeEn.contains("Speaker", true)) Icons.Default.Campaign else Icons.Default.NotificationsActive,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Text(item.tag, style = MaterialTheme.typography.labelLarge.copy(fontFamily = JetBrainsMonoFontFamily, fontWeight = FontWeight.Bold), modifier = Modifier.weight(1f))
                        Column(horizontalAlignment = Alignment.End) {
                            Text(item.typeAr, style = MaterialTheme.typography.bodySmall)
                            Text(item.typeEn, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun QuizScreen(
    quizState: QuizState,
    onAnswer: (Int) -> Unit,
    onNext: () -> Unit,
    onRestart: () -> Unit,
    sqState: com.example.viewmodel.SafetyQuizState = com.example.viewmodel.SafetyQuizState(),
    onSelectLevel: (String) -> Unit = {},
    onTraineeNameChange: (String) -> Unit = {},
    onAnswerBank: (Int) -> Unit = {},
    onNextBank: () -> Unit = {}
) {
    val context = LocalContext.current
    val level = sqState.selectedLevel

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            OutlinedTextField(
                value = sqState.traineeName,
                onValueChange = onTraineeNameChange,
                label = { Text("اسم المتدرب للشهادة / Trainee Name") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        }
        item {
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                listOf(
                    "ZONES" to "المناطق (توليد)",
                    "BASIC" to "أساسي",
                    "INTERMEDIATE" to "متوسط",
                    "ADVANCED" to "متقدم"
                ).forEach { (id, lbl) ->
                    FilterChip(
                        selected = level == id,
                        onClick = { onSelectLevel(id) },
                        label = { Text(lbl) },
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("quiz_level_$id")
                    )
                }
            }
        }

        if (level == "ZONES") {
            if (quizState.questions.isEmpty()) {
                item { Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() } }
            } else if (quizState.finished) {
                val (pct, passed) = com.example.core.safety.PermitSafetyEngine.scoreQuizAttempt(quizState.score, quizState.questions.size, 80)
                item {
                    QuizResultCard(
                        score = quizState.score,
                        total = quizState.questions.size,
                        pct = pct,
                        passed = passed,
                        certificate = sqState.latestCertificate,
                        onRestart = onRestart,
                        onExportCertificate = { cert ->
                            runCatching {
                                val f = com.example.core.safety.PermitPdfGenerator.generateQuizCertificatePdf(context, cert)
                                com.example.core.safety.PermitPdfGenerator.sharePdf(context, f, "PTW Certificate ${cert.certificateId}")
                            }
                        }
                    )
                }
            } else {
                val q = quizState.questions[quizState.currentIndex]
                val opts = quizState.optionsByQuestion[quizState.currentIndex]
                item {
                    Text(
                        "السؤال ${quizState.currentIndex + 1} من ${quizState.questions.size}  •  النتيجة: ${quizState.score}",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("أي رقم منطقة يتطابق مع الوصف التالي؟", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(q.nameAr, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
                            Text(q.summaryAr, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
                items(opts) { opt ->
                    val chosen = quizState.selectedOptionZoneId
                    val bg = when {
                        chosen == null -> MaterialTheme.colorScheme.surface
                        opt.id == q.id -> PtwOkGreen.copy(alpha = 0.2f)
                        opt.id == chosen -> PtwBadRed.copy(alpha = 0.2f)
                        else -> MaterialTheme.colorScheme.surface
                    }
                    OutlinedButton(
                        onClick = { onAnswer(opt.id) },
                        enabled = chosen == null,
                        colors = ButtonDefaults.outlinedButtonColors(containerColor = bg),
                        modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 52.dp).testTag("quiz_opt_${opt.id}")
                    ) {
                        Text("المنطقة ${opt.id} — ${opt.nameAr}")
                    }
                }
                if (quizState.selectedOptionZoneId != null) {
                    item {
                        Button(
                            onClick = onNext,
                            modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp).testTag("quiz_next")
                        ) {
                            Text(if (quizState.currentIndex + 1 >= quizState.questions.size) "عرض النتيجة" else "السؤال التالي / Next")
                        }
                    }
                }
            }
        } else {
            val bank = sqState.currentBankList
            if (bank.isEmpty()) {
                item { Text("لا توجد أسئلة متوفرة لهذا المستوى.", style = MaterialTheme.typography.bodyMedium) }
            } else if (sqState.bankFinished) {
                val (pct, passed) = com.example.core.safety.PermitSafetyEngine.scoreQuizAttempt(sqState.bankScore, bank.size, 80)
                item {
                    QuizResultCard(
                        score = sqState.bankScore,
                        total = bank.size,
                        pct = pct,
                        passed = passed,
                        certificate = sqState.latestCertificate,
                        onRestart = onRestart,
                        onExportCertificate = { cert ->
                            runCatching {
                                val f = com.example.core.safety.PermitPdfGenerator.generateQuizCertificatePdf(context, cert)
                                com.example.core.safety.PermitPdfGenerator.sharePdf(context, f, "PTW Certificate ${cert.certificateId}")
                            }
                        }
                    )
                }
            } else {
                val q = bank[sqState.bankIndex]
                val chosen = sqState.bankSelectedOption
                item {
                    Text(
                        "المستوى: $level · السؤال ${sqState.bankIndex + 1} من ${bank.size} · النتيجة: ${sqState.bankScore}",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                item {
                    Card(modifier = Modifier.fillMaxWidth(), border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(q.questionAr, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
                            Text(q.questionEn, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                items(q.optionsAr.indices.toList()) { idx ->
                    val bg = when {
                        chosen == null -> MaterialTheme.colorScheme.surface
                        idx == q.correctIndex -> PtwOkGreen.copy(alpha = 0.2f)
                        idx == chosen -> PtwBadRed.copy(alpha = 0.2f)
                        else -> MaterialTheme.colorScheme.surface
                    }
                    OutlinedButton(
                        onClick = { onAnswerBank(idx) },
                        enabled = chosen == null,
                        colors = ButtonDefaults.outlinedButtonColors(containerColor = bg),
                        modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 52.dp)
                    ) {
                        Text(q.optionsAr[idx])
                    }
                }
                if (chosen != null) {
                    item {
                        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
                            Text(q.explanationAr, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(10.dp))
                        }
                    }
                    item {
                        Button(onClick = onNextBank, modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp)) {
                            Text(if (sqState.bankIndex + 1 >= bank.size) "عرض النتيجة" else "السؤال التالي / Next")
                        }
                    }
                }
            }
        }

        if (sqState.attempts.isNotEmpty()) {
            item {
                HorizontalDivider()
                Text("سجل النتائج (${sqState.attempts.size})", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold))
            }
            items(sqState.attempts.take(8), key = { it.id }) { a ->
                Card(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("${a.traineeName} · ${a.level}", style = MaterialTheme.typography.labelLarge)
                            Text(
                                "${a.score}/${a.total} (${a.percent}%)${if (a.passed) " · شهادة ${a.certificateId}" else " · لم يجتز"}",
                                style = MaterialTheme.typography.bodySmall,
                                color = if (a.passed) PtwOkGreen else PtwBadRed
                            )
                        }
                        if (a.passed) {
                            OutlinedButton(
                                onClick = {
                                    runCatching {
                                        val f = com.example.core.safety.PermitPdfGenerator.generateQuizCertificatePdf(context, a)
                                        com.example.core.safety.PermitPdfGenerator.sharePdf(context, f, "PTW Certificate ${a.certificateId}")
                                    }
                                },
                                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                            ) { Text("شهادة PDF") }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun QuizResultCard(
    score: Int,
    total: Int,
    pct: Int,
    passed: Boolean,
    certificate: com.example.core.safety.PermitSafetyEngine.QuizAttemptRecord?,
    onRestart: () -> Unit,
    onExportCertificate: (com.example.core.safety.PermitSafetyEngine.QuizAttemptRecord) -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.5.dp, if (passed) PtwOkGreen else MaterialTheme.colorScheme.primary),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(if (passed) "مبروك! تم اجتياز الاختبار ✓" else "النتيجة النهائية (النجاح ≥ 80%)", style = MaterialTheme.typography.titleMedium)
            Text(
                "$score / $total ($pct%)",
                style = MaterialTheme.typography.headlineSmall.copy(fontFamily = JetBrainsMonoFontFamily, fontWeight = FontWeight.Bold),
                color = if (passed) PtwOkGreen else MaterialTheme.colorScheme.primary
            )
            if (certificate != null) {
                Text("رقم الشهادة: ${certificate.certificateId}", style = MaterialTheme.typography.labelLarge.copy(fontFamily = JetBrainsMonoFontFamily))
                Button(onClick = { onExportCertificate(certificate) }, modifier = Modifier.defaultMinSize(minHeight = 48.dp)) {
                    Text("إصدار ومشاركة شهادة PDF")
                }
            }
            OutlinedButton(onClick = onRestart, modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("quiz_restart")) {
                Text("إعادة الاختبار / Restart Quiz")
            }
        }
    }
}

@Composable
fun PermissionsSettingsScreen(
    uiState: PtwUiState,
    onRefreshPerms: () -> Unit,
    onToggleGps: () -> Unit,
    onUpdatePrefs: (GeoPrefs) -> Unit,
    onClearLogs: () -> Unit,
    onShowMessage: (String) -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val obs = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) onRefreshPerms()
        }
        lifecycleOwner.lifecycle.addObserver(obs)
        onDispose { lifecycleOwner.lifecycle.removeObserver(obs) }
    }

    val locLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        onRefreshPerms()
    }

    val notifLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { onRefreshPerms() }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Text("حالة الأذونات والحساسات / Permissions & Sensors", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
        }
        item {
            PermissionStatusCard(
                title = "خدمات الموقع في الجهاز (Device Location)",
                granted = uiState.isLocationServicesEnabled,
                statusText = if (uiState.isLocationServicesEnabled) "مفعّلة في الجهاز ✓" else "مطفأة — فعّل Location من إعدادات الجهاز",
                actionLabel = if (uiState.isLocationServicesEnabled) "تحديث" else "تفعيل الموقع",
                onAction = {
                    if (uiState.isLocationServicesEnabled) onRefreshPerms()
                    else runCatching {
                        context.startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))
                    }
                }
            )
        }
        item {
            PermissionStatusCard(
                title = "إذن الموقع الجغرافي (App Permission)",
                granted = uiState.hasLocationPerm,
                statusText = when {
                    uiState.hasFineLocation -> "ممنوح (دقة عالية) ✓"
                    uiState.hasLocationPerm -> "ممنوح (دقة تقريبية)"
                    else -> "غير ممنوح — اضغط لمنح الإذن"
                },
                actionLabel = if (uiState.hasLocationPerm) "اختبار GPS" else "طلب إذن الموقع",
                onAction = {
                    if (!uiState.hasLocationPerm) {
                        locLauncher.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
                    } else if (!uiState.isLocationServicesEnabled) {
                        onShowMessage("يرجى تفعيل خدمات الموقع من إعدادات الجهاز أولاً")
                        runCatching { context.startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)) }
                    } else {
                        if (!uiState.gpsOn) onToggleGps() else onRefreshPerms()
                    }
                }
            )
        }
        if (uiState.gpsOn || uiState.gpsFix != null) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = if (uiState.gpsOn) "حالة GPS: يعمل (${uiState.activeLocationProviders})" else "حالة GPS: متوقف",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold
                        )
                        val fix = uiState.gpsFix
                        Text(
                            text = if (fix != null) "آخر قراءة: %.6f, %.6f (±%.0f م) · المزوّد: %s".format(fix.lat, fix.lon, fix.acc, fix.provider)
                            else "جاري انتظار إشارة القمر الصناعي / الشبكة...",
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFontFamily)
                        )
                    }
                }
            }
        }
        item {
            PermissionStatusCard(
                title = "الإشعارات (Hazard Notifications)",
                granted = uiState.hasNotificationPerm,
                statusText = if (uiState.hasNotificationPerm) "مسموح ✓" else "غير مسموح",
                actionLabel = if (Build.VERSION.SDK_INT >= 33 && !uiState.hasNotificationPerm) "طلب إذن الإشعارات" else "تحديث الحالة",
                onAction = {
                    if (Build.VERSION.SDK_INT >= 33 && !uiState.hasNotificationPerm) {
                        notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    } else onRefreshPerms()
                }
            )
        }
        item {
            PermissionStatusCard(
                title = "حساس البوصلة والاتجاه (Compass)",
                granted = uiState.hasCompassSensor,
                statusText = if (uiState.hasCompassSensor) "متوفر في الجهاز ✓" else "غير مدعوم على هذا الجهاز",
                actionLabel = "إعدادات التطبيق",
                onAction = {
                    runCatching {
                        context.startActivity(
                            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
                        )
                    }
                }
            )
        }
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("إعدادات التتبع والتنبيهات / Tracking Settings", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold))
                    PrefSwitchRow("دقة GPS عالية (High Accuracy)", uiState.geoPrefs.highAccuracy) {
                        onUpdatePrefs(uiState.geoPrefs.copy(highAccuracy = it))
                    }
                    PrefSwitchRow("إشعار عند دخول منطقة خطرة (Zone 26/29)", uiState.geoPrefs.hazardAlertNotification) {
                        onUpdatePrefs(uiState.geoPrefs.copy(hazardAlertNotification = it))
                    }
                    PrefSwitchRow("اهتزاز عند تنبيه الخطر", uiState.geoPrefs.hazardVibrate) {
                        onUpdatePrefs(uiState.geoPrefs.copy(hazardVibrate = it))
                    }
                    PrefSwitchRow("طبقة اتجاه الرياح والمشاعل", uiState.geoPrefs.windOverlayEnabled) {
                        onUpdatePrefs(uiState.geoPrefs.copy(windOverlayEnabled = it))
                    }
                    Text(
                        "حساسية منع التذبذب لتنبيهات 26/29 (Hysteresis: تأكيد ${uiState.geoPrefs.hazardConfirmCount} / مسح ${uiState.geoPrefs.hazardClearCount})",
                        style = MaterialTheme.typography.labelMedium,
                        modifier = Modifier.padding(top = 6.dp)
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(
                            Triple("حساس (1/2)", 1, 2),
                            Triple("عادي (2/3)", 2, 3),
                            Triple("محافظ (3/5)", 3, 5)
                        ).forEach { (label, cReq, clrReq) ->
                            val selected = uiState.geoPrefs.hazardConfirmCount == cReq && uiState.geoPrefs.hazardClearCount == clrReq
                            FilterChip(
                                selected = selected,
                                onClick = {
                                    onUpdatePrefs(uiState.geoPrefs.copy(hazardConfirmCount = cReq, hazardClearCount = clrReq))
                                },
                                label = { Text(label) },
                                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                            )
                        }
                    }
                }
            }
        }
        item {
            val lastCrash = remember(uiState.diagLogs.size) {
                com.example.core.diagnostics.CrashAndDiagLogger.getLastCrashSummary()
            }
            val totalCount = com.example.core.diagnostics.CrashAndDiagLogger.buffer.getEntries().size
            CollapsibleInfoCard("سجل التشخيص والأعطال ($totalCount)", "Crash & Diagnostic Log", initiallyExpanded = lastCrash != null) {
                if (lastCrash != null) {
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)
                    ) {
                        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                "آخر عطل مسجّل (Last Crash)",
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                            Text(
                                lastCrash,
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                        }
                    }
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)
                ) {
                    Button(
                        onClick = {
                            val report = com.example.core.diagnostics.CrashAndDiagLogger.buildExportText()
                            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_SUBJECT, "DGS ZME PTW Diagnostic Report")
                                putExtra(Intent.EXTRA_TEXT, report)
                            }
                            runCatching {
                                context.startActivity(Intent.createChooser(sendIntent, "تصدير سجل التشخيص"))
                            }.onFailure {
                                onShowMessage("تعذّر فتح نافذة المشاركة")
                            }
                        },
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("diag_export_btn")
                    ) { Text("تصدير التقرير") }
                    OutlinedButton(
                        onClick = {
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            cm.setPrimaryClip(ClipData.newPlainText("DiagLog", com.example.core.diagnostics.CrashAndDiagLogger.buildExportText()))
                            onShowMessage("تم نسخ سجل التشخيص الكامل")
                        },
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("diag_copy_btn")
                    ) { Text("نسخ") }
                    OutlinedButton(
                        onClick = onClearLogs,
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("diag_clear_btn")
                    ) { Text("مسح") }
                }
                val combined = com.example.core.diagnostics.CrashAndDiagLogger.buffer.getLines()
                if (combined.isEmpty() && uiState.diagLogs.isEmpty()) {
                    Text("السجل فارغ.", style = MaterialTheme.typography.bodySmall)
                } else {
                    (if (combined.isNotEmpty()) combined else uiState.diagLogs).reversed().take(60).forEach { line ->
                        Text(line, style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily))
                    }
                }
            }
        }
    }
}

@Composable
private fun PermissionStatusCard(
    title: String,
    granted: Boolean,
    statusText: String,
    actionLabel: String,
    onAction: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Row(modifier = Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Icon(
                if (granted) Icons.Default.CheckCircle else Icons.Default.Warning,
                contentDescription = null,
                tint = if (granted) PtwOkGreen else MaterialTheme.colorScheme.error
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold))
                Text(statusText, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            OutlinedButton(onClick = onAction, modifier = Modifier.defaultMinSize(minHeight = 48.dp)) {
                Text(actionLabel)
            }
        }
    }
}

@Composable
private fun PrefSwitchRow(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp).clickable { onCheckedChange(!checked) }.padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
