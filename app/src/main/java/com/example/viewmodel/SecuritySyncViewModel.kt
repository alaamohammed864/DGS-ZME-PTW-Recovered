package com.example.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.security.SecurityEngine
import com.example.core.security.SecurityEngine.AppRole
import com.example.core.security.SecurityEngine.AuditChainEntry
import com.example.core.security.SecurityEngine.AuditChainVerification
import com.example.core.security.SecurityEngine.EncryptedBackupEnvelope
import com.example.core.security.SecurityEngine.SyncConflict
import com.example.data.local.PtwLocalStore
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import javax.inject.Inject

data class SecurityUiState(
    val activeRole: AppRole = AppRole.VIEWER,
    val actorName: String = "",
    val pinConfigured: Boolean = false,
    val failedPinAttempts: Int = 0,
    val lockoutUntilMs: Long = 0L,
    val deviceId: String = "",
    val auditEntries: List<AuditChainEntry> = emptyList(),
    val auditVerification: AuditChainVerification? = null,
    val trustedPublicKeySpkiB64: String = "",
    val datasetVersion: String = "1.0.0",
    val syncEndpointUrl: String = "",
    val lastSyncMs: Long = 0L,
    val syncConflicts: List<SyncConflict> = emptyList(),
    val isBusy: Boolean = false,
    val lastMessage: String? = null
)

