package com.example.core.glb

import org.junit.Assert.*
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.StandardCharsets

class GlbPhaseB2Test {

    private fun buildSyntheticGlb(json: String): ByteArray {
        val rawJson = json.toByteArray(StandardCharsets.UTF_8)
        val pad = (4 - (rawJson.size % 4)) % 4
        val jsonPadded = rawJson + ByteArray(pad) { 0x20 }
        val totalLen = 12 + 8 + jsonPadded.size
        val buf = ByteBuffer.allocate(totalLen).order(ByteOrder.LITTLE_ENDIAN)
        buf.putInt(GlbEngine.GLB_MAGIC)
        buf.putInt(2)
        buf.putInt(totalLen)
        buf.putInt(jsonPadded.size)
        buf.putInt(GlbEngine.CHUNK_JSON)
        buf.put(jsonPadded)
        return buf.array()
    }

    @Test
    fun parsesGlbContainerAndMatchesEquipmentNode() {
        val json = """{"asset":{"version":"2.0"},"extensionsUsed":["KHR_draco_mesh_compression"],"nodes":[{"name":"Z01_POS030_345700PS002_A_B"}],"meshes":[{"primitives":[{}]}]}"""
        val glb = buildSyntheticGlb(json)
        val mappings = listOf(
            GlbEngine.EquipmentNodeMapping(
                eqIndex = 0,
                pos = "030",
                tag = "345700PS002 A/B",
                areaId = 1,
                layer = GlbEngine.DisciplineLayer.PIPING,
                nodeName = "Z01_POS030_345700PS002_A_B",
                aliases = listOf("POS_030", "345700PS002A/B")
            )
        )
        val insp = GlbEngine.inspectGlbBytes(glb, mappings)
        assertTrue(insp.valid)
        assertEquals(2, insp.version)
        assertEquals(1, insp.meshCount)
        assertTrue(insp.hasDraco)
        assertFalse(insp.hasMeshopt)
        assertEquals(listOf(0), insp.matchedEquipmentIndices)

        val bad = GlbEngine.inspectGlbBytes(byteArrayOf(1, 2, 3, 4))
        assertFalse(bad.valid)
    }

    @Test
    fun qualityLodLayersAndColorsWorkDeterministically() {
        assertEquals(GlbEngine.QualityTier.LOW, GlbEngine.selectQualityTier(128, 2, false))
        assertEquals(GlbEngine.QualityTier.HIGH, GlbEngine.selectQualityTier(512, 8, false))
        assertEquals("lod0", GlbEngine.selectLodForDistance(100f, GlbEngine.QualityTier.HIGH))
        assertEquals("lod2", GlbEngine.selectLodForDistance(400f, GlbEngine.QualityTier.MEDIUM))

        assertEquals(GlbEngine.DisciplineLayer.SAFETY, GlbEngine.classifyEquipmentLayer("FIRE-01", "DELUGE SKID"))
        assertEquals(GlbEngine.DisciplineLayer.ELECTRICAL, GlbEngine.classifyEquipmentLayer("MCC-02", "UPS PANEL"))
        assertEquals(GlbEngine.DisciplineLayer.PIPING, GlbEngine.classifyEquipmentLayer("PS002", "SUMP PUMP"))

        assertEquals(0xFFDC2626.toInt(), GlbEngine.riskColorInt(26, "Flare"))
        assertEquals(0xFFEA580C.toInt(), GlbEngine.permitStatusColorInt("ACTIVE"))
        assertEquals(12.5, GlbEngine.worldUnitsToMeters(5f, 2.5), 0.001)
    }
}
