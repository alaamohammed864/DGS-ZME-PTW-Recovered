package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.core.safety.PermitPdfGenerator
import com.example.core.safety.PermitSafetyEngine
import com.example.data.PlantDataset
import com.example.data.parseHexColor
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.viewmodel.PermitsSafetyState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private fun fmtTs(ms: Long): String =
    SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date(ms))

@Composable
fun PermitsSafetyScreen(
    dataset: PlantDataset,
    state: PermitsSafetyState,
    onCreatePermit: (PermitSafetyEngine.PermitType, Int, String, String, String, Int, String) -> Unit,
    onToggleChecklist: (String, String) -> Unit,
    onTransitionPermit: (String, PermitSafetyEngine.PermitStatus, String) -> Unit,
    onDeletePermit: (String) -> Unit,
    onRecordGasTest: (Int, String, Double, Double, Double, Double, String, String) -> Unit,
    onDeleteGasTest: (String) -> Unit,
    onSaveJsa: (String, Int, String, List<PermitSafetyEngine.JsaStep>, String, String, String, String) -> Unit,
    onDeleteJsa: (String) -> Unit,
    onShowMessage: (String) -> Unit
) {
    var activeTab by remember { mutableIntStateOf(0) }
    var showNewPermitDialog by remember { mutableStateOf(false) }
    val tabs = listOf(
        "التصاريح (${state.permits.size})",
        "SIMOPS (${state.simopsConflicts.size})",
        "سجل الغاز (${state.gasTests.size})",
        "JSA (${state.jsaRecords.size})"
    )

    Column(modifier = Modifier.fillMaxSize()) {
        ScrollableTabRow(selectedTabIndex = activeTab, edgePadding = 12.dp) {
            tabs.forEachIndexed { idx, label ->
                Tab(
                    selected = activeTab == idx,
                    onClick = { activeTab = idx },
                    text = { Text(label, maxLines = 1, style = MaterialTheme.typography.labelLarge) },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("permits_tab_$idx")
                )
            }
        }

        // Global critical SIMOPS banner
        val critCount = state.simopsConflicts.count { it.severity == PermitSafetyEngine.SimopsSeverity.CRITICAL }
        AnimatedVisibility(visible = critCount > 0) {
            Surface(
                color = MaterialTheme.colorScheme.errorContainer,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                shape = RoundedCornerShape(10.dp)
            ) {
                Row(
                    modifier = Modifier.padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Default.Warning, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                    Text(
                        "تنبيه SIMOPS: يوجد $critCount تعارض حرج بين التصاريح النشطة/المعتمدة",
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold)
                    )
                }
            }
        }

        when (activeTab) {
            0 -> PermitsTabContent(
                dataset = dataset,
                state = state,
                onOpenNewDialog = { showNewPermitDialog = true },
                onToggleChecklist = onToggleChecklist,
                onTransitionPermit = onTransitionPermit,
                onDeletePermit = onDeletePermit,
                onShowMessage = onShowMessage
            )
            1 -> SimopsTabContent(dataset = dataset, state = state)
            2 -> GasLogTabContent(
                dataset = dataset,
                state = state,
                onRecordGasTest = onRecordGasTest,
                onDeleteGasTest = onDeleteGasTest
            )
            else -> JsaTabContent(
                dataset = dataset,
                state = state,
                onSaveJsa = onSaveJsa,
                onDeleteJsa = onDeleteJsa
            )
        }
    }

    if (showNewPermitDialog) {
        NewPermitDialog(
            dataset = dataset,
            onDismiss = { showNewPermitDialog = false },
            onSubmit = { type, areaId, title, contractor, source, dur, notes ->
                onCreatePermit(type, areaId, title, contractor, source, dur, notes)
                showNewPermitDialog = false
            }
        )
    }
}

