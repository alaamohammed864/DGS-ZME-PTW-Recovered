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
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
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
fun SafetyEmergencyScreen(dataset: PlantDataset) {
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
    onRestart: () -> Unit
) {
    if (quizState.questions.isEmpty()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        return
    }
    Column(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        if (quizState.finished) {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("النتيجة النهائية / Final Score", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "${quizState.score} / ${quizState.questions.size}",
                        style = MaterialTheme.typography.headlineSmall.copy(fontFamily = JetBrainsMonoFontFamily, fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.primary
                    )
                    Button(onClick = onRestart, modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("quiz_restart")) {
                        Text("إعادة الاختبار / Restart Quiz")
                    }
                }
            }
        } else {
            val q = quizState.questions[quizState.currentIndex]
            val opts = quizState.optionsByQuestion[quizState.currentIndex]
            Text(
                "السؤال ${quizState.currentIndex + 1} من ${quizState.questions.size}  •  النتيجة: ${quizState.score}",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary
            )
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

            opts.forEach { opt ->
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
                Button(
                    onClick = onNext,
                    modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp).testTag("quiz_next")
                ) {
                    Text(if (quizState.currentIndex + 1 >= quizState.questions.size) "عرض النتيجة" else "السؤال التالي / Next")
                }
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
