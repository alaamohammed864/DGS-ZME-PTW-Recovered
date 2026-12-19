package com.example.core.diagnostics

import android.content.Context
import android.os.Build
import org.json.JSONObject
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Pure JVM bounded diagnostic ring buffer so logging and export formatting
 * can be unit-tested without an Android emulator.
 */
class DiagLogBuffer(private val maxEntries: Int = 200) {
    data class Entry(
        val timestampUtc: String,
        val level: String,
        val tag: String,
        val message: String
    ) {
        fun formatLine(): String = "[$timestampUtc] [$level/$tag] $message"
    }

    data class CrashSnapshot(
        val timestampUtc: String,
        val threadName: String,
        val exceptionType: String,
        val message: String,
        val stackTrace: String
    )

    private val entries = ArrayDeque<Entry>(maxEntries)
    private var lastCrash: CrashSnapshot? = null

    @Synchronized
    fun log(
        level: String,
        tag: String,
        message: String,
        timestampUtc: String = nowUtcIso()
    ): Entry {
        val cleanMsg = message.trim().take(1000)
        val entry = Entry(timestampUtc, level.uppercase(Locale.US), tag, cleanMsg)
        if (entries.size >= maxEntries) {
            entries.removeFirst()
        }
        entries.addLast(entry)
        return entry
    }

    @Synchronized
    fun getEntries(): List<Entry> = entries.toList()

    @Synchronized
    fun getLines(): List<String> = entries.map { it.formatLine() }

    @Synchronized
    fun clear() {
        entries.clear()
    }

    @Synchronized
    fun recordCrash(snapshot: CrashSnapshot) {
        lastCrash = snapshot
        log("FATAL", "Crash", "${snapshot.exceptionType}: ${snapshot.message}", snapshot.timestampUtc)
    }

    @Synchronized
    fun getLastCrash(): CrashSnapshot? = lastCrash

    @Synchronized
    fun clearLastCrash() {
        lastCrash = null
    }

    @Synchronized
    fun buildTextReport(
        appVersion: String,
        deviceInfo: String,
        validationSummary: String?
    ): String = buildString {
        appendLine("DGS ZME PTW — Diagnostic Report")
        appendLine("Generated (UTC): ${nowUtcIso()}")
        appendLine("App Version: $appVersion")
        appendLine("Device: $deviceInfo")
        if (!validationSummary.isNullOrBlank()) {
            appendLine("Validation: $validationSummary")
        }
        lastCrash?.let { c ->
            appendLine()
            appendLine("--- LAST CRASH (${c.timestampUtc}) ---")
            appendLine("Thread: ${c.threadName}")
            appendLine("${c.exceptionType}: ${c.message}")
            appendLine(c.stackTrace.take(4000))
        }
        appendLine()
        appendLine("--- LOGS (${entries.size}) ---")
        entries.forEach { appendLine(it.formatLine()) }
    }

    @Synchronized
    fun buildJsonReport(
        appVersion: String,
        deviceInfo: String,
        validationSummary: String?
    ): String = buildString {
        appendLine("{")
        appendLine("  \"app\": \"DGS ZME PTW\",")
        appendLine("  \"platform\": \"android\",")
        appendLine("  \"generatedAtUtc\": ${jsonStr(nowUtcIso())},")
        appendLine("  \"appVersion\": ${jsonStr(appVersion)},")
        appendLine("  \"device\": ${jsonStr(deviceInfo)},")
        appendLine("  \"validation\": ${validationSummary?.let(::jsonStr) ?: "null"},")
        if (lastCrash != null) {
            val c = lastCrash!!
            appendLine("  \"lastCrash\": {")
            appendLine("    \"timestampUtc\": ${jsonStr(c.timestampUtc)},")
            appendLine("    \"threadName\": ${jsonStr(c.threadName)},")
            appendLine("    \"exceptionType\": ${jsonStr(c.exceptionType)},")
            appendLine("    \"message\": ${jsonStr(c.message)},")
            appendLine("    \"stackTrace\": ${jsonStr(c.stackTrace.take(4000))}")
            appendLine("  },")
        } else {
            appendLine("  \"lastCrash\": null,")
        }
        appendLine("  \"logs\": [")
        entries.forEachIndexed { idx, e ->
            val comma = if (idx < entries.size - 1) "," else ""
            appendLine("    {\"ts\":${jsonStr(e.timestampUtc)},\"level\":${jsonStr(e.level)},\"tag\":${jsonStr(e.tag)},\"msg\":${jsonStr(e.message)}}$comma")
        }
        appendLine("  ]")
        append("}")
    }

    private fun jsonStr(value: String): String = buildString {
        append('"')
        for (ch in value) {
            when (ch) {
                '"' -> append("\\\"")
                '\\' -> append("\\\\")
                '\b' -> append("\\b")
                '\u000C' -> append("\\f")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                else -> if (ch.code < 0x20) append("\\u%04x".format(ch.code)) else append(ch)
            }
        }
        append('"')
    }

    companion object {
        fun nowUtcIso(): String {
            val fmt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US)
            fmt.timeZone = TimeZone.getTimeZone("UTC")
            return fmt.format(Date())
        }
    }
}

