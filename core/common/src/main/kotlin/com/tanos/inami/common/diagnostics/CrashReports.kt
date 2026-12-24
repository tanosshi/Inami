package com.tanos.inami.common.diagnostics

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build
import android.os.Process
import android.util.Log
import androidx.annotation.RequiresApi
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

enum class CrashKind(val label: String) {
    CRASH("Crash"),
    FREEZE("Froze and was closed"),
    NATIVE_CRASH("Native crash"),
    STOPPED_BY_SYSTEM("Stopped by Android"),
}

data class CrashReport(
    val id: String,
    val kind: CrashKind,
    val timeMillis: Long,
    val summary: String,
    val text: String,
)

object CrashReports {

    private const val TAG = "CrashReports"
    private const val DIRECTORY = "crash_reports"
    private const val PREFS = "crash_reports"
    private const val KEY_EXITS_HANDLED_UNTIL = "exits_handled_until"
    private const val PENDING_LOGS_MARKER = "pending-logs="
    private const val MAX_REPORTS = 20
    private const val MAX_EXIT_HISTORY = 16
    private const val LEAD_UP_LINES = 300
    private const val MAX_TRACE_CHARS = 96 * 1024
    private const val SAME_CRASH_WINDOW_MS = 15_000L

    @Volatile private var deviceLine = ""

