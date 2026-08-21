package com.tanos.inami.desktop

import com.tanos.inami.platform.DesktopPlatformPaths
import java.io.BufferedWriter
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardOpenOption
import java.time.Instant

class DesktopLog(paths: DesktopPlatformPaths) : AutoCloseable {
    val path: Path = Path.of(paths.appDataDirectory.value).resolve("log").resolve("inami.log")
    private val writer: BufferedWriter
    private val previousHandler = Thread.getDefaultUncaughtExceptionHandler()

    init {
        Files.createDirectories(path.parent)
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
        writer.append(Instant.now().toString()).append(' ').appendLine(message)
        writer.flush()
    }

    override fun close() {
        Thread.setDefaultUncaughtExceptionHandler(previousHandler)
        write("STOP Inami Windows")
        writer.close()
    }
}
