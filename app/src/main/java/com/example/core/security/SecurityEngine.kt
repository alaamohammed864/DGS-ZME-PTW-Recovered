package com.example.core.security

import java.net.InetAddress
import java.net.URI
import java.nio.charset.StandardCharsets
import java.security.KeyFactory
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.Signature
import java.security.spec.X509EncodedKeySpec
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Pure Kotlin/JVM security, hash-chain audit, encrypted backup (AES-256-GCM),
 * signed dataset verification (ECDSA P-256), and offline-first sync conflict engine.
 * Interoperable byte-for-byte with web/js/core/security.js.
 */
object SecurityEngine {
    const val GENESIS_HASH = "0000000000000000000000000000000000000000000000000000000000000000"
    const val PBKDF2_ITERATIONS = 100_000
    const val BACKUP_FORMAT = "dgs-zme-ptw-backup"
    const val BACKUP_VERSION = 1

    private val secureRandom = SecureRandom()

    // ------------------------------------------------------------------
    // Item 39: Roles & Actor Attribution
    // ------------------------------------------------------------------

    enum class AppRole(
        val code: String,
        val labelAr: String,
        val labelEn: String,
        val rank: Int
    ) {
        VIEWER("VIEWER", "مشاهد (قراءة فقط)", "Viewer (Read-only)", 0),
        EDITOR("EDITOR", "محرّر (ميداني)", "Editor (Field)", 1),
        SUPERVISOR("SUPERVISOR", "مشرف (اعتماد وأمان)", "Supervisor (Approve & Security)", 2);

        val canEdit: Boolean get() = rank >= EDITOR.rank
        val canApprove: Boolean get() = rank >= SUPERVISOR.rank
        val canManageSecurity: Boolean get() = rank >= SUPERVISOR.rank

        companion object {
            fun fromCode(code: String?): AppRole =
                entries.firstOrNull { it.code.equals(code?.trim(), ignoreCase = true) } ?: VIEWER
        }
    }

    data class PinHashRecord(
        val saltB64: String,
        val hashB64: String,
        val iterations: Int = PBKDF2_ITERATIONS
    )

    fun isValidPin(pin: String): Boolean {
        val trimmed = pin.trim()
        return trimmed.length in 4..12 && trimmed.all { it.isDigit() }
    }

    fun hashPinPbkdf2(pin: String, saltBytes: ByteArray? = null, iterations: Int = PBKDF2_ITERATIONS): PinHashRecord {
        require(isValidPin(pin)) { "PIN must be 4-12 digits" }
        val salt = saltBytes ?: ByteArray(16).also { secureRandom.nextBytes(it) }
        val derived = pbkdf2(pin.trim(), salt, iterations, 256)
        return PinHashRecord(
            saltB64 = b64Encode(salt),
            hashB64 = b64Encode(derived),
            iterations = iterations
        )
    }

    fun verifyPinPbkdf2(pin: String, record: PinHashRecord?): Boolean {
        if (record == null || !isValidPin(pin)) return false
        return runCatching {
            val salt = b64Decode(record.saltB64)
            val expected = b64Decode(record.hashB64)
            val actual = pbkdf2(pin.trim(), salt, record.iterations.coerceAtLeast(10_000), expected.size * 8)
            constantTimeEquals(actual, expected)
        }.getOrDefault(false)
    }

    // ------------------------------------------------------------------
    // Item 40: Append-only SHA-256 Hash-Chain Audit Log
    // ------------------------------------------------------------------

    data class AuditChainEntry(
        val id: String,
        val seq: Long,
        val timestampMs: Long,
        val actorName: String,
        val actorRole: String,
        val action: String,
        val target: String,
        val detail: String,
        val prevHash: String,
        val hash: String
    )

    data class AuditChainVerification(
        val valid: Boolean,
        val count: Int,
        val brokenSeq: Long? = null,
        val expectedHash: String? = null,
        val actualHash: String? = null
    )

    fun canonicalAuditPayload(
        seq: Long,
        timestampMs: Long,
        actorName: String,
        actorRole: String,
        action: String,
        target: String,
        detail: String,
        prevHash: String
    ): String {
        return "$seq|$timestampMs|${actorName.trim()}|${actorRole.trim()}|${action.trim()}|${target.trim()}|${detail.trim()}|$prevHash"
    }

    fun sha256Hex(text: String): String = sha256Hex(text.toByteArray(StandardCharsets.UTF_8))

    fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        val sb = StringBuilder(digest.size * 2)
        for (b in digest) {
            sb.append(((b.toInt() ushr 4) and 0xF).toString(16))
            sb.append((b.toInt() and 0xF).toString(16))
        }
        return sb.toString()
    }

    fun computeEntryHash(entry: AuditChainEntry): String =
        sha256Hex(
            canonicalAuditPayload(
                seq = entry.seq,
                timestampMs = entry.timestampMs,
                actorName = entry.actorName,
                actorRole = entry.actorRole,
                action = entry.action,
                target = entry.target,
                detail = entry.detail,
                prevHash = entry.prevHash
            )
        )

    fun appendAuditEntry(
        existing: List<AuditChainEntry>,
        id: String,
        actorName: String,
        actorRole: AppRole,
        action: String,
        target: String,
        detail: String,
        timestampMs: Long
    ): AuditChainEntry {
        val last = existing.maxByOrNull { it.seq }
        val seq = (last?.seq ?: 0L) + 1L
        val prevHash = last?.hash ?: GENESIS_HASH
        val cleanActor = actorName.trim().ifBlank { "Anonymous" }
        val hash = sha256Hex(
            canonicalAuditPayload(
                seq = seq,
                timestampMs = timestampMs,
                actorName = cleanActor,
                actorRole = actorRole.code,
                action = action,
                target = target,
                detail = detail,
                prevHash = prevHash
            )
        )
        return AuditChainEntry(
            id = id,
            seq = seq,
            timestampMs = timestampMs,
            actorName = cleanActor,
            actorRole = actorRole.code,
            action = action.trim(),
            target = target.trim(),
            detail = detail.trim(),
            prevHash = prevHash,
            hash = hash
        )
    }

    fun verifyAuditChain(entries: List<AuditChainEntry>): AuditChainVerification {
        val ordered = entries.sortedBy { it.seq }
        var expectedPrev = GENESIS_HASH
        for ((index, entry) in ordered.withIndex()) {
            val expectedSeq = (index + 1).toLong()
            if (entry.seq != expectedSeq || entry.prevHash != expectedPrev) {
                return AuditChainVerification(
                    valid = false,
                    count = ordered.size,
                    brokenSeq = entry.seq,
                    expectedHash = expectedPrev,
                    actualHash = entry.prevHash
                )
            }
            val expectedHash = computeEntryHash(entry)
            if (entry.hash != expectedHash) {
                return AuditChainVerification(
                    valid = false,
                    count = ordered.size,
                    brokenSeq = entry.seq,
                    expectedHash = expectedHash,
                    actualHash = entry.hash
                )
            }
            expectedPrev = entry.hash
        }
        return AuditChainVerification(valid = true, count = ordered.size)
    }

    // ------------------------------------------------------------------
    // Item 43: Encrypted Backup & Restore (AES-256-GCM + PBKDF2-SHA256)
    // ------------------------------------------------------------------

    data class EncryptedBackupEnvelope(
        val format: String = BACKUP_FORMAT,
        val version: Int = BACKUP_VERSION,
        val kdf: String = "PBKDF2-SHA256",
        val iterations: Int = PBKDF2_ITERATIONS,
        val saltB64: String,
        val ivB64: String,
        val cipherB64: String,
        val createdAtMs: Long
    )

    fun encryptBackupAesGcm(
        plaintextJson: String,
        passphrase: String,
        createdAtMs: Long,
        iterations: Int = PBKDF2_ITERATIONS
    ): EncryptedBackupEnvelope {
        require(passphrase.length >= 6) { "Passphrase must be at least 6 characters" }
        val salt = ByteArray(16).also { secureRandom.nextBytes(it) }
        val iv = ByteArray(12).also { secureRandom.nextBytes(it) }
        val keyBytes = pbkdf2(passphrase, salt, iterations, 256)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(keyBytes, "AES"), GCMParameterSpec(128, iv))
        val cipherBytes = cipher.doFinal(plaintextJson.toByteArray(StandardCharsets.UTF_8))
        return EncryptedBackupEnvelope(
            iterations = iterations,
            saltB64 = b64Encode(salt),
            ivB64 = b64Encode(iv),
            cipherB64 = b64Encode(cipherBytes),
            createdAtMs = createdAtMs
        )
    }

    fun decryptBackupAesGcm(envelope: EncryptedBackupEnvelope, passphrase: String): String {
        require(envelope.format == BACKUP_FORMAT && envelope.version == BACKUP_VERSION) {
            "Unsupported backup envelope format"
        }
        require(passphrase.isNotEmpty()) { "Passphrase required" }
        val salt = b64Decode(envelope.saltB64)
        val iv = b64Decode(envelope.ivB64)
        val cipherBytes = b64Decode(envelope.cipherB64)
        val keyBytes = pbkdf2(passphrase, salt, envelope.iterations.coerceAtLeast(10_000), 256)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(keyBytes, "AES"), GCMParameterSpec(128, iv))
        val plain = cipher.doFinal(cipherBytes)
        return String(plain, StandardCharsets.UTF_8)
    }

    // ------------------------------------------------------------------
    // Item 42: Signed Remote plant_data.json Verification (ECDSA P-256)
    // ------------------------------------------------------------------

    data class SignedDatasetResult(
        val valid: Boolean,
        val reason: String,
        val datasetVersion: String = "",
        val computedSha256: String = ""
    )

    fun compareSemver(a: String, b: String): Int {
        val pa = a.trim().split(".").map { it.toIntOrNull() ?: 0 }
        val pb = b.trim().split(".").map { it.toIntOrNull() ?: 0 }
        val maxLen = maxOf(pa.size, pb.size)
        for (i in 0 until maxLen) {
            val va = pa.getOrElse(i) { 0 }
            val vb = pb.getOrElse(i) { 0 }
            if (va != vb) return va.compareTo(vb)
        }
        return 0
    }

    /**
     * Verifies SHA-256 digest and ECDSA P-256 (SPKI X.509) signature over:
     * "$schemaVersion|$datasetVersion|$issuedAt|$payloadSha256".
     */
    fun verifySignedDataset(
        schemaVersion: String,
        datasetVersion: String,
        issuedAt: String,
        payloadJson: String,
        expectedSha256: String,
        signatureDerB64: String,
        trustedPublicKeySpkiB64: String,
        currentDatasetVersion: String
    ): SignedDatasetResult {
        if (trustedPublicKeySpkiB64.isBlank()) {
            return SignedDatasetResult(false, "Trusted public key is not configured")
        }
        if (signatureDerB64.isBlank() || expectedSha256.isBlank()) {
            return SignedDatasetResult(false, "Manifest is missing signature or digest")
        }
        if (compareSemver(datasetVersion, currentDatasetVersion) < 0) {
            return SignedDatasetResult(false, "Rejected downgrade version ($datasetVersion < $currentDatasetVersion)")
        }
        val actualSha = sha256Hex(payloadJson)
        if (!actualSha.equals(expectedSha256.trim(), ignoreCase = true)) {
            return SignedDatasetResult(false, "Payload SHA-256 mismatch", datasetVersion, actualSha)
        }
        val signedMessage = "$schemaVersion|$datasetVersion|$issuedAt|${actualSha.lowercase()}"
        val sigOk = runCatching {
            val pubKeyBytes = b64Decode(trustedPublicKeySpkiB64)
            val keySpec = X509EncodedKeySpec(pubKeyBytes)
            val pubKey = KeyFactory.getInstance("EC").generatePublic(keySpec)
            val sig = Signature.getInstance("SHA256withECDSA")
            sig.initVerify(pubKey)
            sig.update(signedMessage.toByteArray(StandardCharsets.UTF_8))
            sig.verify(b64Decode(signatureDerB64))
        }.getOrDefault(false)

        return if (sigOk) {
            SignedDatasetResult(true, "Signature and SHA-256 verified", datasetVersion, actualSha)
        } else {
            SignedDatasetResult(false, "Invalid ECDSA P-256 signature", datasetVersion, actualSha)
        }
    }

    // ------------------------------------------------------------------
    // Item 41: Offline-First Sync Contract & Deterministic Conflict Resolution
    // ------------------------------------------------------------------

    data class SyncRecord(
        val id: String,
        val entityType: String,
        val updatedAtMs: Long,
        val actorRole: String,
        val deviceId: String,
        val deleted: Boolean = false,
        val payloadJson: String
    )

    data class SyncConflict(
        val id: String,
        val entityType: String,
        val winnerDeviceId: String,
        val loserDeviceId: String,
        val winnerUpdatedAtMs: Long,
        val loserUpdatedAtMs: Long,
        val losingPayloadJson: String,
        val reason: String
    )

    data class SyncMergeResult(
        val merged: List<SyncRecord>,
        val conflicts: List<SyncConflict>
    )

    fun mergeSyncRecords(local: List<SyncRecord>, remote: List<SyncRecord>): SyncMergeResult {
        val map = LinkedHashMap<String, SyncRecord>()
        val conflicts = mutableListOf<SyncConflict>()
        local.forEach { map[keyOf(it)] = it }

        for (rem in remote) {
            val k = keyOf(rem)
            val loc = map[k]
            if (loc == null) {
                map[k] = rem
                continue
            }
            if (loc.payloadJson == rem.payloadJson && loc.deleted == rem.deleted) {
                if (rem.updatedAtMs > loc.updatedAtMs) map[k] = rem
                continue
            }
            val locRole = AppRole.fromCode(loc.actorRole).rank
            val remRole = AppRole.fromCode(rem.actorRole).rank
            val (winner, loser, reason) = when {
                rem.updatedAtMs > loc.updatedAtMs -> Triple(rem, loc, "Newer timestamp (LWW)")
                loc.updatedAtMs > rem.updatedAtMs -> Triple(loc, rem, "Newer timestamp (LWW)")
                remRole > locRole -> Triple(rem, loc, "Supervisor priority tie-break")
                locRole > remRole -> Triple(loc, rem, "Supervisor priority tie-break")
                rem.deviceId >= loc.deviceId -> Triple(rem, loc, "Deterministic deviceId tie-break")
                else -> Triple(loc, rem, "Deterministic deviceId tie-break")
            }
            map[k] = winner
            conflicts.add(
                SyncConflict(
                    id = winner.id,
                    entityType = winner.entityType,
                    winnerDeviceId = winner.deviceId,
                    loserDeviceId = loser.deviceId,
                    winnerUpdatedAtMs = winner.updatedAtMs,
                    loserUpdatedAtMs = loser.updatedAtMs,
                    losingPayloadJson = loser.payloadJson,
                    reason = reason
                )
            )
        }
        return SyncMergeResult(map.values.sortedBy { it.updatedAtMs }, conflicts)
    }

    private fun keyOf(r: SyncRecord) = "${r.entityType}:${r.id}"

    /**
     * Validates outbound HTTPS URLs to prevent cleartext transport and SSRF
     * against loopback, private RFC1918, or cloud metadata hosts.
     */
    fun validateHttpsUrl(rawUrl: String): Pair<Boolean, String> {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) return false to "URL is empty"
        val uri = runCatching { URI(trimmed) }.getOrNull() ?: return false to "Malformed URL"
        if (!uri.scheme.equals("https", ignoreCase = true)) {
            return false to "Only HTTPS URLs are permitted"
        }
        val host = uri.host?.lowercase()?.trim() ?: return false to "URL host is missing"
        if (host == "localhost" || host.endsWith(".local") || host == "169.254.169.254" || host == "::1") {
            return false to "Local or metadata hosts are blocked"
        }
        if (isPrivateOrLoopbackHost(host)) {
            return false to "Private network IP addresses are blocked"
        }
        return true to "OK"
    }

    private fun isPrivateOrLoopbackHost(host: String): Boolean {
        val ipv4 = Regex("""^(\d{1,3})\.(\d{1,3})\.(\d{1,3})\.(\d{1,3})$""").matchEntire(host)
        if (ipv4 != null) {
            val o = ipv4.groupValues.drop(1).mapNotNull { it.toIntOrNull() }
            if (o.size != 4 || o.any { it !in 0..255 }) return true
            return o[0] == 10 ||
                o[0] == 127 ||
                o[0] == 0 ||
                (o[0] == 169 && o[1] == 254) ||
                (o[0] == 172 && o[1] in 16..31) ||
                (o[0] == 192 && o[1] == 168)
        }
        return runCatching {
            val addr = InetAddress.getByName(host)
            addr.isLoopbackAddress || addr.isSiteLocalAddress || addr.isLinkLocalAddress
        }.getOrDefault(false)
    }

    // ------------------------------------------------------------------
    // Internal crypto helpers
    // ------------------------------------------------------------------

    private fun pbkdf2(secret: String, salt: ByteArray, iterations: Int, bitLen: Int): ByteArray {
        val spec = PBEKeySpec(secret.toCharArray(), salt, iterations, bitLen)
        return try {
            SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }

    private fun constantTimeEquals(a: ByteArray, b: ByteArray): Boolean {
        if (a.size != b.size) return false
        var diff = 0
        for (i in a.indices) diff = diff or (a[i].toInt() xor b[i].toInt())
        return diff == 0
    }

    private fun b64Encode(bytes: ByteArray): String = Base64.getEncoder().encodeToString(bytes)
    private fun b64Decode(str: String): ByteArray = Base64.getDecoder().decode(str.trim())
}