    fun install(context: Context) {
        val appContext = context.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            try {
                recordUncaught(appContext, thread, error)
            } catch (failure: Throwable) {
                Log.e(TAG, "Could not record the crash", failure)
            }
            if (previous != null) {
                previous.uncaughtException(thread, error)
            } else {
                Process.killProcess(Process.myPid())
                Runtime.getRuntime().exit(10)
            }
        }
    }

    /** Attaches the log lines that led to an earlier crash and records exits Android saw. Blocking; run off the main thread. */
    fun collectSinceLastLaunch(context: Context) {
        if (deviceLine.isEmpty()) deviceLine = describeDevice(context)
        runCatching { attachPendingLogs(context) }.onFailure { Log.w(TAG, "Could not attach crash logs", it) }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            runCatching { recordExitHistory(context) }.onFailure { Log.w(TAG, "Could not read exit history", it) }
        }
        prune(context)
    }

    fun list(context: Context): List<CrashReport> =
        reportFiles(context).mapNotNull(::parse).sortedByDescending { it.timeMillis }

    fun delete(context: Context, id: String) {
        reportFiles(context).firstOrNull { it.name == id }?.delete()
    }

    fun clear(context: Context) {
        reportFiles(context).forEach(File::delete)
    }

    private fun recordUncaught(context: Context, thread: Thread, error: Throwable) {
        val trace = StringWriter().also { error.printStackTrace(PrintWriter(it)) }.toString()
        val summary = generateSequence(error) { it.cause }.last().let { root ->
            listOfNotNull(root::class.java.simpleName, root.message?.lineSequence()?.firstOrNull()).joinToString(": ")
        }
        write(
            context,
            kind = CrashKind.CRASH,
            timeMillis = System.currentTimeMillis(),
            summary = summary,
            body = "Thread: ${thread.name}\n\n$trace",
            pendingLogsPid = Process.myPid(),
        )
    }

    private fun attachPendingLogs(context: Context) {
        reportFiles(context).forEach { file ->
            val text = file.readText()
            val markerLine = text.lineSequence().firstOrNull { it.startsWith(PENDING_LOGS_MARKER) } ?: return@forEach
            val pid = markerLine.removePrefix(PENDING_LOGS_MARKER).toIntOrNull()
            val logs = pid?.let(::readLogcat).orEmpty()
            val updated = text.replace("$markerLine\n", "") +
                if (logs.isEmpty()) "" else "\n\n--- Log lines before the crash ---\n$logs"
            file.writeText(updated)
        }
    }

    private fun readLogcat(pid: Int): String = runCatching {
        val process = ProcessBuilder("logcat", "-d", "-v", "time", "-t", LEAD_UP_LINES.toString(), "--pid=$pid")
            .redirectErrorStream(true)
            .start()
        process.inputStream.bufferedReader().use { it.readText() }.trim()
    }.getOrDefault("")

    @RequiresApi(Build.VERSION_CODES.R)
    private fun recordExitHistory(context: Context) {
        val manager = context.getSystemService(ActivityManager::class.java) ?: return
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val handledUntil = prefs.getLong(KEY_EXITS_HANDLED_UNTIL, 0L)
        val exits = manager.getHistoricalProcessExitReasons(context.packageName, 0, MAX_EXIT_HISTORY)
        val crashTimes = list(context).filter { it.kind == CrashKind.CRASH }.map { it.timeMillis }
        exits.asSequence()
            .filter { it.timestamp > handledUntil }
            .sortedBy { it.timestamp }
            .forEach { exit ->
                val kind = kindOf(exit) ?: return@forEach
                if (kind == CrashKind.CRASH && crashTimes.any { abs(it - exit.timestamp) < SAME_CRASH_WINDOW_MS }) {
                    return@forEach
                }
                write(context, kind, exit.timestamp, summaryOf(exit, kind), describe(exit, kind), pendingLogsPid = null)
            }
        exits.maxOfOrNull { it.timestamp }?.takeIf { it > handledUntil }?.let {
            prefs.edit().putLong(KEY_EXITS_HANDLED_UNTIL, it).apply()
        }
    }

    @RequiresApi(Build.VERSION_CODES.R)
    private fun kindOf(exit: ApplicationExitInfo): CrashKind? = when (exit.reason) {
        ApplicationExitInfo.REASON_ANR -> CrashKind.FREEZE
        ApplicationExitInfo.REASON_CRASH_NATIVE -> CrashKind.NATIVE_CRASH
        ApplicationExitInfo.REASON_CRASH -> CrashKind.CRASH
        // A background music app is killed routinely; only a kill while in use or playing is worth a report.
        ApplicationExitInfo.REASON_LOW_MEMORY, ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE ->
            CrashKind.STOPPED_BY_SYSTEM.takeIf {
                exit.importance <= ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND_SERVICE
            }
        else -> null
    }

    @RequiresApi(Build.VERSION_CODES.R)
    private fun summaryOf(exit: ApplicationExitInfo, kind: CrashKind): String = when (exit.reason) {
        ApplicationExitInfo.REASON_LOW_MEMORY -> "Closed to free memory while in use"
        ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE -> "Closed for using too much of the device"
        else -> exit.description?.takeIf(String::isNotBlank)?.lineSequence()?.first() ?: kind.label
    }

    @RequiresApi(Build.VERSION_CODES.R)
    private fun describe(exit: ApplicationExitInfo, kind: CrashKind): String = buildString {
        appendLine("Process: ${exit.processName}")
        appendLine("Memory: ${exit.pss / 1024} MB PSS, ${exit.rss / 1024} MB RSS")
        appendLine("Importance: ${exit.importance}")
        exit.description?.takeIf(String::isNotBlank)?.let { appendLine("Android says: $it") }
        if (kind == CrashKind.FREEZE) {
            val trace = runCatching {
                exit.traceInputStream?.bufferedReader()?.use { reader ->
                    val chars = CharArray(MAX_TRACE_CHARS)
                    val read = reader.read(chars)
                    if (read > 0) String(chars, 0, read) else null
                }
            }.getOrNull()
            if (trace != null) append("\n--- Threads when it froze ---\n").append(trace)
        }
    }.trimEnd()

    private fun write(
        context: Context,
        kind: CrashKind,
        timeMillis: Long,
        summary: String,
        body: String,
        pendingLogsPid: Int?,
    ) {
        val text = buildString {
            appendLine("kind=${kind.name}")
            appendLine("time=$timeMillis")
            appendLine("summary=${summary.replace('\n', ' ')}")
            pendingLogsPid?.let { appendLine("$PENDING_LOGS_MARKER$it") }
            appendLine()
            appendLine("${kind.label} on ${formatTime(timeMillis)}")
            appendLine(deviceInfo(context))
            appendLine()
            append(body)
        }
        val directory = File(context.filesDir, DIRECTORY).apply { mkdirs() }
        File(directory, "$timeMillis-${kind.name.lowercase()}.txt").writeText(text)
    }

    private fun parse(file: File): CrashReport? = runCatching {
        val text = file.readText()
        val header = text.substringBefore("\n\n")
        val fields = header.lineSequence().mapNotNull { line ->
            line.indexOf('=').takeIf { it > 0 }?.let { line.substring(0, it) to line.substring(it + 1) }
        }.toMap()
        CrashReport(
            id = file.name,
            kind = CrashKind.valueOf(fields.getValue("kind")),
            timeMillis = fields.getValue("time").toLong(),
            summary = fields["summary"].orEmpty(),
            text = text.substringAfter("\n\n"),
        )
    }.getOrNull()

    private fun prune(context: Context) {
        reportFiles(context).sortedByDescending(File::lastModified).drop(MAX_REPORTS).forEach(File::delete)
    }

    private fun reportFiles(context: Context): List<File> =
        File(context.filesDir, DIRECTORY).listFiles { file -> file.isFile && file.name.endsWith(".txt") }?.toList().orEmpty()

    /** App version, Android version and phone model, as every report starts with it. */
    fun deviceInfo(context: Context): String = deviceLine.ifEmpty { describeDevice(context) }

    private fun describeDevice(context: Context): String {
        val version = runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName
        }.getOrNull() ?: "unknown"
        return "Inami $version · Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}) · " +
            "${Build.MANUFACTURER} ${Build.MODEL}"
    }

    private fun formatTime(millis: Long): String =
        SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date(millis))
}
