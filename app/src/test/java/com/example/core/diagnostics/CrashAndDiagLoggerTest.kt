package com.example.core.diagnostics

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CrashAndDiagLoggerTest {

    @Test
    fun ringBufferDropsOldestWhenCapacityExceeded() {
        val buf = DiagLogBuffer(maxEntries = 3)
        buf.log("info", "GPS", "m1", "2026-01-01T00:00:01Z")
        buf.log("warn", "GPS", "m2", "2026-01-01T00:00:02Z")
        buf.log("error", "DB", "m3", "2026-01-01T00:00:03Z")
        buf.log("info", "App", "m4", "2026-01-01T00:00:04Z")

        val entries = buf.getEntries()
        assertEquals(3, entries.size)
        assertEquals("m2", entries[0].message)
        assertEquals("m4", entries[2].message)
    }

    @Test
    fun crashSnapshotAppearsInTextAndValidJsonExport() {
        val buf = DiagLogBuffer(maxEntries = 10)
        buf.log("INFO", "App", "Started \"OK\"\nLine2", "2026-01-01T00:00:00Z")
        buf.recordCrash(
            DiagLogBuffer.CrashSnapshot(
                timestampUtc = "2026-01-01T00:05:00Z",
                threadName = "main",
                exceptionType = "java.lang.IllegalStateException",
                message = "Boom!",
                stackTrace = "at com.example.MainActivity.onCreate(MainActivity.kt:10)"
            )
        )

        val text = buf.buildTextReport("1.0.0", "Pixel Test (SDK 36)", "schema=1.0.0, valid=true")
        assertTrue(text.contains("LAST CRASH"))
        assertTrue(text.contains("IllegalStateException: Boom!"))
        assertTrue(text.contains("schema=1.0.0"))

        val jsonStr = buf.buildJsonReport("1.0.0", "Pixel Test (SDK 36)", "schema=1.0.0, valid=true")
        val root = Json.parseToJsonElement(jsonStr).jsonObject
        assertEquals("android", root["platform"]?.jsonPrimitive?.content)
        assertNotNull(root["lastCrash"]?.jsonObject)
        assertEquals("Boom!", root["lastCrash"]?.jsonObject?.get("message")?.jsonPrimitive?.content)
        assertEquals(2, root["logs"]?.jsonArray?.size)

        buf.clear()
        buf.clearLastCrash()
        assertTrue(buf.getEntries().isEmpty())
        assertNull(buf.getLastCrash())
    }
}
