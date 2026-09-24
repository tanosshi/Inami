package com.tanos.inami.remote.backend

import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Desktop artwork cache directory under app data; excluded from backups like the rest of the Remote cache. */
class FileRemoteArtworkStore(private val directory: Path) : RemoteArtworkFileStore {
    override suspend fun exists(name: String): Boolean = withContext(Dispatchers.IO) { Files.isRegularFile(path(name)) }

    override suspend fun write(name: String, bytes: ByteArray) = withContext(Dispatchers.IO) {
        val target = path(name)
        Files.createDirectories(directory)
        val temp = Files.createTempFile(directory, "ra_", ".tmp")
        try {
            Files.write(temp, bytes)
            try {
                Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
            } catch (_: AtomicMoveNotSupportedException) {
                Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING)
            }
        } finally {
            Files.deleteIfExists(temp)
        }
        Unit
    }

    override suspend fun delete(name: String) = withContext(Dispatchers.IO) {
        Files.deleteIfExists(path(name))
        Unit
    }

    override fun uri(name: String): String = path(name).toUri().toString()

    private fun path(name: String): Path {
        require(RemoteArtworkRepository.isCacheFileName(name)) { "Not a Remote artwork cache file" }
        return directory.resolve(name)
    }
}
