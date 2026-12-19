package com.example.core.safety

import com.example.core.qr.QrEncoder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PermitSafetyPhaseDTest {

    @Test
    fun simopsDetectsCriticalSameAndAdjacentConflicts() {
        val neighbors = mapOf(17 to listOf(20, 23), 20 to listOf(17, 23), 26 to listOf(22, 25))
        val hot = PermitSafetyEngine.PermitRecord(
            id = "p1", permitNo = "PTW-17-001",
            type = PermitSafetyEngine.PermitType.HOT_WORK, areaId = 17,
            title = "Weld", contractor = "C1", source = "S1", durationHours = 8,
            status = PermitSafetyEngine.PermitStatus.ACTIVE
        )
        val conf = PermitSafetyEngine.PermitRecord(
            id = "p2", permitNo = "PTW-17-002",
            type = PermitSafetyEngine.PermitType.CONFINED_SPACE, areaId = 17,
            title = "Vessel entry", contractor = "C2", source = "S2", durationHours = 4,
            status = PermitSafetyEngine.PermitStatus.APPROVED
        )
        val adjConf = PermitSafetyEngine.PermitRecord(
            id = "p3", permitNo = "PTW-20-003",
            type = PermitSafetyEngine.PermitType.CONFINED_SPACE, areaId = 20,
            title = "Drum entry", contractor = "C3", source = "S3", durationHours = 6,
            status = PermitSafetyEngine.PermitStatus.ACTIVE
        )
        val draft = PermitSafetyEngine.PermitRecord(
            id = "p4", permitNo = "PTW-17-004",
            type = PermitSafetyEngine.PermitType.HOT_WORK, areaId = 17,
            title = "Draft weld", contractor = "C4", source = "S4", durationHours = 2,
            status = PermitSafetyEngine.PermitStatus.DRAFT
        )

        val conflicts = PermitSafetyEngine.evaluateSimops(listOf(hot, conf, adjConf, draft), neighbors)
        assertTrue(conflicts.any { it.sameArea && it.severity == PermitSafetyEngine.SimopsSeverity.CRITICAL })
        assertTrue(conflicts.any { !it.sameArea && it.severity == PermitSafetyEngine.SimopsSeverity.CRITICAL })
        assertFalse(conflicts.any { it.permitAId == "p4" || it.permitBId == "p4" })
    }

    @Test
    fun gasLimitsAndChecklistAndQuizScoringWorkCorrectly() {
        assertEquals(PermitSafetyEngine.GasLevel.SAFE, PermitSafetyEngine.evaluateGasReading(20.9, 0.0, 0.0, 0.0).level)
        assertEquals(PermitSafetyEngine.GasLevel.WARNING, PermitSafetyEngine.evaluateGasReading(20.9, 5.0, 0.0, 0.0).level)
        assertEquals(PermitSafetyEngine.GasLevel.DANGER, PermitSafetyEngine.evaluateGasReading(20.9, 1.0, 10.0, 0.0).level)
        assertEquals(PermitSafetyEngine.GasLevel.DANGER, PermitSafetyEngine.evaluateGasReading(18.0, 0.0, 0.0, 0.0).level)

        val hwKeys = PermitSafetyEngine.checklistForType(PermitSafetyEngine.PermitType.HOT_WORK).map { it.key }.toSet()
        val p = PermitSafetyEngine.PermitRecord(
            id = "1", permitNo = "PTW-01-001", type = PermitSafetyEngine.PermitType.HOT_WORK,
            areaId = 1, title = "t", contractor = "c", source = "s", durationHours = 4,
            status = PermitSafetyEngine.PermitStatus.DRAFT, checkedKeys = emptySet()
        )
        assertFalse(PermitSafetyEngine.isChecklistComplete(p))
        assertTrue(PermitSafetyEngine.isChecklistComplete(p.copy(checkedKeys = hwKeys)))

        assertEquals(80 to true, PermitSafetyEngine.scoreQuizAttempt(4, 5, 80))
        assertEquals(60 to false, PermitSafetyEngine.scoreQuizAttempt(3, 5, 80))
        assertTrue(PermitSafetyEngine.nextCertificateId(1_700_000_000_000L, "ADVANCED").startsWith("PTW-ADV-"))
    }

    @Test
    fun qrEncoderProducesValidFinderAndTimingPatterns() {
        val m1 = QrEncoder.encode("dgszme://zone/12")
        assertEquals(25, m1.size) // 16 bytes -> Version 2-M (25x25)
        // Top-left finder corners & center
        assertTrue(m1[0][0])
        assertTrue(m1[0][6])
        assertTrue(m1[6][0])
        assertTrue(m1[3][3])
        assertFalse(m1[1][1])
        // Dark module at (4*version + 9, 8)
        assertTrue(m1[m1.size - 8][8])
        // Alternating timing pattern
        assertTrue(m1[6][8])
        assertFalse(m1[6][9])
        assertTrue(m1[6][10])

        val m2 = QrEncoder.encode("dgszme://zone/29?pos=001")
        assertTrue(m2.size >= 25)
    }
}
