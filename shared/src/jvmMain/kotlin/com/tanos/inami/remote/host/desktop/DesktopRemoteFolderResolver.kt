package com.tanos.inami.remote.host.desktop

import com.tanos.inami.data.AtomicFiles
import com.tanos.inami.database.SongEntity
import com.tanos.inami.remote.host.RemoteFolderLocation
import com.tanos.inami.remote.host.RemoteFolderLocations
import com.tanos.inami.remote.host.RemoteFolderTree
import com.tanos.inami.remote.host.RemoteHostFolderResolver
import java.nio.file.Files
import java.nio.file.Path
import java.security.SecureRandom
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow

/**
 * This PC's folders for the Remote host: each drive is a root and the song's directories are its folders
 * (R04). Folder IDs are keyed by a secret in [keyFile], so clients never learn a path.
 */
class DesktopRemoteFolderResolver(private val keyFile: Path) : RemoteHostFolderResolver {
    private val replacedKey = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    /** Emits when a damaged key was replaced: every folder ID changed, so clients refetch folders and songs. */
    override val keyReplaced: Flow<Unit> = replacedKey.asSharedFlow()

    override val tree: RemoteFolderTree by lazy { RemoteFolderTree(readOrCreateKey()) }

    override suspend fun resolve(songs: List<SongEntity>): Map<Long, RemoteFolderLocation> {
        require(songs.size <= 500)
        return songs.associate { it.id to RemoteFolderLocations.windowsFile(it.mediaUri) }
    }

    private fun readOrCreateKey(): ByteArray {
        val existed = Files.exists(keyFile)
        val stored = if (existed) runCatching { Files.readAllBytes(keyFile) }.getOrNull() else null
        RemoteFolderTree.storedKeyOrNull(stored)?.let { return it }
        val key = ByteArray(RemoteFolderTree.KEY_BYTES).also { SecureRandom().nextBytes(it) }
        AtomicFiles.write(keyFile, key)
        if (existed) replacedKey.tryEmit(Unit)
        return key
    }
}
