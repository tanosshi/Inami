package com.tanos.inami.diagnostics

import android.os.Process
import android.util.Log
import com.tanos.inami.common.ProviderDiagnostics
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

/**
 * Keeps everything the app writes to Android's log, stack traces included. Android itself only remembers the last few
 * minutes, and forgets them on a restart.
 */
internal class LogCapture(directory: File) {
    private val files = RollingLog(directory)

    @Volatile private var running = false
    @Volatile private var reader: java.lang.Process? = null

    /** [previousPid] is the run of the app before this one; its last lines are often why it ended. */
    fun start(previousPid: Int?) {
        if (running) return
        running = true
        Thread({ run(previousPid) }, "InamiLogCapture").apply {
            priority = Thread.MIN_PRIORITY
            isDaemon = true
            start()
        }
    }

    fun stop() {
        running = false
        reader?.destroy()
    }

    fun flush() = files.flush()

    private fun run(previousPid: Int?) {
        runCatching {
            if (previousPid != null && previousPid != Process.myPid()) saveLastWords(previousPid)
            files.compressLeftovers()
        }.onFailure { Log.w(TAG, "Couldn't keep the previous log", it) }
        while (running) {
            runCatching { follow() }.onFailure { if (running) Log.w(TAG, "Log capture stopped", it) }
            if (running) Thread.sleep(RETRY_MS)
        }
        files.close()
    }

    private fun saveLastWords(pid: Int) {
        val known = files.lastStampOnDisk()
        val process = logcat("-d", "--pid=$pid")
        process.inputStream.bufferedReader().useLines { lines ->
            lines.filter { stampOf(it) > known }.forEach { files.append(clean(it)) }
        }
        files.flush()
    }

    private fun follow() {
        val process = logcat("--pid=${Process.myPid()}")
        reader = process
        // A reader that starts again gets the whole log once more; the part already written is skipped.
        var known = files.lastStamp
        process.inputStream.bufferedReader().use { input: BufferedReader ->
            while (running) {
                val line = input.readLine() ?: break
                if (known.isNotEmpty()) {
                    if (stampOf(line) <= known) continue
                    known = ""
                }
                files.append(clean(line))
                if (!input.ready()) files.flush()
            }
        }
        process.destroy()
    }

    private fun logcat(vararg arguments: String): java.lang.Process =
        ProcessBuilder(listOf("logcat", "-b", "main,system,crash", "-v", "threadtime", "-v", "year", "-v", "UTC") + arguments)
            .redirectErrorStream(true)
            .start()

    private fun clean(line: String): String = ProviderDiagnostics.withoutPersonalData(line)

    private companion object {
        const val TAG = "LogCapture"
        const val RETRY_MS = 2_000L
    }
}

/** "2026-12-31 14:03:22.123" at the start of a log line in UTC; sorts as text. Empty for lines without one. */
internal fun stampOf(line: String): String =
    if (line.length >= STAMP_LENGTH && line[0].isDigit() && line[4] == '-' && line[10] == ' ') line.substring(0, STAMP_LENGTH) else ""

private const val STAMP_LENGTH = 23

/** Text files that are packed when full, oldest thrown away first once they take more than [budgetBytes]. */
internal class RollingLog(
    private val directory: File,
    private val maxFileBytes: Long = 4L * 1024 * 1024,
    private val budgetBytes: Long = 96L * 1024 * 1024,
    private val now: () -> Long = System::currentTimeMillis,
) {
    private var file: File? = null
    private var writer: BufferedWriter? = null
    private var bytes = 0L

    @Volatile
    var lastStamp: String = ""
        private set

    @Synchronized
    fun append(line: String) {
        val target = writer ?: open()
        target.write(line)
        target.newLine()
        bytes += line.length + 1
        stampOf(line).takeIf { it.isNotEmpty() }?.let { lastStamp = it }
        if (bytes >= maxFileBytes) close()
    }

    @Synchronized
    fun flush() {
        runCatching { writer?.flush() }
    }

    @Synchronized
    fun close() {
        runCatching { writer?.close() }
        writer = null
        file?.let(::pack)
        file = null
        bytes = 0L
        trim()
    }

    /** Files a killed app never got to pack. */
    @Synchronized
    fun compressLeftovers() {
        logFiles(directory).filter { it.name.endsWith(".log") && it != file }.forEach(::pack)
        trim()
    }

    @Synchronized
    fun lastStampOnDisk(): String {
        val newest = logFiles(directory).lastOrNull() ?: return ""
        return readLog(newest) { lines -> lines.map(::stampOf).filter(String::isNotEmpty).lastOrNull() }.orEmpty()
    }

    private fun open(): BufferedWriter {
        directory.mkdirs()
        val index = (logFiles(directory).lastOrNull()?.name?.substringAfter("log-")?.substringBefore('-')?.toIntOrNull() ?: 0) + 1
        val created = File(directory, "log-%05d-%d.log".format(Locale.US, index, now()))
        file = created
        return FileOutputStream(created, true).bufferedWriter().also { writer = it }
    }

    private fun pack(source: File) {
        if (source.length() == 0L) {
            source.delete()
            return
        }
        val target = File(source.path + ".gz")
        runCatching {
            GZIPOutputStream(target.outputStream()).use { output -> source.inputStream().use { it.copyTo(output) } }
            source.delete()
        }.onFailure { target.delete() }
    }

    private fun trim() {
        val kept = logFiles(directory)
        var total = kept.sumOf(File::length)
        for (old in kept.dropLast(1)) {
            if (total <= budgetBytes) return
            total -= old.length()
            old.delete()
        }
    }
}

internal fun logFiles(directory: File): List<File> =
    directory.listFiles { file -> file.name.startsWith("log-") && (file.name.endsWith(".log") || file.name.endsWith(".log.gz")) }
        .orEmpty().sortedBy { it.name }

internal fun <T> readLog(file: File, read: (Sequence<String>) -> T): T? = runCatching {
    val input = if (file.name.endsWith(".gz")) GZIPInputStream(file.inputStream()) else file.inputStream()
    input.bufferedReader().useLines(read)
}.getOrNull()
