package com.tanos.inami.diagnostics

import android.app.Application
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.Debug
import android.os.PowerManager
import android.os.Process
import android.os.SystemClock
import android.util.Log
import com.tanos.inami.common.diagnostics.PerfDiagnostics
import java.io.File
import java.io.FileOutputStream
import java.io.PrintWriter
import java.io.StringWriter
import java.nio.charset.StandardCharsets
import java.util.Locale

internal class CrashCapture(
    private val app: Application,
    private val recorder: DiagnosticRecorder,
    private val sessionDir: File,
    private val sessionId: String,
    private val processInstance: String,
    private val onFatal: () -> Unit,
) {
    private val crashDir = File(sessionDir, CRASHES).apply { mkdirs() }

    private var previousHandler: Thread.UncaughtExceptionHandler? = null
    private var installed = false

    private val handler = Thread.UncaughtExceptionHandler { thread, error ->
        runCatching { capture(thread, error) }.onFailure {
            Log.e(TAG, "Forensic snapshot failed", it)
        }
        if (previousHandler != null) {
            previousHandler?.uncaughtException(thread, error)
        } else {
            Process.killProcess(Process.myPid())
            Runtime.getRuntime().exit(10)
        }
    }

    fun install() {
        if (installed) return
        previousHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler(handler)
        installed = true
    }

    fun uninstall() {
        if (!installed) return
        if (Thread.getDefaultUncaughtExceptionHandler() === handler) {
            Thread.setDefaultUncaughtExceptionHandler(previousHandler)
        }
        installed = false
    }

    private fun capture(thread: Thread, error: Throwable) {
        val wall = System.currentTimeMillis()
        val snapshot = buildSnapshot(thread, error, wall)
        writeAtomically(File(crashDir, "crash-$wall.json"), snapshot)
        writeAtomically(
            File(crashDir, "process-$processInstance.marker"),
            "{\"kind\":\"CRASH\",\"wall\":$wall,\"process\":\"${DiagnosticJson.escape(processInstance)}\"," +
                "\"pid\":${Process.myPid()},\"exception\":\"${DiagnosticJson.escape(error.javaClass.name)}\"}",
        )
        recorder.emergencyRecord(
            DiagnosticCategory.ERRORS,
            "crash",
            mapOf(
                "exception" to error.javaClass.name,
                "message" to DiagnosticPrivacy.cleanMessage(error.message.orEmpty()),
                "thread" to thread.name,
                "snapshot" to "crashes/crash-$wall.json",
            ),
        )
        onFatal()
    }

    private fun buildSnapshot(thread: Thread, error: Throwable, wall: Long): String = buildString(16 * 1024) {
        val runtime = Runtime.getRuntime()
        val memory = Debug.MemoryInfo()
        runCatching { Debug.getMemoryInfo(memory) }
        append('{')
        append("\"kind\":\"crash\"")
        append(",\"time\":\"").append(DiagnosticJson.isoTime(wall)).append('"')
        append(",\"wallMs\":").append(wall)
        append(",\"uptimeMs\":").append(SystemClock.elapsedRealtime())
        append(",\"sessionId\":").append(DiagnosticJson.quote(sessionId))
        append(",\"processInstance\":").append(DiagnosticJson.quote(processInstance))
        append(",\"pid\":").append(Process.myPid())
        append(",\"thread\":").append(DiagnosticJson.quote(thread.name))
        append(",\"appVersion\":").append(DiagnosticJson.quote(versionName()))
        append(",\"appId\":").append(DiagnosticJson.quote(app.packageName))
        append(",\"buildType\":").append(DiagnosticJson.quote(Build.TYPE))
        append(",\"android\":").append(DiagnosticJson.quote("${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})"))
        append(",\"device\":").append(DiagnosticJson.quote("${Build.MANUFACTURER} ${Build.MODEL} (${Build.DEVICE})"))
        append(",\"screen\":").append(DiagnosticJson.quote(PerfDiagnostics.currentScreen))
        append(",\"foreground\":").append(isInteractive())
        append(",\"heapUsedMb\":").append((runtime.totalMemory() - runtime.freeMemory()) / MEGABYTE)
        append(",\"heapMaxMb\":").append(runtime.maxMemory() / MEGABYTE)
        append(",\"nativeHeapMb\":").append(Debug.getNativeHeapAllocatedSize() / MEGABYTE)
        append(",\"pssMb\":").append(memory.totalPss / 1024)
        append(",\"threads\":").append(Thread.activeCount())
        append(",\"battery\":").append(batteryJson())
        append(",\"thermal\":").append(thermalJson())
        append(",\"exceptionChain\":[")
        var current: Throwable? = error
        var depth = 0
        while (current != null && depth < MAX_CAUSE_DEPTH) {
            if (depth > 0) append(',')
            append('{')
            append("\"class\":").append(DiagnosticJson.quote(current.javaClass.name))
            append(",\"message\":").append(DiagnosticJson.quote(DiagnosticPrivacy.cleanMessage(current.message.orEmpty())))
            append(",\"stack\":").append(DiagnosticJson.quote(stackOf(current, MAX_STACK_CHARS)))
            append('}')
            current = current.cause
            depth++
        }
        append(']')
        append(",\"mainThread\":").append(DiagnosticJson.quote(mainThreadStack(MAX_STACK_CHARS / 2)))
        append(",\"otherThreads\":[")
        val stacks = runCatching { Thread.getAllStackTraces() }.getOrDefault(emptyMap())
        var written = 0
        for ((other, frames) in stacks) {
            if (other === thread || other === LooperMain || written >= MAX_THREADS) continue
            if (written > 0) append(',')
            val text = frames.take(MAX_THREAD_FRAMES)
                .joinToString(" | ") { "${it.className}.${it.methodName}:${it.lineNumber}" }
            append("{\"name\":").append(DiagnosticJson.quote(other.name))
                .append(",\"state\":").append(DiagnosticJson.quote(other.state.name))
                .append(",\"frames\":").append(DiagnosticJson.quote(text)).append('}')
            written++
        }
        append(']')
        append(",\"recentEvents\":[")
        val recent = recorder.recentLines(CRASH_RECENT_EVENTS)
        recent.forEachIndexed { index, line ->
            if (index > 0) append(',')
            append(DiagnosticJson.quote(line.trimEnd('\n')))
        }
        append(']')
        append('}')
    }

    private fun batteryJson(): String = buildString {
        val intent = runCatching { app.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) }.getOrNull()
        val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
        append('{')
        append("\"levelPct\":").append(if (level >= 0 && scale > 0) level * 100 / scale else -1)
        append(",\"status\":").append(intent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1)
        append(",\"plugged\":").append(intent?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0)
        append('}')
    }

    private fun thermalJson(): String = buildString {
        append('{')
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val power = app.getSystemService(PowerManager::class.java)
            append("\"status\":").append(power?.currentThermalStatus ?: -1)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val headroom = runCatching { power?.getThermalHeadroom(0) }.getOrNull()
                append(",\"headroom\":").append(if (headroom != null && headroom.isFinite()) {
                    String.format(Locale.US, "%.3f", headroom)
                } else {
                    "null"
                })
            }
        } else {
            append("\"status\":-1")
        }
        append('}')
    }

    private fun isInteractive(): Boolean =
        app.getSystemService(PowerManager::class.java)?.isInteractive ?: false

    private fun stackOf(error: Throwable, maxChars: Int): String {
        val text = StringWriter().also { error.printStackTrace(PrintWriter(it)) }.toString()
        return if (text.length <= maxChars) text else text.substring(0, maxChars)
    }

    private fun mainThreadStack(maxChars: Int): String {
        val frames = runCatching { LooperMain?.stackTrace }.getOrNull().orEmpty()
        return frames.take(MAX_THREAD_FRAMES * 4)
            .joinToString(" | ") { "${it.className}.${it.methodName}:${it.lineNumber}" }
            .take(maxChars)
    }

    private fun versionName(): String = runCatching {
        @Suppress("DEPRECATION")
        app.packageManager.getPackageInfo(app.packageName, 0).versionName
    }.getOrNull() ?: "unknown"

    private fun writeAtomically(target: File, text: String) {
        target.parentFile?.mkdirs()
        val temp = File(target.parentFile, target.name + ".tmp")
        FileOutputStream(temp).use { stream ->
            stream.write(text.toByteArray(StandardCharsets.UTF_8))
            stream.flush()
            stream.fd.sync()
        }
        if (!temp.renameTo(target)) {
            target.writeText(text, StandardCharsets.UTF_8)
            temp.delete()
        }
    }

    private companion object {
        const val TAG = "DiagnosticCrash"
        const val CRASHES = "crashes"
        const val MEGABYTE = 1024 * 1024L
        const val MAX_CAUSE_DEPTH = 6
        const val MAX_STACK_CHARS = 48 * 1024
        const val MAX_THREADS = 12
        const val MAX_THREAD_FRAMES = 10
        const val CRASH_RECENT_EVENTS = 80
        val LooperMain: Thread? = android.os.Looper.getMainLooper()?.thread
    }
}
