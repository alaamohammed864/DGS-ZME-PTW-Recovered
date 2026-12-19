package com.example.core.security

import org.junit.Assert.*
import org.junit.Test
import java.security.KeyPairGenerator
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import java.util.Base64

class SecurityPhaseETest {

    @Test
    fun pinHashingUsesSaltAndVerifiesConstantly() {
        val r1 = SecurityEngine.hashPinPbkdf2("4829", iterations = 10_000)
        val r2 = SecurityEngine.hashPinPbkdf2("4829", iterations = 10_000)
        assertNotEquals(r1.saltB64, r2.saltB64)
        assertTrue(SecurityEngine.verifyPinPbkdf2("4829", r1))
        assertFalse(SecurityEngine.verifyPinPbkdf2("4828", r1))
        assertFalse(SecurityEngine.verifyPinPbkdf2("12", r1))
    }

    @Test
    fun auditChainDetectsTampering() {
        val e1 = SecurityEngine.appendAuditEntry(
            emptyList(), "a1", "Ali", SecurityEngine.AppRole.EDITOR, "PERMIT_CREATE", "PTW-1", "Hot work", 1000L
        )
        val e2 = SecurityEngine.appendAuditEntry(
            listOf(e1), "a2", "Sara", SecurityEngine.AppRole.SUPERVISOR, "PERMIT_APPROVE", "PTW-1", "Approved", 2000L
        )
        assertEquals(SecurityEngine.GENESIS_HASH, e1.prevHash)
        assertEquals(e1.hash, e2.prevHash)

        val ok = SecurityEngine.verifyAuditChain(listOf(e1, e2))
        assertTrue(ok.valid)
        assertEquals(2, ok.count)

        val tampered = listOf(e1.copy(detail = "Modified!"), e2)
        val bad = SecurityEngine.verifyAuditChain(tampered)
        assertFalse(bad.valid)
        assertEquals(1L, bad.brokenSeq)
    }

    @Test
    fun aesGcmBackupRoundTripAndWrongPassphraseRejection() {
        val payload = """{"permits":[{"id":"p1","title":"Weld pipe"}]}"""
        val env = SecurityEngine.encryptBackupAesGcm(payload, "StrongPass#1", 12345L, iterations = 10_000)
        assertEquals(SecurityEngine.BACKUP_FORMAT, env.format)

        val restored = SecurityEngine.decryptBackupAesGcm(env, "StrongPass#1")
        assertEquals(payload, restored)

        val failed = runCatching { SecurityEngine.decryptBackupAesGcm(env, "WrongPass#9") }
        assertTrue(failed.isFailure)
    }

    @Test
    fun ecdsaSignedDatasetVerificationAndAntiDowngrade() {
        val kpg = KeyPairGenerator.getInstance("EC")
        kpg.initialize(ECGenParameterSpec("secp256r1"))
        val kp = kpg.generateKeyPair()
        val pubB64 = Base64.getEncoder().encodeToString(kp.public.encoded)

        val payload = """{"schemaVersion":"1.0.0","zones":[]}"""
        val sha = SecurityEngine.sha256Hex(payload)
        val msg = "1.0.0|1.2.0|2026-12-18T12:00:00Z|$sha"
        val sig = Signature.getInstance("SHA256withECDSA").apply {
            initSign(kp.private)
            update(msg.toByteArray(Charsets.UTF_8))
        }.sign()
        val sigB64 = Base64.getEncoder().encodeToString(sig)

        val ok = SecurityEngine.verifySignedDataset("1.0.0", "1.2.0", "2026-12-18T12:00:00Z", payload, sha, sigB64, pubB64, "1.1.0")
        assertTrue(ok.valid)

        val tampered = SecurityEngine.verifySignedDataset("1.0.0", "1.2.0", "2026-12-18T12:00:00Z", "$payload ", sha, sigB64, pubB64, "1.1.0")
        assertFalse(tampered.valid)

        val downgrade = SecurityEngine.verifySignedDataset("1.0.0", "1.0.0", "2026-12-18T12:00:00Z", payload, sha, sigB64, pubB64, "1.1.0")
        assertFalse(downgrade.valid)
    }

    @Test
    fun syncMergeAndHttpsValidation() {
        val loc = SecurityEngine.SyncRecord("p1", "permit", 100L, "EDITOR", "dev-a", false, """{"s":"DRAFT"}""")
        val remTieSup = SecurityEngine.SyncRecord("p1", "permit", 100L, "SUPERVISOR", "dev-b", false, """{"s":"APPROVED"}""")
        val res = SecurityEngine.mergeSyncRecords(listOf(loc), listOf(remTieSup))
        assertEquals(1, res.merged.size)
        assertEquals("""{"s":"APPROVED"}""", res.merged[0].payloadJson)
        assertEquals(1, res.conflicts.size)

        assertTrue(SecurityEngine.validateHttpsUrl("https://sync.example.com").first)
        assertFalse(SecurityEngine.validateHttpsUrl("http://sync.example.com").first)
        assertFalse(SecurityEngine.validateHttpsUrl("https://127.0.0.1/sync").first)
        assertFalse(SecurityEngine.validateHttpsUrl("https://169.254.169.254/latest").first)
        assertFalse(SecurityEngine.validateHttpsUrl("https://192.168.1.5/sync").first)
    }
}