@HiltViewModel
class SecuritySyncViewModel @Inject constructor(
    private val store: PtwLocalStore
) : ViewModel() {

    private val _state = MutableStateFlow(SecurityUiState())
    val state: StateFlow<SecurityUiState> = _state.asStateFlow()

    init {
        refresh()
    }

    fun consumeMessage() {
        _state.update { it.copy(lastMessage = null) }
    }

    fun refresh() {
        viewModelScope.launch {
            val cfg = store.loadSecurityConfig()
            val chain = store.loadAuditChain()
            val verification = SecurityEngine.verifyAuditChain(chain)
            val conflicts = parseConflicts(cfg.syncConflictsJson)
            _state.update {
                it.copy(
                    actorName = cfg.actorName,
                    pinConfigured = cfg.pinHash != null,
                    deviceId = cfg.deviceId,
                    auditEntries = chain,
                    auditVerification = verification,
                    trustedPublicKeySpkiB64 = cfg.trustedPublicKeySpkiB64,
                    datasetVersion = cfg.datasetVersion,
                    syncEndpointUrl = cfg.syncEndpointUrl,
                    lastSyncMs = cfg.lastSyncMs,
                    syncConflicts = conflicts
                )
            }
        }
    }

    fun setupOrUpdatePin(actorName: String, newPin: String, currentPin: String? = null) {
        if (!SecurityEngine.isValidPin(newPin)) {
            _state.update { it.copy(lastMessage = "رمز PIN يجب أن يكون 4 إلى 12 رقماً") }
            return
        }
        viewModelScope.launch {
            val cfg = store.loadSecurityConfig()
            if (cfg.pinHash != null) {
                val ok = SecurityEngine.verifyPinPbkdf2(currentPin.orEmpty(), cfg.pinHash)
                if (!ok) {
                    _state.update { it.copy(lastMessage = "رمز PIN الحالي غير صحيح") }
                    return@launch
                }
            }
            val hashed = withContext(Dispatchers.Default) {
                SecurityEngine.hashPinPbkdf2(newPin)
            }
            store.savePinHash(hashed)
            val cleanName = actorName.trim().ifBlank { "Supervisor" }
            store.saveActorName(cleanName)
            val role = if (cfg.pinHash == null) AppRole.SUPERVISOR else _state.value.activeRole
            store.appendAuditEntry(
                actorName = cleanName,
                actorRole = role,
                action = if (cfg.pinHash == null) "PIN_BOOTSTRAP" else "PIN_UPDATED",
                target = "security",
                detail = if (cfg.pinHash == null) "Initial supervisor PIN configured" else "PIN rotated"
            )
            _state.update {
                it.copy(
                    pinConfigured = true,
                    actorName = cleanName,
                    activeRole = role,
                    failedPinAttempts = 0,
                    lockoutUntilMs = 0L,
                    lastMessage = "تم حفظ رمز PIN وتفعيل الصلاحيات بنجاح"
                )
            }
            refresh()
        }
    }

    fun unlockRoleWithPin(targetRole: AppRole, actorName: String, pin: String) {
        if (targetRole == AppRole.VIEWER) {
            lockToViewer()
            return
        }
        val now = System.currentTimeMillis()
        if (now < _state.value.lockoutUntilMs) {
            val sec = ((_state.value.lockoutUntilMs - now) / 1000L).coerceAtLeast(1L)
            _state.update { it.copy(lastMessage = "محاولات خاطئة متكررة — انتظر $sec ثانية") }
            return
        }
        viewModelScope.launch {
            val cfg = store.loadSecurityConfig()
            if (cfg.pinHash == null) {
                _state.update { it.copy(lastMessage = "أنشئ رمز PIN أولاً عبر نموذج الإعداد") }
                return@launch
            }
            val ok = withContext(Dispatchers.Default) {
                SecurityEngine.verifyPinPbkdf2(pin, cfg.pinHash)
            }
            if (!ok) {
                val fails = _state.value.failedPinAttempts + 1
                val lockout = if (fails >= 5) System.currentTimeMillis() + 30_000L else 0L
                store.appendAuditEntry(
                    actorName = actorName.ifBlank { cfg.actorName.ifBlank { "Unknown" } },
                    actorRole = _state.value.activeRole,
                    action = "AUTH_FAILED",
                    target = targetRole.code,
                    detail = "Attempt #$fails"
                )
                _state.update {
                    it.copy(
                        failedPinAttempts = fails,
                        lockoutUntilMs = lockout,
                        lastMessage = if (lockout > 0L) "تم القفل المؤقت 30 ثانية بعد 5 محاولات خاطئة" else "رمز PIN غير صحيح"
                    )
                }
                refresh()
                return@launch
            }
            val cleanName = actorName.trim().ifBlank { cfg.actorName.ifBlank { targetRole.code } }
            store.saveActorName(cleanName)
            store.appendAuditEntry(
                actorName = cleanName,
                actorRole = targetRole,
                action = "ROLE_UNLOCK",
                target = targetRole.code,
                detail = "Unlocked via PBKDF2 PIN"
            )
            _state.update {
                it.copy(
                    activeRole = targetRole,
                    actorName = cleanName,
                    failedPinAttempts = 0,
                    lockoutUntilMs = 0L,
                    lastMessage = "تم التبديل إلى دور: ${targetRole.labelAr}"
                )
            }
            refresh()
        }
    }

    fun unlockRoleViaBiometric(targetRole: AppRole) {
        viewModelScope.launch {
            val cfg = store.loadSecurityConfig()
            val cleanName = cfg.actorName.ifBlank { targetRole.code }
            store.appendAuditEntry(
                actorName = cleanName,
                actorRole = targetRole,
                action = "ROLE_UNLOCK_BIO",
                target = targetRole.code,
                detail = "Unlocked via Android Biometric/Credential prompt"
            )
            _state.update {
                it.copy(
                    activeRole = targetRole,
                    actorName = cleanName,
                    failedPinAttempts = 0,
                    lockoutUntilMs = 0L,
                    lastMessage = "تم التوثيق البيومتري وتفعيل دور: ${targetRole.labelAr}"
                )
            }
            refresh()
        }
    }

    fun lockToViewer() {
        viewModelScope.launch {
            val prev = _state.value
            store.appendAuditEntry(
                actorName = prev.actorName.ifBlank { "User" },
                actorRole = AppRole.VIEWER,
                action = "ROLE_LOCK",
                target = "VIEWER",
                detail = "Downgraded session to read-only"
            )
            _state.update { it.copy(activeRole = AppRole.VIEWER, lastMessage = "تم قفل الجلسة إلى وضع المشاهد (قراءة فقط)") }
            refresh()
        }
    }

    fun verifyAuditChainNow() {
        viewModelScope.launch {
            val chain = store.loadAuditChain()
            val result = SecurityEngine.verifyAuditChain(chain)
            _state.update {
                it.copy(
                    auditEntries = chain,
                    auditVerification = result,
                    lastMessage = if (result.valid) {
                        "سلسلة التدقيق سليمة (${result.count} سجل)"
                    } else {
                        "تنبيه! كسر في سلسلة التجزئة عند السجل #${result.brokenSeq}"
                    }
                )
            }
        }
    }

    fun exportAuditChainJson(): String {
        val arr = JSONArray()
        _state.value.auditEntries.forEach { e ->
            arr.put(
                JSONObject()
                    .put("id", e.id)
                    .put("seq", e.seq)
                    .put("timestampMs", e.timestampMs)
                    .put("actorName", e.actorName)
                    .put("actorRole", e.actorRole)
                    .put("action", e.action)
                    .put("target", e.target)
                    .put("detail", e.detail)
                    .put("prevHash", e.prevHash)
                    .put("hash", e.hash)
            )
        }
        return arr.toString(2)
    }

    // Item 43: AES-256-GCM Encrypted Backup & Restore
    suspend fun createEncryptedBackupEnvelopeJson(passphrase: String): Result<String> {
        return runCatching {
            val plain = store.exportBackupPayloadJson()
            val env = withContext(Dispatchers.Default) {
                SecurityEngine.encryptBackupAesGcm(plain, passphrase, System.currentTimeMillis())
            }
            val json = JSONObject()
                .put("format", env.format)
                .put("version", env.version)
                .put("kdf", env.kdf)
                .put("iterations", env.iterations)
                .put("saltB64", env.saltB64)
                .put("ivB64", env.ivB64)
                .put("cipherB64", env.cipherB64)
                .put("createdAtMs", env.createdAtMs)
                .toString(2)
            store.appendAuditEntry(
                actorName = _state.value.actorName.ifBlank { "User" },
                actorRole = _state.value.activeRole,
                action = "BACKUP_EXPORT",
                target = "encrypted_backup",
                detail = "AES-256-GCM backup created"
            )
            refresh()
            json
        }
    }

    fun restoreEncryptedBackup(envelopeJson: String, passphrase: String) {
        if (!_state.value.activeRole.canApprove) {
            _state.update { it.copy(lastMessage = "استعادة النسخة الاحتياطية تتطلب دور مشرف (Supervisor)") }
            return
        }
        viewModelScope.launch {
            _state.update { it.copy(isBusy = true) }
            val result = runCatching {
                val o = JSONObject(envelopeJson)
                val env = EncryptedBackupEnvelope(
                    format = o.getString("format"),
                    version = o.getInt("version"),
                    kdf = o.optString("kdf", "PBKDF2-SHA256"),
                    iterations = o.optInt("iterations", SecurityEngine.PBKDF2_ITERATIONS),
                    saltB64 = o.getString("saltB64"),
                    ivB64 = o.getString("ivB64"),
                    cipherB64 = o.getString("cipherB64"),
                    createdAtMs = o.optLong("createdAtMs", 0L)
                )
                val plain = withContext(Dispatchers.Default) {
                    SecurityEngine.decryptBackupAesGcm(env, passphrase)
                }
                val count = store.importBackupPayloadJson(plain)
                store.appendAuditEntry(
                    actorName = _state.value.actorName.ifBlank { "Supervisor" },
                    actorRole = _state.value.activeRole,
                    action = "BACKUP_RESTORE",
                    target = "encrypted_backup",
                    detail = "Restored $count records"
                )
                count
            }
            _state.update {
                it.copy(
                    isBusy = false,
                    lastMessage = result.fold(
                        onSuccess = { c -> "تم فك التشفير واستعادة $c سجل بنجاح" },
                        onFailure = { e -> "فشل استعادة النسخة: ${e.message}" }
                    )
                )
            }
            refresh()
        }
    }

    // Item 42: Trusted Signer Key & Signed Remote Dataset Verification
    fun saveTrustedPublicKey(spkiB64: String) {
        if (!_state.value.activeRole.canApprove) {
            _state.update { it.copy(lastMessage = "تعديل المفتاح العام الموثوق يتطلب دور مشرف") }
            return
        }
        viewModelScope.launch {
            store.saveTrustedPublicKey(spkiB64)
            store.appendAuditEntry(
                actorName = _state.value.actorName.ifBlank { "Supervisor" },
                actorRole = _state.value.activeRole,
                action = "TRUSTED_KEY_SET",
                target = "ecdsa_p256",
                detail = if (spkiB64.isBlank()) "Cleared" else "Updated SPKI key (${spkiB64.length} chars)"
            )
            _state.update { it.copy(lastMessage = "تم حفظ المفتاح العام الموثوق") }
            refresh()
        }
    }

    fun verifyAndApplySignedManifest(manifestJson: String) {
        if (!_state.value.activeRole.canApprove) {
            _state.update { it.copy(lastMessage = "تطبيق تحديث موقّع للبيانات يتطلب دور مشرف") }
            return
        }
        viewModelScope.launch {
            _state.update { it.copy(isBusy = true) }
            val outcome = runCatching {
                val cfg = store.loadSecurityConfig()
                val m = JSONObject(manifestJson)
                val schemaVer = m.getString("schemaVersion")
                val dsVer = m.getString("datasetVersion")
                val issuedAt = m.getString("issuedAt")
                val sha = m.getString("payloadSha256")
                val sig = m.getString("signatureDerB64")
                val payloadJson = m.getString("payloadJson")
                val res = withContext(Dispatchers.Default) {
                    SecurityEngine.verifySignedDataset(
                        schemaVersion = schemaVer,
                        datasetVersion = dsVer,
                        issuedAt = issuedAt,
                        payloadJson = payloadJson,
                        expectedSha256 = sha,
                        signatureDerB64 = sig,
                        trustedPublicKeySpkiB64 = cfg.trustedPublicKeySpkiB64,
                        currentDatasetVersion = cfg.datasetVersion
                    )
                }
                if (res.valid) {
                    store.saveRemoteDatasetVersion(dsVer, payloadJson)
                    store.appendAuditEntry(
                        actorName = _state.value.actorName.ifBlank { "Supervisor" },
                        actorRole = _state.value.activeRole,
                        action = "DATASET_UPDATE_OK",
                        target = dsVer,
                        detail = "Verified ECDSA P-256 + SHA-256"
                    )
                } else {
                    store.appendAuditEntry(
                        actorName = _state.value.actorName.ifBlank { "Supervisor" },
                        actorRole = _state.value.activeRole,
                        action = "DATASET_UPDATE_REJECTED",
                        target = dsVer,
                        detail = res.reason
                    )
                }
                res
            }
            _state.update {
                it.copy(
                    isBusy = false,
                    lastMessage = outcome.fold(
                        onSuccess = { r ->
                            if (r.valid) "تم التحقق من التوقيع وتحديث الإصدار إلى ${r.datasetVersion}"
                            else "رُفض التحديث: ${r.reason}"
                        },
                        onFailure = { e -> "بيان التحديث غير صالح: ${e.message}" }
                    )
                )
            }
            refresh()
        }
    }

    // Item 41: Offline-First HTTPS Sync Endpoint
    fun saveSyncUrl(url: String) {
        val trimmed = url.trim()
        if (trimmed.isNotEmpty()) {
            val (ok, reason) = SecurityEngine.validateHttpsUrl(trimmed)
            if (!ok) {
                _state.update { it.copy(lastMessage = "رابط المزامنة مرفوض: $reason") }
                return
            }
        }
        viewModelScope.launch {
            store.saveSyncConfig(trimmed)
            _state.update { it.copy(syncEndpointUrl = trimmed, lastMessage = "تم حفظ رابط المزامنة الآمن (HTTPS)") }
        }
    }

    fun runManualSync() {
        val url = _state.value.syncEndpointUrl.trim()
        if (url.isEmpty()) {
            _state.update { it.copy(lastMessage = "وضع العمل دون اتصال — لم يُضبط خادم مزامنة HTTPS بعد") }
            return
        }
        val (valid, reason) = SecurityEngine.validateHttpsUrl(url)
        if (!valid) {
            _state.update { it.copy(lastMessage = "رابط غير مسموح: $reason") }
            return
        }
        viewModelScope.launch {
            _state.update { it.copy(isBusy = true) }
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val cfg = store.loadSecurityConfig()
                    val base = url.trimEnd('/')
                    val pullUrl = URL("$base/sync/pull?since=${cfg.lastSyncMs}&deviceId=${cfg.deviceId}")
                    val conn = (pullUrl.openConnection() as HttpURLConnection).apply {
                        requestMethod = "GET"
                        connectTimeout = 8_000
                        readTimeout = 8_000
                        setRequestProperty("Accept", "application/json")
                    }
                    val code = conn.responseCode
                    if (code !in 200..299) {
                        error("HTTP $code")
                    }
                    val body = conn.inputStream.bufferedReader().use { it.readText() }
                    val json = JSONObject(body)
                    val remoteArr = json.optJSONArray("records") ?: JSONArray()
                    val remoteRecords = List(remoteArr.length()) { i ->
                        val o = remoteArr.getJSONObject(i)
                        SecurityEngine.SyncRecord(
                            id = o.getString("id"),
                            entityType = o.getString("entityType"),
                            updatedAtMs = o.getLong("updatedAtMs"),
                            actorRole = o.optString("actorRole", "VIEWER"),
                            deviceId = o.optString("deviceId", "remote"),
                            deleted = o.optBoolean("deleted", false),
                            payloadJson = o.optString("payloadJson", "{}")
                        )
                    }
                    val mergeRes = SecurityEngine.mergeSyncRecords(emptyList(), remoteRecords)
                    val now = json.optLong("serverTimeMs", System.currentTimeMillis())
                    val conflictsArr = JSONArray().apply {
                        mergeRes.conflicts.forEach { c ->
                            put(
                                JSONObject()
                                    .put("id", c.id)
                                    .put("entityType", c.entityType)
                                    .put("winnerDeviceId", c.winnerDeviceId)
                                    .put("loserDeviceId", c.loserDeviceId)
                                    .put("winnerUpdatedAtMs", c.winnerUpdatedAtMs)
                                    .put("loserUpdatedAtMs", c.loserUpdatedAtMs)
                                    .put("losingPayloadJson", c.losingPayloadJson)
                                    .put("reason", c.reason)
                            )
                        }
                    }
                    store.saveSyncConfig(url, now, conflictsArr.toString())
                    store.appendAuditEntry(
                        actorName = _state.value.actorName.ifBlank { "User" },
                        actorRole = _state.value.activeRole,
                        action = "SYNC_PULL",
                        target = base,
                        detail = "Pulled ${remoteRecords.size} records, conflicts=${mergeRes.conflicts.size}"
                    )
                    Pair(remoteRecords.size, mergeRes.conflicts.size)
                }
            }
            _state.update {
                it.copy(
                    isBusy = false,
                    lastMessage = result.fold(
                        onSuccess = { (pulled, conf) -> "تمت المزامنة: $pulled سجل، تعارضات: $conf" },
                        onFailure = { e -> "تعذّر الاتصال بخادم المزامنة: ${e.message}" }
                    )
                )
            }
            refresh()
        }
    }

    private fun parseConflicts(raw: String): List<SyncConflict> {
        return runCatching {
            val arr = JSONArray(raw)
            List(arr.length()) { i ->
                val o = arr.getJSONObject(i)
                SyncConflict(
                    id = o.optString("id"),
                    entityType = o.optString("entityType"),
                    winnerDeviceId = o.optString("winnerDeviceId"),
                    loserDeviceId = o.optString("loserDeviceId"),
                    winnerUpdatedAtMs = o.optLong("winnerUpdatedAtMs"),
                    loserUpdatedAtMs = o.optLong("loserUpdatedAtMs"),
                    losingPayloadJson = o.optString("losingPayloadJson"),
                    reason = o.optString("reason")
                )
            }
        }.getOrDefault(emptyList())
    }
}
