package com.tanos.inami.remote.android

import android.content.Context
import android.content.res.AssetFileDescriptor
import android.net.Uri
import android.webkit.MimeTypeMap
import com.tanos.inami.database.PlayEventEntity
import com.tanos.inami.database.PlayStatsDao
import com.tanos.inami.database.SongDao
import com.tanos.inami.remote.host.RemoteHostAudioFile
import com.tanos.inami.remote.host.RemoteHostAudioSource
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.FileNotFoundException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Host audio from the phone's own library: MediaStore and SAF URIs opened through the ContentResolver,
 * original bytes only. Each read opens its own descriptor, so range requests never share a stream.
 */
@Singleton
class AndroidRemoteAudioSource @Inject constructor(
    @ApplicationContext private val context: Context,
    private val songs: SongDao,
    private val plays: PlayStatsDao,
) : RemoteHostAudioSource {
    override suspend fun open(songId: String): RemoteHostAudioFile? = withContext(Dispatchers.IO) {
        val song = songId.toLongOrNull()?.let { songs.getById(it) } ?: return@withContext null
        if (song.isDeleted || song.isUnavailable || song.mediaUri.isBlank()) return@withContext null
        val uri = Uri.parse(song.mediaUri)
        val size = try {
            context.contentResolver.openAssetFileDescriptor(uri, "r")?.use(::length)
        } catch (_: FileNotFoundException) { null } catch (_: SecurityException) { null } ?: return@withContext null
        if (size < 0) return@withContext null
        val mime = song.mimeType.takeIf { it.startsWith("audio/") }
            ?: MimeTypeMap.getSingleton().getMimeTypeFromExtension(song.displayName.substringAfterLast('.', "").lowercase())
            ?: "application/octet-stream"
        RemoteHostAudioFile(size, mime, "${song.id}-${song.dateModifiedSec}-$size") {
            val descriptor = context.contentResolver.openAssetFileDescriptor(uri, "r")
                ?: throw FileNotFoundException("Audio source closed")
            descriptor.createInputStream()
        }
    }

    override suspend fun recordPlay(songId: String, startedAtMs: Long, playedMs: Long, completed: Boolean): Boolean =
        withContext(Dispatchers.IO) {
            val id = songId.toLongOrNull() ?: return@withContext false
            if (songs.getById(id) == null) return@withContext false
            plays.record(PlayEventEntity(songId = id, playedAtSec = startedAtMs / 1_000, msPlayed = playedMs, completed = completed))
            true
        }

    private fun length(descriptor: AssetFileDescriptor): Long =
        descriptor.length.takeIf { it != AssetFileDescriptor.UNKNOWN_LENGTH } ?: descriptor.parcelFileDescriptor.statSize
}
