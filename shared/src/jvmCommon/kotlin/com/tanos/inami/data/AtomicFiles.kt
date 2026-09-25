package com.tanos.inami.data

import java.nio.file.AccessDeniedException
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.FileSystemException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption

/** Small state files that are either fully old or fully new, never half-written. */
object AtomicFiles {
    private val RETRY_DELAYS_MS = listOf(50L, 100L, 200L, 400L)

    /**
     * Writes [bytes] to a temporary file next to [target] and renames it over [target]. Windows reports a
     * sharing violation while another process briefly holds the file open (B18); those renames are retried.
     * Blocking: call it from an IO thread.
     */
    fun write(target: Path, bytes: ByteArray) {
        val directory = target.toAbsolutePath().parent
        Files.createDirectories(directory)
        val temp = Files.createTempFile(directory, target.fileName.toString(), ".tmp")
        try {
            Files.write(temp, bytes)
            var attempt = 0
            while (true) {
                try {
                    try {
                        Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
                    } catch (_: AtomicMoveNotSupportedException) {
                        Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING)
                    }
                    return
                } catch (failure: FileSystemException) {
                    if (failure !is AccessDeniedException && failure.reason?.contains("used by another process") != true) throw failure
                    Thread.sleep(RETRY_DELAYS_MS.getOrNull(attempt++) ?: throw failure)
                }
            }
        } finally {
            Files.deleteIfExists(temp)
        }
    }
}
