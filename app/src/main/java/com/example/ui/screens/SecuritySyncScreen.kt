package com.example.ui.screens

import android.content.Intent
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.CancellationSignal
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.core.security.SecurityEngine.AppRole
import com.example.viewmodel.SecurityUiState
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun SecuritySyncScreen(
    state: SecurityUiState,
    onSetupOrUpdatePin: (actorName: String, newPin: String, currentPin: String?) -> Unit,
    onUnlockWithPin: (role: AppRole, actorName: String, pin: String) -> Unit,
    onUnlockBiometric: (role: AppRole) -> Unit,
    onLockViewer: () -> Unit,
    onVerifyAudit: () -> Unit,
    onExportAuditJson: () -> String,
    onCreateBackupJson: suspend (passphrase: String) -> Result<String>,
    onRestoreBackup: (envelopeJson: String, passphrase: String) -> Unit,
    onSaveTrustedKey: (spkiB64: String) -> Unit,
    onVerifySignedManifest: (manifestJson: String) -> Unit,
    onSaveSyncUrl: (url: String) -> Unit,
    onRunManualSync: () -> Unit,
    onShowMessage: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var selectedTab by remember { mutableIntStateOf(0) }
    val tabs = listOf("الأدوار وPIN", "سجل التدقيق", "النسخ المشفّر", "المزامنة والتحديث")

    Column(modifier = Modifier.fillMaxSize()) {
        // Active role banner
        Surface(
            color = when (state.activeRole) {
                AppRole.SUPERVISOR -> MaterialTheme.colorScheme.primaryContainer
                AppRole.EDITOR -> MaterialTheme.colorScheme.secondaryContainer
                AppRole.VIEWER -> MaterialTheme.colorScheme.surfaceVariant
            },
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = when (state.activeRole) {
                            AppRole.SUPERVISOR -> Icons.Default.VerifiedUser
                            AppRole.EDITOR -> Icons.Default.Edit
                            AppRole.VIEWER -> Icons.Default.Lock
                        },
                        contentDescription = null
                    )
                    Column {
                        Text(
                            text = "الدور النشط: ${state.activeRole.labelAr}",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                        )
                        Text(
                            text = "الهوية: ${state.actorName.ifBlank { "غير محددة" }} · الجهاز: ${state.deviceId}",
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                }
                if (state.activeRole != AppRole.VIEWER) {
                    TextButton(
                        onClick = onLockViewer,
                        modifier = Modifier
                            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                            .testTag("security_lock_btn")
                    ) {
                        Text("قفل")
                    }
                }
            }
        }

        ScrollableTabRow(selectedTabIndex = selectedTab, edgePadding = 12.dp) {
            tabs.forEachIndexed { idx, label ->
                Tab(
                    selected = selectedTab == idx,
                    onClick = { selectedTab = idx },
                    text = { Text(label) },
                    modifier = Modifier.testTag("security_tab_$idx")
                )
            }
        }

        if (state.isBusy) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }

        when (selectedTab) {
            0 -> RolesAndPinTab(
                state = state,
                onSetupOrUpdatePin = onSetupOrUpdatePin,
                onUnlockWithPin = onUnlockWithPin,
                onBiometricClick = { targetRole ->
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                        runCatching {
                            val builder = BiometricPrompt.Builder(context)
                                .setTitle("توثيق الهوية — ${targetRole.labelAr}")
                                .setSubtitle("فتح صلاحيات DGS ZME PTW")
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                                builder.setAllowedAuthenticators(
                                    android.hardware.biometrics.BiometricManager.Authenticators.BIOMETRIC_STRONG or
                                        android.hardware.biometrics.BiometricManager.Authenticators.DEVICE_CREDENTIAL
                                )
                            } else {
                                builder.setNegativeButton(
                                    "إلغاء",
                                    ContextCompat.getMainExecutor(context)
                                ) { _, _ -> }
                            }
                            val prompt = builder.build()
                            prompt.authenticate(
                                CancellationSignal(),
                                ContextCompat.getMainExecutor(context),
                                object : BiometricPrompt.AuthenticationCallback() {
                                    override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult?) {
                                        onUnlockBiometric(targetRole)
                                    }
                                    override fun onAuthenticationError(errorCode: Int, errString: CharSequence?) {
                                        onShowMessage("استخدم رمز PIN: $errString")
                                    }
                                }
                            )
                        }.onFailure {
                            onShowMessage("البصمة غير متوفرة على هذا الجهاز — استخدم رمز PIN")
                        }
                    } else {
                        onShowMessage("إصدار أندرويد لا يدعم BiometricPrompt — استخدم رمز PIN")
                    }
                }
            )
            1 -> AuditChainTab(
                state = state,
                onVerifyAudit = onVerifyAudit,
                onShareAudit = {
                    val json = onExportAuditJson()
                    val intent = Intent(Intent.ACTION_SEND).apply {
                        type = "application/json"
                        putExtra(Intent.EXTRA_SUBJECT, "DGS ZME PTW Audit Chain")
                        putExtra(Intent.EXTRA_TEXT, json)
                    }
                    context.startActivity(Intent.createChooser(intent, "مشاركة سجل التدقيق"))
                }
            )
            2 -> EncryptedBackupTab(
                state = state,
                onCreateBackupJson = onCreateBackupJson,
                onRestoreBackup = onRestoreBackup,
                onShowMessage = onShowMessage,
                scope = scope
            )
            3 -> SyncAndSignedUpdateTab(
                state = state,
                onSaveTrustedKey = onSaveTrustedKey,
                onVerifySignedManifest = onVerifySignedManifest,
                onSaveSyncUrl = onSaveSyncUrl,
                onRunManualSync = onRunManualSync,
                onShowMessage = onShowMessage
            )
        }
    }
}