/**
 * Process-wide crash & diagnostic logger backed by app-internal storage so
 * uncaught crashes survive restarts and can be exported from Settings.
 */
object CrashAndDiagLogger {
    private const val LOG_FILE_NAME = "diagnostics_log.txt"
    private const val CRASH_FILE_NAME = "last_crash.json"

    val buffer = DiagLogBuffer(maxEntries = 200)

    @Volatile
    private var installed = false
    private var filesDir: File? = null
    private var appVersion: String = "1.0.0"
    private var validationSummary: String? = null

    fun install(context: Context, versionName: String = "1.0.0") {
        val appCtx = context.applicationContext
        filesDir = appCtx.filesDir
        appVersion = versionName
        loadPersistedState()

        if (!installed) {
            installed = true
            val previous = Thread.getDefaultUncaughtExceptionHandler()
            Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
                try {
                    captureCrash(thread.name, throwable)
                } catch (_: Throwable) {
                    // Never mask original exception
                } finally {
                    previous?.uncaughtException(thread, throwable)
                }
            }
            info("App", "Diagnostics initialized (v$versionName, Android ${Build.VERSION.RELEASE})")
        }
    }

    fun setValidationSummary(summary: String) {
        validationSummary = summary
        info("Validator", summary)
    }

    fun info(tag: String, message: String) {
        val entry = buffer.log("INFO", tag, message)
        appendToDisk(entry.formatLine())
    }

    fun warn(tag: String, message: String) {
        val entry = buffer.log("WARN", tag, message)
        appendToDisk(entry.formatLine())
    }

    fun error(tag: String, message: String, throwable: Throwable? = null) {
        val suffix = throwable?.let { " | ${it.javaClass.simpleName}: ${it.message}" } ?: ""
        val entry = buffer.log("ERROR", tag, "$message$suffix")
        appendToDisk(entry.formatLine())
    }

    fun captureCrash(threadName: String, throwable: Throwable) {
        val sw = StringWriter()
        throwable.printStackTrace(PrintWriter(sw))
        val snapshot = DiagLogBuffer.CrashSnapshot(
            timestampUtc = DiagLogBuffer.nowUtcIso(),
            threadName = threadName,
            exceptionType = throwable.javaClass.name,
            message = throwable.message ?: "(no message)",
            stackTrace = sw.toString()
        )
        buffer.recordCrash(snapshot)
        persistCrash(snapshot)
        appendToDisk("[${snapshot.timestampUtc}] [FATAL/Crash] ${snapshot.exceptionType}: ${snapshot.message}")
    }

    fun getLastCrashSummary(): String? = buffer.getLastCrash()?.let {
        "${it.timestampUtc} · ${it.exceptionType.substringAfterLast('.')}: ${it.message}"
    }

    fun buildExportText(): String {
        val device = "${Build.MANUFACTURER} ${Build.MODEL} (SDK ${Build.VERSION.SDK_INT})"
        return buffer.buildTextReport(appVersion, device, validationSummary)
    }

    fun buildExportJson(): String {
        val device = "${Build.MANUFACTURER} ${Build.MODEL} (SDK ${Build.VERSION.SDK_INT})"
        return buffer.buildJsonReport(appVersion, device, validationSummary)
    }

    fun clearAll() {
        buffer.clear()
        buffer.clearLastCrash()
        val dir = filesDir ?: return
        runCatching { File(dir, LOG_FILE_NAME).delete() }
        runCatching { File(dir, CRASH_FILE_NAME).delete() }
    }

    private fun loadPersistedState() {
        val dir = filesDir ?: return
        runCatching {
            val crashFile = File(dir, CRASH_FILE_NAME)
            if (crashFile.exists()) {
                val obj = JSONObject(crashFile.readText())
                buffer.recordCrash(
                    DiagLogBuffer.CrashSnapshot(
                        timestampUtc = obj.optString("timestampUtc"),
                        threadName = obj.optString("threadName"),
                        exceptionType = obj.optString("exceptionType"),
                        message = obj.optString("message"),
                        stackTrace = obj.optString("stackTrace")
                    )
                )
            }
        }
        runCatching {
            val logFile = File(dir, LOG_FILE_NAME)
            if (logFile.exists()) {
                logFile.readLines().takeLast(120).forEach { line ->
                    if (line.isNotBlank()) {
                        buffer.log("HIST", "Disk", line)
                    }
                }
            }
        }
    }

    private fun appendToDisk(line: String) {
        val dir = filesDir ?: return
        runCatching {
            val file = File(dir, LOG_FILE_NAME)
            if (file.exists() && file.length() > 128 * 1024L) {
                val tail = file.readLines().takeLast(100).joinToString("\n") + "\n"
                file.writeText(tail)
            }
            file.appendText(line + "\n")
        }
    }

    private fun persistCrash(snapshot: DiagLogBuffer.CrashSnapshot) {
        val dir = filesDir ?: return
        runCatching {
            val obj = JSONObject().apply {
                put("timestampUtc", snapshot.timestampUtc)
                put("threadName", snapshot.threadName)
                put("exceptionType", snapshot.exceptionType)
                put("message", snapshot.message)
                put("stackTrace", snapshot.stackTrace.take(4000))
            }
            File(dir, CRASH_FILE_NAME).writeText(obj.toString(2))
        }
    }
}
