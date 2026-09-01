package com.tanos.inami.desktop

import com.tanos.inami.platform.DesktopPlatformPaths
import java.io.BufferedWriter
import java.io.RandomAccessFile
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardOpenOption
import java.time.Instant

class DesktopLog(paths: DesktopPlatformPaths) : AutoCloseable {
    val path: Path = Path.of(paths.appDataDirectory.value).resolve("log").resolve("inami.log")
    private var writer: BufferedWriter
    private var writesSinceTrim = 0
    private val previousHandler = Thread.getDefaultUncaughtExceptionHandler()

    init {
        Files.createDirectories(path.parent)
        trimToBoundedTail()
        writer = Files.newBufferedWriter(
            path,
            StandardOpenOption.CREATE,
            StandardOpenOption.APPEND,
        )
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            write("UNCAUGHT ${thread.name}: ${error.stackTraceToString()}")
            previousHandler?.uncaughtException(thread, error)
        }
        write("START Inami Windows")
    }

    @Synchronized
    fun write(message: String) {
        val timestamp = Instant.now().toString()
        val entry = "$timestamp $message"
        println(entry)
        writer.appendLine(entry)
        writer.flush()
        writesSinceTrim += 1
        if (writesSinceTrim >= TRIM_CHECK_INTERVAL && Files.size(path) > MAX_LOG_BYTES) {
            writer.close()
            trimToBoundedTail()
            writer = Files.newBufferedWriter(path, StandardOpenOption.CREATE, StandardOpenOption.APPEND)
            writesSinceTrim = 0
        }
    }

    override fun close() {
        Thread.setDefaultUncaughtExceptionHandler(previousHandler)
        write("STOP Inami Windows")
        writer.close()
    }

    private fun trimToBoundedTail() {
        if (!Files.exists(path) || Files.size(path) <= MAX_LOG_BYTES) return
        val retainedBytes = MAX_LOG_BYTES / 2
        val tail = ByteArray(retainedBytes.toInt())
        RandomAccessFile(path.toFile(), "r").use { file ->
            file.seek(file.length() - retainedBytes)
            file.readFully(tail)
        }
        Files.write(
            path,
            tail,
            StandardOpenOption.CREATE,
            StandardOpenOption.TRUNCATE_EXISTING,
            StandardOpenOption.WRITE,
        )
    }

    private companion object {
        const val MAX_LOG_BYTES = 2L * 1024L * 1024L
        const val TRIM_CHECK_INTERVAL = 128
    }
}