@Composable
private fun RolesAndPinTab(
    state: SecurityUiState,
    onSetupOrUpdatePin: (String, String, String?) -> Unit,
    onUnlockWithPin: (AppRole, String, String) -> Unit,
    onBiometricClick: (AppRole) -> Unit
) {
    var actorInput by remember(state.actorName) { mutableStateOf(state.actorName) }
    var pinInput by remember { mutableStateOf("") }
    var currentPinInput by remember { mutableStateOf("") }
    var targetRole by remember { mutableStateOf(AppRole.EDITOR) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = if (!state.pinConfigured) "الإعداد الأول: أنشئ رمز PIN للمشرف" else "تبديل الدور / تسجيل الدخول",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                    )
                    Text(
                        text = "يُخزَّن الرمز كتجزئة مملّحة PBKDF2-SHA256 (100,000 دورة) دون أي رمز افتراضي مدمج.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = actorInput,
                        onValueChange = { actorInput = it },
                        label = { Text("اسم المستخدم / المعدِّل") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("security_actor_input")
                    )

                    if (state.pinConfigured) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(AppRole.EDITOR, AppRole.SUPERVISOR).forEach { r ->
                                FilterChip(
                                    selected = targetRole == r,
                                    onClick = { targetRole = r },
                                    label = { Text(if (r == AppRole.EDITOR) "محرّر" else "مشرف") },
                                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                                )
                            }
                        }
                    }

                    OutlinedTextField(
                        value = pinInput,
                        onValueChange = { if (it.length <= 12) pinInput = it.filter(Char::isDigit) },
                        label = { Text(if (!state.pinConfigured) "رمز PIN جديد (4–12 رقماً)" else "رمز PIN") },
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("security_pin_input")
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (!state.pinConfigured) {
                            Button(
                                onClick = {
                                    onSetupOrUpdatePin(actorInput, pinInput, null)
                                    pinInput = ""
                                },
                                modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("security_pin_setup_btn")
                            ) {
                                Icon(Icons.Default.Security, contentDescription = null)
                                Spacer(Modifier.width(6.dp))
                                Text("حفظ رمز PIN")
                            }
                        } else {
                            Button(
                                onClick = {
                                    onUnlockWithPin(targetRole, actorInput, pinInput)
                                    pinInput = ""
                                },
                                modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("security_pin_unlock_btn")
                            ) {
                                Icon(Icons.Default.LockOpen, contentDescription = null)
                                Spacer(Modifier.width(6.dp))
                                Text("فتح الدور")
                            }
                            OutlinedButton(
                                onClick = { onBiometricClick(targetRole) },
                                modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("security_bio_btn")
                            ) {
                                Icon(Icons.Default.Fingerprint, contentDescription = null)
                                Spacer(Modifier.width(6.dp))
                                Text("البصمة")
                            }
                        }
                    }
                }
            }
        }

        if (state.pinConfigured) {
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("تدوير رمز PIN", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold))
                        OutlinedTextField(
                            value = currentPinInput,
                            onValueChange = { if (it.length <= 12) currentPinInput = it.filter(Char::isDigit) },
                            label = { Text("رمز PIN الحالي") },
                            visualTransformation = PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedButton(
                            onClick = {
                                onSetupOrUpdatePin(actorInput, pinInput, currentPinInput)
                                pinInput = ""
                                currentPinInput = ""
                            },
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                        ) {
                            Text("تحديث رمز PIN بالرمز الجديد أعلاه")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AuditChainTab(
    state: SecurityUiState,
    onVerifyAudit: () -> Unit,
    onShareAudit: () -> Unit
) {
    val fmt = remember { SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US) }
    val v = state.auditVerification

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = if (v?.valid == false) MaterialTheme.colorScheme.errorContainer
                    else MaterialTheme.colorScheme.surfaceVariant
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = when {
                            v == null -> "سلسلة تدقيق غير مفحوصة"
                            v.valid -> "سلامة السلسلة: سليمة ✓ (${v.count} سجل)"
                            else -> "تنبيه: كسر في التجزئة عند السجل #${v.brokenSeq}"
                        },
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = onVerifyAudit,
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("audit_verify_btn")
                        ) {
                            Icon(Icons.Default.Verified, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text("تحقق الآن")
                        }
                        OutlinedButton(
                            onClick = onShareAudit,
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                        ) {
                            Icon(Icons.Default.Share, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text("تصدير JSON")
                        }
                    }
                }
            }
        }

        items(state.auditEntries.asReversed(), key = { it.id }) { e ->
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("#${e.seq} · ${e.action}", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold))
                        Text(e.actorRole, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                    }
                    Text("${e.actorName} — ${e.target}", style = MaterialTheme.typography.bodySmall)
                    if (e.detail.isNotBlank()) {
                        Text(e.detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text(
                        text = "${fmt.format(Date(e.timestampMs))} · sha:${e.hash.take(16)}…",
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun EncryptedBackupTab(
    state: SecurityUiState,
    onCreateBackupJson: suspend (String) -> Result<String>,
    onRestoreBackup: (String, String) -> Unit,
    onShowMessage: (String) -> Unit,
    scope: kotlinx.coroutines.CoroutineScope
) {
    val context = LocalContext.current
    var passphrase by remember { mutableStateOf("") }
    var pendingExportJson by remember { mutableStateOf<String?>(null) }

    val saveLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri ->
        val payload = pendingExportJson ?: return@rememberLauncherForActivityResult
        if (uri != null) {
            runCatching {
                context.contentResolver.openOutputStream(uri)?.use { it.write(payload.toByteArray(Charsets.UTF_8)) }
            }.onSuccess {
                onShowMessage("تم حفظ النسخة المشفّرة (.ptwenc)")
            }.onFailure {
                onShowMessage("تعذّر حفظ الملف: ${it.message}")
            }
        }
        pendingExportJson = null
    }

    val openLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            val txt = runCatching {
                context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
            }.getOrNull()
            if (txt.isNullOrBlank()) {
                onShowMessage("الملف فارغ أو غير قابل للقراءة")
            } else {
                onRestoreBackup(txt, passphrase)
            }
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("نسخ احتياطي واستعادة مشفّرة (AES-256-GCM)", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
                    Text(
                        text = "نفس صيغة الملف (.ptwenc) متوافقة بين Android والويب. الاستعادة تتطلب دور مشرف (Supervisor).",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = passphrase,
                        onValueChange = { passphrase = it },
                        label = { Text("عبارة المرور للتشفير/الفك (6 أحرف فأكثر)") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("backup_passphrase_input")
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = {
                                if (passphrase.length < 6) {
                                    onShowMessage("أدخل عبارة مرور من 6 أحرف على الأقل")
                                    return@Button
                                }
                                scope.launch {
                                    onCreateBackupJson(passphrase).fold(
                                        onSuccess = { json ->
                                            pendingExportJson = json
                                            saveLauncher.launch("dgs-zme-ptw-backup.ptwenc")
                                        },
                                        onFailure = { e -> onShowMessage("فشل التشفير: ${e.message}") }
                                    )
                                }
                            },
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("backup_export_btn")
                        ) {
                            Icon(Icons.Default.Download, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text("تصدير مشفّر")
                        }
                        OutlinedButton(
                            onClick = {
                                if (passphrase.isEmpty()) {
                                    onShowMessage("أدخل عبارة المرور المستخدمة عند التصدير")
                                    return@OutlinedButton
                                }
                                openLauncher.launch(arrayOf("*/*"))
                            },
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("backup_import_btn")
                        ) {
                            Icon(Icons.Default.Upload, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text("استعادة")
                        }
                    }
                    Text(
                        text = "قواعد نسخ أندرويد السحابي (backup_rules.xml) مفعّلة لاستبعاد ملفات التصدير المؤقتة وتفضيلات الجهاز المحلية.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun SyncAndSignedUpdateTab(
    state: SecurityUiState,
    onSaveTrustedKey: (String) -> Unit,
    onVerifySignedManifest: (String) -> Unit,
    onSaveSyncUrl: (String) -> Unit,
    onRunManualSync: () -> Unit,
    onShowMessage: (String) -> Unit
) {
    val context = LocalContext.current
    var urlInput by remember(state.syncEndpointUrl) { mutableStateOf(state.syncEndpointUrl) }
    var keyInput by remember(state.trustedPublicKeySpkiB64) { mutableStateOf(state.trustedPublicKeySpkiB64) }

    val manifestLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            val txt = runCatching {
                context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
            }.getOrNull()
            if (!txt.isNullOrBlank()) onVerifySignedManifest(txt)
            else onShowMessage("تعذّر قراءة ملف التحديث الموقّع")
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("مزامنة اختيارية (Offline-First HTTPS)", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
                    Text(
                        text = if (state.syncEndpointUrl.isBlank()) "الحالة: وضع العمل دون اتصال — لا يوجد خادم مزامنة مهيأ."
                        else "آخر مزامنة: ${if (state.lastSyncMs > 0) Date(state.lastSyncMs) else "لم تتم بعد"} · التعارضات: ${state.syncConflicts.size}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = urlInput,
                        onValueChange = { urlInput = it },
                        label = { Text("عنوان خادم المزامنة (HTTPS فقط)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("sync_url_input")
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = { onSaveSyncUrl(urlInput) },
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                        ) { Text("حفظ الرابط") }
                        Button(
                            onClick = onRunManualSync,
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("sync_now_btn")
                        ) {
                            Icon(Icons.Default.Sync, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text("مزامنة الآن")
                        }
                    }
                }
            }
        }

        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("تحديث plant_data.json الموقّع (ECDSA P-256)", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
                    Text("الإصدار الحالي: ${state.datasetVersion}", style = MaterialTheme.typography.bodySmall)
                    OutlinedTextField(
                        value = keyInput,
                        onValueChange = { keyInput = it },
                        label = { Text("المفتاح العام الموثوق (X.509 SPKI Base64)") },
                        maxLines = 3,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = { onSaveTrustedKey(keyInput) },
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                        ) { Text("حفظ المفتاح") }
                        Button(
                            onClick = { manifestLauncher.launch(arrayOf("application/json", "*/*")) },
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("import_signed_manifest_btn")
                        ) {
                            Icon(Icons.Default.VerifiedUser, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text("استيراد تحديث موقّع")
                        }
                    }
                }
            }
        }
    }
}
