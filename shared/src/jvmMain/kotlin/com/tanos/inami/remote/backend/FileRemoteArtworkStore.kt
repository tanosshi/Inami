package com.tanos.inami.remote.backend

import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.FileSystemException
import java.nio.file.Files
import java.nio.file.NoSuchFileException
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * Desktop artwork cache directory under app data; excluded from backups like the rest of the Remote cache.
 * On Windows an image the UI is still showing can be locked for a moment, so replacing or deleting it is
 * retried; a delete that still fails leaves the file for the next cleanup instead of failing the load.
 */
class FileRemoteArtworkStore(
    private val directory: Path,
    private val retryDelaysMs: List<Long> = listOf(50, 150, 400),
) : RemoteArtworkFileStore {
    override suspend fun exists(name: String): Boolean = withContext(Dispatchers.IO) { Files.isRegularFile(path(name)) }

    override suspend fun write(name: String, bytes: ByteArray) = withContext(Dispatchers.IO) {
        val target = path(name)
        Files.createDirectories(directory)
        val temp = Files.createTempFile(directory, "ra_", ".tmp")
        try {
            Files.write(temp, bytes)
            retrying {
                try {
                    Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
                } catch (_: AtomicMoveNotSupportedException) {
                    Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING)
                }
            }
        } finally {
            try { Files.deleteIfExists(temp) } catch (_: FileSystemException) { }
        }
        Unit
    }

    override suspend fun delete(name: String) = withContext(Dispatchers.IO) {
        val target = path(name)
        try { retrying { Files.deleteIfExists(target) } } catch (_: FileSystemException) {
            // Still open elsewhere; the device's cache cleanup removes it later.
        }
        Unit
    }

    override fun uri(name: String): String = path(name).toUri().toString()

    private suspend fun <T> retrying(block: () -> T): T {
        for (wait in retryDelaysMs) {
            try { return block() } catch (missing: NoSuchFileException) { throw missing } catch (_: FileSystemException) { delay(wait) }
        }
        return block()
    }

    private fun path(name: String): Path {
        require(RemoteArtworkRepository.isCacheFileName(name)) { "Not a Remote artwork cache file" }
        return directory.resolve(name)
    }
}
