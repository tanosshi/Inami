package com.tanos.inami.remote.host.desktop

import com.tanos.inami.database.PlayEventEntity
import com.tanos.inami.database.PlayStatsDao
import com.tanos.inami.database.SongDao
import com.tanos.inami.remote.host.RemoteHostAudioFile
import com.tanos.inami.remote.host.RemoteHostAudioSource
import java.net.URI
import java.nio.file.Files
import java.nio.file.Path
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Host audio from this PC's library: the original local file of a song, nothing else. Each read opens its own
 * stream, so range requests never share one.
 */
class DesktopRemoteAudioSource(
    private val songs: SongDao,
    private val plays: PlayStatsDao,
) : RemoteHostAudioSource {
    override suspend fun open(songId: String): RemoteHostAudioFile? = withContext(Dispatchers.IO) {
        val song = songId.toLongOrNull()?.let { songs.getById(it) } ?: return@withContext null
        if (song.isDeleted || song.isUnavailable) return@withContext null
        val file = localFile(song.mediaUri)?.takeIf { Files.isRegularFile(it) && Files.isReadable(it) } ?: return@withContext null
        val size = runCatching { Files.size(file) }.getOrNull()?.takeIf { it >= 0 } ?: return@withContext null
        val modified = runCatching { Files.getLastModifiedTime(file).toMillis() }.getOrDefault(0L)
        RemoteHostAudioFile(size, mimeType(song.mimeType, file), "${song.id}-$modified-$size") { Files.newInputStream(file) }
    }

    override suspend fun recordPlay(songId: String, startedAtMs: Long, playedMs: Long, completed: Boolean): Boolean =
        withContext(Dispatchers.IO) {
            val id = songId.toLongOrNull() ?: return@withContext false
            if (songs.getById(id) == null) return@withContext false
            plays.record(PlayEventEntity(songId = id, playedAtSec = startedAtMs / 1_000, msPlayed = playedMs, completed = completed))
            true
        }

    companion object {
        private val TYPES = mapOf(
            "mp3" to "audio/mpeg", "flac" to "audio/flac", "ogg" to "audio/ogg", "oga" to "audio/ogg", "opus" to "audio/opus",
            "m4a" to "audio/mp4", "mp4" to "audio/mp4", "aac" to "audio/aac", "wav" to "audio/wav", "wma" to "audio/x-ms-wma",
            "aiff" to "audio/aiff", "aif" to "audio/aiff", "ape" to "audio/ape", "wv" to "audio/wavpack", "alac" to "audio/mp4",
        )

        /** Only `file:` URIs and absolute paths (network shares included); streams and other URIs are not files. */
        internal fun localFile(mediaUri: String): Path? = runCatching {
            if (mediaUri.startsWith("file:", ignoreCase = true)) Path.of(URI(mediaUri))
            else Path.of(mediaUri).takeIf { it.isAbsolute }
        }.getOrNull()

        internal fun mimeType(stored: String, file: Path): String =
            stored.takeIf { it.startsWith("audio/") }
                ?: TYPES[file.fileName.toString().substringAfterLast('.', "").lowercase()]
                ?: "application/octet-stream"
    }
}
