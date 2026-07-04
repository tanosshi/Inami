package com.tanos.inami.data.scan

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import com.tanos.inami.data.internal.AudioSourceFileResolver
import dagger.hilt.android.qualifiers.ApplicationContext
import org.jaudiotagger.audio.AudioFileIO
import org.jaudiotagger.tag.FieldKey
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.absoluteValue

@Singleton
internal class EmbeddedTagReader @Inject constructor(
    @ApplicationContext private val context: Context,
    private val fileResolver: AudioSourceFileResolver,
) {
    fun enrich(item: RawScanItem): RawScanItem {
        val needsTags = item.artist == UNKNOWN_ARTIST ||
            item.album == UNKNOWN_ALBUM ||
            item.durationMs <= 0L ||
            item.artworkUri == null ||
            item.bitrate == null ||
            item.mimeType == null
        if (!needsTags) return item

        val retriever = MediaMetadataRetriever()
        val tagged = try {
            retriever.setDataSource(context, Uri.parse(item.sourceUri))
            val title = retriever.string(MediaMetadataRetriever.METADATA_KEY_TITLE)
            val artist = retriever.string(MediaMetadataRetriever.METADATA_KEY_ARTIST)
                ?: retriever.string(MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST)
            val album = retriever.string(MediaMetadataRetriever.METADATA_KEY_ALBUM)
            val durationMs = retriever.string(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull() ?: 0L
            val track = retriever.string(MediaMetadataRetriever.METADATA_KEY_CD_TRACK_NUMBER)
                ?.substringBefore('/')?.trim()?.toIntOrNull() ?: 0
            val year = retriever.string(MediaMetadataRetriever.METADATA_KEY_YEAR)?.toIntOrNull()
                ?: retriever.string(MediaMetadataRetriever.METADATA_KEY_DATE)
                    ?.take(4)?.toIntOrNull() ?: 0
            val genre = retriever.string(MediaMetadataRetriever.METADATA_KEY_GENRE)
            val bitrate = retriever.string(MediaMetadataRetriever.METADATA_KEY_BITRATE)?.toIntOrNull()
            val mimeType = retriever.string(MediaMetadataRetriever.METADATA_KEY_MIMETYPE)
            val sampleRate = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
                retriever.string(MediaMetadataRetriever.METADATA_KEY_SAMPLERATE)?.toIntOrNull()
            } else {
                null
            }
            item.copy(
                title = title ?: item.title,
                artist = artist ?: item.artist,
                album = album ?: item.album,
                durationMs = if (item.durationMs > 0L) item.durationMs else durationMs,
                trackNumber = if (item.trackNumber > 0) item.trackNumber else track,
                year = if (item.year > 0) item.year else year,
                genre = genre ?: item.genre,
                artworkUri = item.artworkUri ?: extractEmbeddedArt(retriever, item.sourceUri),
                bitrate = bitrate ?: item.bitrate,
                sampleRate = sampleRate ?: item.sampleRate,
                mimeType = mimeType ?: item.mimeType,
            )
        } catch (_: Exception) {
            item
        } finally {
            runCatching { retriever.release() }
        }
        return tagged.withJaudiotaggerFallback().withFilenameFallback()
    }

    /** MediaMetadataRetriever misses genre/bitrate/sample rate for many containers; fill gaps from jaudiotagger. */
    private fun RawScanItem.withJaudiotaggerFallback(): RawScanItem {
        if (genre != null && bitrate != null && sampleRate != null) return this
        val file = fileResolver.resolveFile(sourceUri) ?: return this
        return runCatching {
            val audioFile = AudioFileIO.read(file)
            val header = audioFile.audioHeader
            val tag = audioFile.tag
            copy(
                genre = genre ?: tag?.let { t ->
                    runCatching { t.getFirst(FieldKey.GENRE) }.getOrNull()?.trim()?.takeIf { it.isNotEmpty() }
                },
                // jaudiotagger reports kbps; retriever reports bps — normalize to bps.
                bitrate = bitrate ?: header?.bitRateAsNumber?.toInt()?.takeIf { it > 0 }?.times(1000),
                sampleRate = sampleRate ?: header?.sampleRateAsNumber?.takeIf { it > 0 },
            )
        }.getOrDefault(this)
    }

    private fun RawScanItem.withFilenameFallback(): RawScanItem {
        if (artist != UNKNOWN_ARTIST || " - " !in title) return this
        val artistPart = title.substringBefore(" - ").trim()
        val titlePart = title.substringAfter(" - ").trim()
        if (artistPart.isEmpty() || titlePart.isEmpty()) return this
        return copy(artist = artistPart, title = titlePart)
    }

    private fun extractEmbeddedArt(retriever: MediaMetadataRetriever, sourceUri: String): String? {
        val bytes = retriever.embeddedPicture ?: return null
        return runCatching {
            val dir = File(context.filesDir, "embedded_artwork").apply { mkdirs() }
            val file = File(dir, "art_${sourceUri.hashCode().toLong().absoluteValue}.jpg")
            if (!file.exists() || file.length() == 0L) file.writeBytes(bytes)
            Uri.fromFile(file).toString()
        }.getOrNull()
    }

    private fun MediaMetadataRetriever.string(key: Int): String? =
        runCatching { extractMetadata(key) }.getOrNull()?.trim()?.takeIf { it.isNotEmpty() }

    private companion object {
        const val UNKNOWN_ARTIST = "Unknown Artist"
        const val UNKNOWN_ALBUM = "Unknown Album"
    }
}