@Composable
private fun PermitsTabContent(
    dataset: PlantDataset,
    state: PermitsSafetyState,
    onOpenNewDialog: () -> Unit,
    onToggleChecklist: (String, String) -> Unit,
    onTransitionPermit: (String, PermitSafetyEngine.PermitStatus, String) -> Unit,
    onDeletePermit: (String) -> Unit,
    onShowMessage: (String) -> Unit
) {
    val context = LocalContext.current
    var expandedId by remember { mutableStateOf<String?>(null) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "سجل تصاريح العمل (PTW)",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                )
                Button(
                    onClick = onOpenNewDialog,
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("new_permit_button")
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("تصريح جديد")
                }
            }
        }

        if (state.permits.isEmpty()) {
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Default.Assignment, contentDescription = null, modifier = Modifier.size(40.dp), tint = MaterialTheme.colorScheme.primary)
                        Text("لا توجد تصاريح عمل مسجّلة بعد", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold))
                        Text("أنشئ تصريحاً (عمل ساخن، فضاء محصور، حفر، كهرباء) لإدارة الدورة وقائمة التحقق وكشف SIMOPS.", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }

        items(state.permits, key = { it.id }) { p ->
            val typeColor = parseHexColor(p.type.colorHex)
            val statusColor = parseHexColor(p.status.colorHex)
            val items = remember(p.type) { PermitSafetyEngine.checklistForType(p.type) }
            val doneCount = items.count { it.key in p.checkedKeys }
            val isExpanded = expandedId == p.id
            val nextStatus = p.status.next()

            Card(
                modifier = Modifier.fillMaxWidth(),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Surface(color = typeColor.copy(alpha = 0.16f), shape = RoundedCornerShape(6.dp)) {
                                Text(
                                    p.type.labelAr,
                                    color = typeColor,
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                            Surface(color = statusColor.copy(alpha = 0.16f), shape = RoundedCornerShape(6.dp)) {
                                Text(
                                    p.status.labelAr,
                                    color = statusColor,
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }
                        Text(p.permitNo, style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMonoFontFamily, fontWeight = FontWeight.Bold))
                    }

                    Text(p.title, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold))
                    Text(
                        "المنطقة ${p.areaId} · ${dataset.zones.firstOrNull { it.id == p.areaId }?.nameAr.orEmpty()} · ${p.durationHours} ساعة",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (p.contractor.isNotBlank() || p.source.isNotBlank()) {
                        Text(
                            "المنفّذ: ${p.contractor.ifBlank { "-" }}  |  المصدر: ${p.source.ifBlank { "-" }}",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }

                    LinearProgressIndicator(
                        progress = { if (items.isNotEmpty()) doneCount.toFloat() / items.size else 0f },
                        modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp))
                    )
                    Text("قائمة التحقق (${p.type.labelAr}): $doneCount / ${items.size}", style = MaterialTheme.typography.labelSmall)

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedButton(
                            onClick = { expandedId = if (isExpanded) null else p.id },
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                        ) {
                            Text(if (isExpanded) "إخفاء القائمة" else "قائمة التحقق")
                        }
                        if (nextStatus != null) {
                            Button(
                                onClick = { onTransitionPermit(p.id, nextStatus, p.signedBy) },
                                modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("permit_next_${p.permitNo}")
                            ) {
                                Text(
                                    when (nextStatus) {
                                        PermitSafetyEngine.PermitStatus.APPROVED -> "اعتماد"
                                        PermitSafetyEngine.PermitStatus.ACTIVE -> "تفعيل"
                                        PermitSafetyEngine.PermitStatus.CLOSED -> "إغلاق"
                                        else -> nextStatus.labelAr
                                    }
                                )
                            }
                        }
                        Spacer(Modifier.weight(1f))
                        IconButton(
                            onClick = {
                                runCatching {
                                    val relatedGas = state.gasTests.filter { it.areaId == p.areaId || it.permitNo == p.permitNo }
                                    val relatedSimops = state.simopsConflicts.filter { it.permitAId == p.id || it.permitBId == p.id }
                                    val relatedJsa = state.jsaRecords.firstOrNull { it.permitNo == p.permitNo || it.areaId == p.areaId }
                                    val pdf = PermitPdfGenerator.generatePermitReport(context, p, relatedGas, relatedSimops, relatedJsa)
                                    PermitPdfGenerator.sharePdf(context, pdf, "Permit ${p.permitNo} Report")
                                }.onFailure { onShowMessage("تعذّر إنشاء ملف PDF: ${it.message}") }
                            },
                            modifier = Modifier.testTag("permit_pdf_${p.permitNo}")
                        ) {
                            Icon(Icons.Default.PictureAsPdf, contentDescription = "تصدير PDF / Export PDF")
                        }
                        IconButton(onClick = { onDeletePermit(p.id) }) {
                            Icon(Icons.Default.Delete, contentDescription = "حذف التصريح / Delete permit", tint = MaterialTheme.colorScheme.error)
                        }
                    }

                    AnimatedVisibility(visible = isExpanded) {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                            items.forEach { ck ->
                                Row(
                                    modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Checkbox(
                                        checked = ck.key in p.checkedKeys,
                                        onCheckedChange = { onToggleChecklist(p.id, ck.key) }
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(ck.textAr, style = MaterialTheme.typography.bodySmall)
                                        Text(ck.textEn, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
private fun NewPermitDialog(
    dataset: PlantDataset,
    onDismiss: () -> Unit,
    onSubmit: (PermitSafetyEngine.PermitType, Int, String, String, String, Int, String) -> Unit
) {
    var selectedType by remember { mutableStateOf(PermitSafetyEngine.PermitType.HOT_WORK) }
    var areaIdText by remember { mutableStateOf("17") }
    var title by remember { mutableStateOf("") }
    var contractor by remember { mutableStateOf("") }
    var source by remember { mutableStateOf("") }
    var durationText by remember { mutableStateOf("8") }
    var notes by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("إنشاء تصريح عمل جديد") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("نوع التصريح:", style = MaterialTheme.typography.labelMedium)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(PermitSafetyEngine.PermitType.entries) { t ->
                        FilterChip(
                            selected = selectedType == t,
                            onClick = { selectedType = t },
                            label = { Text(t.labelAr) },
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                        )
                    }
                }
                OutlinedTextField(
                    value = areaIdText,
                    onValueChange = { areaIdText = it.filter(Char::isDigit).take(2) },
                    label = { Text("رقم المنطقة (1–29)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                val previewZone = areaIdText.toIntOrNull()?.let { zid -> dataset.zones.firstOrNull { it.id == zid } }
                if (previewZone != null) {
                    Text(previewZone.nameAr, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                }
                OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("عنوان العمل / الوصف") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = contractor, onValueChange = { contractor = it }, label = { Text("المنفّذ / المقاول") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = source, onValueChange = { source = it }, label = { Text("المصدر / رقم الطلب") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(
                    value = durationText,
                    onValueChange = { durationText = it.filter(Char::isDigit).take(2) },
                    label = { Text("المدة بالساعات (1–24)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(value = notes, onValueChange = { notes = it }, label = { Text("ملاحظات إضافية") }, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val areaId = (areaIdText.toIntOrNull() ?: 1).coerceIn(1, 29)
                    val dur = (durationText.toIntOrNull() ?: 8).coerceIn(1, 24)
                    onSubmit(selectedType, areaId, title, contractor, source, dur, notes)
                },
                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
            ) { Text("حفظ المسودة") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.defaultMinSize(minHeight = 48.dp)) { Text("إلغاء") }
        }
    )
}

@Composable
private fun SimopsTabContent(dataset: PlantDataset, state: PermitsSafetyState) {
    val live = state.permits.filter {
        it.status == PermitSafetyEngine.PermitStatus.APPROVED || it.status == PermitSafetyEngine.PermitStatus.ACTIVE
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("مصفوفة تعارض الأعمال المتزامنة (SIMOPS)", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold))
                    Text(
                        "تفحص تلقائياً التصاريح المعتمدة والنشطة (${live.size}) وفق علاقات التجاور الفعلية (nn) في plant_data.json.",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        }
        if (state.simopsConflicts.isEmpty()) {
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Row(modifier = Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Icon(Icons.Default.CheckCircle, contentDescription = null, tint = Color(0xFF16A34A))
                        Text("لا توجد تعارضات SIMOPS حالياً بين التصاريح المعتمدة/النشطة.")
                    }
                }
            }
        } else {
            items(state.simopsConflicts) { c ->
                val isCrit = c.severity == PermitSafetyEngine.SimopsSeverity.CRITICAL
                val tint = if (isCrit) MaterialTheme.colorScheme.error else Color(0xFFD97706)
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    border = BorderStroke(1.5.dp, tint.copy(alpha = 0.7f)),
                    colors = CardDefaults.cardColors(containerColor = tint.copy(alpha = 0.08f))
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("${c.severity.labelAr} (${c.severity.labelEn})", color = tint, style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold))
                        Text("${c.permitANo} (منطقة ${c.areaA})  ↔  ${c.permitBNo} (منطقة ${c.areaB})", style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFontFamily))
                        Text(c.reasonAr, style = MaterialTheme.typography.bodyMedium)
                        Text(c.reasonEn, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
        item {
            Text("خريطة الجوار السريع للمناطق النشطة", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold))
        }
        val activeZones = live.map { it.areaId }.distinct().sorted()
        items(activeZones) { z ->
            val nbrs = dataset.nn[z].orEmpty().joinToString("، ")
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(10.dp)) {
                    Text("المنطقة $z — ${dataset.zones.firstOrNull { it.id == z }?.nameAr.orEmpty()}", style = MaterialTheme.typography.labelLarge)
                    Text("المناطق المجاورة: ${nbrs.ifBlank { "لا يوجد" }}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun GasLogTabContent(
    dataset: PlantDataset,
    state: PermitsSafetyState,
    onRecordGasTest: (Int, String, Double, Double, Double, Double, String, String) -> Unit,
    onDeleteGasTest: (String) -> Unit
) {
    var areaIdText by remember { mutableStateOf("17") }
    var permitNo by remember { mutableStateOf("") }
    var o2Text by remember { mutableStateOf("20.9") }
    var lelText by remember { mutableStateOf("0") }
    var h2sText by remember { mutableStateOf("0") }
    var coText by remember { mutableStateOf("0") }
    var tester by remember { mutableStateOf("") }
    var deviceId by remember { mutableStateOf("") }

    val previewEval = remember(o2Text, lelText, h2sText, coText) {
        PermitSafetyEngine.evaluateGasReading(
            o2Text.toDoubleOrNull() ?: 20.9,
            lelText.toDoubleOrNull() ?: 0.0,
            h2sText.toDoubleOrNull() ?: 0.0,
            coText.toDoubleOrNull() ?: 0.0
        )
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Card(border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("تسجيل اختبار غاز جديد (Gas Test Log)", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold))
                    Text("الحدود المعتمدة: O2 (19.5–23.5%) · LEL (<5% آمن، ≥10% خطر) · H2S (<5 ppm آمن، ≥10 خطر) · CO (<25 ppm)", style = MaterialTheme.typography.labelSmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(value = areaIdText, onValueChange = { areaIdText = it.filter(Char::isDigit).take(2) }, label = { Text("المنطقة") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.weight(1f))
                        OutlinedTextField(value = permitNo, onValueChange = { permitNo = it }, label = { Text("رقم التصريح") }, singleLine = true, modifier = Modifier.weight(1f))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(value = o2Text, onValueChange = { o2Text = it }, label = { Text("O2 %") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f))
                        OutlinedTextField(value = lelText, onValueChange = { lelText = it }, label = { Text("LEL %") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(value = h2sText, onValueChange = { h2sText = it }, label = { Text("H2S ppm") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f))
                        OutlinedTextField(value = coText, onValueChange = { coText = it }, label = { Text("CO ppm") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(value = tester, onValueChange = { tester = it }, label = { Text("اسم الفاحص") }, singleLine = true, modifier = Modifier.weight(1f))
                        OutlinedTextField(value = deviceId, onValueChange = { deviceId = it }, label = { Text("رقم الجهاز") }, singleLine = true, modifier = Modifier.weight(1f))
                    }
                    val evalColor = parseHexColor(previewEval.level.colorHex)
                    Surface(color = evalColor.copy(alpha = 0.14f), shape = RoundedCornerShape(8.dp), modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = if (previewEval.alertsAr.isEmpty()) "التقييم المباشر: ${previewEval.level.labelAr} ✓"
                            else "التقييم المباشر: ${previewEval.level.labelAr} — ${previewEval.alertsAr.joinToString(" · ")}",
                            color = evalColor,
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                    Button(
                        onClick = {
                            onRecordGasTest(
                                (areaIdText.toIntOrNull() ?: 1).coerceIn(1, 29),
                                permitNo,
                                o2Text.toDoubleOrNull() ?: 20.9,
                                lelText.toDoubleOrNull() ?: 0.0,
                                h2sText.toDoubleOrNull() ?: 0.0,
                                coText.toDoubleOrNull() ?: 0.0,
                                tester,
                                deviceId
                            )
                        },
                        modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp).testTag("record_gas_test_btn")
                    ) {
                        Icon(Icons.Default.Science, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("حفظ قراءة الغاز")
                    }
                }
            }
        }

        items(state.gasTests, key = { it.id }) { g ->
            val col = parseHexColor(g.level.colorHex)
            Card(modifier = Modifier.fillMaxWidth(), border = BorderStroke(1.dp, col.copy(alpha = 0.6f))) {
                Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(
                            "المنطقة ${g.areaId} (${dataset.zones.firstOrNull { it.id == g.areaId }?.nameAr.orEmpty().take(24)}) · ${g.level.labelAr}",
                            color = col,
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold)
                        )
                        Text(
                            "O2: ${g.o2Percent}% | LEL: ${g.lelPercent}% | H2S: ${g.h2sPpm} ppm | CO: ${g.coPpm} ppm",
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFontFamily)
                        )
                        Text(
                            "${fmtTs(g.timestampMs)} · ${g.testerName.ifBlank { "-" }} · ${g.deviceId.ifBlank { "-" }}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (g.alerts.isNotEmpty()) {
                            Text(g.alerts.joinToString(" · "), style = MaterialTheme.typography.labelSmall, color = col)
                        }
                    }
                    IconButton(onClick = { onDeleteGasTest(g.id) }) {
                        Icon(Icons.Default.Delete, contentDescription = "حذف قراءة الغاز")
                    }
                }
            }
        }
    }
}

@Composable
private fun JsaTabContent(
    dataset: PlantDataset,
    state: PermitsSafetyState,
    onSaveJsa: (String, Int, String, List<PermitSafetyEngine.JsaStep>, String, String, String, String) -> Unit,
    onDeleteJsa: (String) -> Unit
) {
    var title by remember { mutableStateOf("") }
    var areaIdText by remember { mutableStateOf("17") }
    var permitNo by remember { mutableStateOf("") }
    var taskText by remember { mutableStateOf("") }
    var hazardText by remember { mutableStateOf("") }
    var controlText by remember { mutableStateOf("") }
    var preparer by remember { mutableStateOf("") }
    var supervisor by remember { mutableStateOf("") }
    var prepSig by remember { mutableStateOf("") }
    var supSig by remember { mutableStateOf("") }
    var steps by remember { mutableStateOf(listOf<PermitSafetyEngine.JsaStep>()) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Card(border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("نموذج تحليل المخاطر الوظيفي (JSA) قابل للتوقيع", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold))
                    OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("عنوان المهمة") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(value = areaIdText, onValueChange = { areaIdText = it.filter(Char::isDigit).take(2) }, label = { Text("المنطقة") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.weight(1f))
                        OutlinedTextField(value = permitNo, onValueChange = { permitNo = it }, label = { Text("رقم التصريح") }, singleLine = true, modifier = Modifier.weight(1f))
                    }
                    HorizontalDivider()
                    Text("إضافة خطوة عمل (${steps.size}):", style = MaterialTheme.typography.labelMedium)
                    OutlinedTextField(value = taskText, onValueChange = { taskText = it }, label = { Text("خطوة العمل") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = hazardText, onValueChange = { hazardText = it }, label = { Text("الخطر المحتمل") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = controlText, onValueChange = { controlText = it }, label = { Text("الضابط / إجراء التحكم") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedButton(
                        onClick = {
                            if (taskText.isNotBlank() || hazardText.isNotBlank()) {
                                steps = steps + PermitSafetyEngine.JsaStep(taskText.trim(), hazardText.trim(), controlText.trim(), "MED")
                                taskText = ""; hazardText = ""; controlText = ""
                            }
                        },
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                    ) { Text("+ إضافة خطوة") }

                    steps.forEachIndexed { idx, s ->
                        Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = RoundedCornerShape(6.dp), modifier = Modifier.fillMaxWidth()) {
                            Text("${idx + 1}. ${s.task} — خطر: ${s.hazard} — ضابط: ${s.control}", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(8.dp))
                        }
                    }

                    HorizontalDivider()
                    OutlinedTextField(value = preparer, onValueChange = { preparer = it }, label = { Text("اسم معدّ النموذج") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    SignaturePadField(label = "توقيع المعدّ (ارسم بإصبعك)", serializedPath = prepSig, onPathChange = { prepSig = it })
                    OutlinedTextField(value = supervisor, onValueChange = { supervisor = it }, label = { Text("اسم المشرف المعتمد") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    SignaturePadField(label = "توقيع المشرف (ارسم بإصبعك)", serializedPath = supSig, onPathChange = { supSig = it })

                    Button(
                        onClick = {
                            val finalSteps = if (taskText.isNotBlank() || hazardText.isNotBlank()) {
                                steps + PermitSafetyEngine.JsaStep(taskText.trim(), hazardText.trim(), controlText.trim(), "MED")
                            } else steps
                            onSaveJsa(title, (areaIdText.toIntOrNull() ?: 1).coerceIn(1, 29), permitNo, finalSteps, preparer, supervisor, prepSig, supSig)
                            title = ""; permitNo = ""; taskText = ""; hazardText = ""; controlText = ""; steps = emptyList(); prepSig = ""; supSig = ""
                        },
                        modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp).testTag("save_jsa_btn")
                    ) {
                        Icon(Icons.Default.Draw, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("حفظ وتوقيع نموذج JSA")
                    }
                }
            }
        }

        items(state.jsaRecords, key = { it.id }) { j ->
            Card(modifier = Modifier.fillMaxWidth(), border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text(j.title, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), modifier = Modifier.weight(1f))
                        IconButton(onClick = { onDeleteJsa(j.id) }) {
                            Icon(Icons.Default.Delete, contentDescription = "حذف JSA")
                        }
                    }
                    Text("منطقة ${j.areaId} (${dataset.zones.firstOrNull { it.id == j.areaId }?.nameAr.orEmpty().take(24)}) · ${j.steps.size} خطوات · ${fmtTs(j.createdAtMs)}", style = MaterialTheme.typography.bodySmall)
                    Text(
                        "المعدّ: ${j.preparerName.ifBlank { "-" }} ${if (j.signatureSvgPath.isNotBlank()) "✓ موقّع" else "(غير موقّع)"} · المشرف: ${j.supervisorName.ifBlank { "-" }} ${if (j.supervisorSignaturePath.isNotBlank()) "✓ موقّع" else ""}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }
    }
}

@Composable
private fun SignaturePadField(
    label: String,
    serializedPath: String,
    onPathChange: (String) -> Unit
) {
    var strokes by remember { mutableStateOf(listOf<List<Offset>>()) }
    LaunchedEffect(serializedPath) {
        if (serializedPath.isBlank()) strokes = emptyList()
    }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(label, style = MaterialTheme.typography.labelSmall)
            TextButton(
                onClick = {
                    strokes = emptyList()
                    onPathChange("")
                },
                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
            ) { Text("مسح التوقيع") }
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(100.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(Color.White)
                .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(8.dp))
                .pointerInput(Unit) {
                    detectDragGestures(
                        onDragStart = { start ->
                            val nx = (start.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                            val ny = (start.y / size.height.coerceAtLeast(1)).coerceIn(0f, 1f)
                            strokes = strokes + listOf(listOf(Offset(nx, ny)))
                        },
                        onDrag = { change, _ ->
                            change.consume()
                            val nx = (change.position.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                            val ny = (change.position.y / size.height.coerceAtLeast(1)).coerceIn(0f, 1f)
                            val last = strokes.lastOrNull() ?: emptyList()
                            strokes = strokes.dropLast(1) + listOf(last + Offset(nx, ny))
                        },
                        onDragEnd = {
                            val encoded = strokes.joinToString(";") { st ->
                                st.joinToString(" ") { "${"%.3f".format(Locale.US, it.x)},${"%.3f".format(Locale.US, it.y)}" }
                            }
                            onPathChange(encoded)
                        }
                    )
                }
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                strokes.forEach { st ->
                    if (st.size >= 2) {
                        val p = Path().apply {
                            moveTo(st[0].x * size.width, st[0].y * size.height)
                            for (i in 1 until st.size) lineTo(st[i].x * size.width, st[i].y * size.height)
                        }
                        drawPath(p, Color(0xFF0F172A), style = Stroke(width = 4f, cap = StrokeCap.Round, join = StrokeJoin.Round))
                    }
                }
            }
        }
    }
}
