package com.tanos.inami.data.scan

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import com.tanos.inami.data.internal.AudioSourceFileResolver
import dagger.hilt.android.qualifiers.ApplicationContext
import org.jaudiotagger.audio.AudioFileIO
import org.jaudiotagger.tag.FieldKey
import java.io.File
import java.io.FileInputStream
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.absoluteValue

@Singleton
internal class EmbeddedTagReader @Inject constructor(
    @ApplicationContext private val context: Context,
    private val fileResolver: AudioSourceFileResolver,
) {
    private val albumArtProbes = ConcurrentHashMap<String, Boolean>()

    fun enrich(item: RawScanItem): RawScanItem {
        if (DsdTagReader.isDsdName(item.displayName) || item.mimeType.isDsdMime()) {
            return enrichDsd(item)?.withFilenameFallback() ?: item.withFilenameFallback()
        }
        val artworkUsable = isUsableArtwork(item.artworkUri)
        val needsTags = item.artist == UNKNOWN_ARTIST ||
            item.album == UNKNOWN_ALBUM ||
            item.albumFromFolder ||
            item.durationMs <= 0L ||
            !artworkUsable ||
            item.bitrate == null ||
            item.mimeType == null
        if (!needsTags) return item

        val retriever = MediaMetadataRetriever()
        val tagged = try {
            if (item.sourceUri.isWebAddress()) {
                retriever.setDataSource(item.sourceUri, emptyMap())
            } else {
                retriever.setDataSource(context, Uri.parse(item.sourceUri))
            }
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
                album = album ?: item.taglessAlbum(),
                albumFromFolder = false,
                durationMs = if (item.durationMs > 0L) item.durationMs else durationMs,
                trackNumber = if (item.trackNumber > 0) item.trackNumber else track,
                year = if (item.year > 0) item.year else year,
                genre = genre ?: item.genre,
                artworkUri = if (artworkUsable) item.artworkUri else extractEmbeddedArt(retriever, item.sourceUri),
                bitrate = bitrate ?: item.bitrate,
                sampleRate = sampleRate ?: item.sampleRate,
                mimeType = audioMimeType(item.displayName, mimeType ?: item.mimeType),
            )
        } catch (_: Exception) {
            if (artworkUsable) item else item.copy(artworkUri = null)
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

    private fun enrichDsd(item: RawScanItem): RawScanItem? = runCatching {
        context.contentResolver.openFileDescriptor(Uri.parse(item.sourceUri), "r")?.use { descriptor ->
            FileInputStream(descriptor.fileDescriptor).channel.use { channel ->
                val tags = DsdTagReader.read(channel) ?: return@use null
                item.copy(
                    title = tags.title ?: item.title,
                    artist = tags.artist ?: tags.albumArtist ?: item.artist,
                    album = tags.album ?: item.taglessAlbum(),
                    albumFromFolder = false,
                    durationMs = tags.durationMs.takeIf { it > 0 } ?: item.durationMs,
                    trackNumber = if (item.trackNumber > 0) item.trackNumber else tags.trackNumber ?: 0,
                    year = if (item.year > 0) item.year else tags.year ?: 0,
                    genre = tags.genre ?: item.genre,
                    artworkUri = tags.artwork?.let { saveArtwork(it, item.sourceUri) }
                        ?: item.artworkUri?.takeIf { isUsableArtwork(it) },
                    bitrate = tags.bitrate,
                    sampleRate = tags.dsdRateHz,
                    mimeType = tags.mimeType,
                    trackGainDb = tags.trackGainDb ?: item.trackGainDb,
                    albumGainDb = tags.albumGainDb ?: item.albumGainDb,
                )
            }
        }
    }.getOrNull()

    /** No album tag: a folder-named album from MediaStore is not a real album. */
    private fun RawScanItem.taglessAlbum(): String = if (albumFromFolder) UNKNOWN_ALBUM else album

    private fun String?.isDsdMime(): Boolean =
        this?.lowercase()?.let { it.contains("dsf") || it.contains("dff") || it.contains("dsd") } == true

    private fun RawScanItem.withFilenameFallback(): RawScanItem {
        if (artist != UNKNOWN_ARTIST || " - " !in title) return this
        val artistPart = title.substringBefore(" - ").trim()
        val titlePart = title.substringAfter(" - ").trim()
        if (artistPart.isEmpty() || titlePart.isEmpty()) return this
        return copy(artist = artistPart, title = titlePart)
    }

    /**
     * MediaStore hands out an albumart URI for every album id, but it resolves to nothing when the file MediaStore
     * picked for that album has no cover (or a cover it cannot parse, like Opus picture blocks). Probed once per
     * album per scan.
     */
    fun isUsableArtwork(artworkUri: String?): Boolean {
        if (artworkUri == null) return false
        if (!artworkUri.startsWith(MEDIASTORE_ALBUM_ART)) return true
        albumArtProbes[artworkUri]?.let { return it }
        val usable = runCatching {
            context.contentResolver.openFileDescriptor(Uri.parse(artworkUri), "r")?.use { it.statSize != 0L } == true
        }.getOrDefault(false)
        albumArtProbes[artworkUri] = usable
        return usable
    }

    fun clearArtworkProbes() = albumArtProbes.clear()

    private fun extractEmbeddedArt(retriever: MediaMetadataRetriever, sourceUri: String): String? =
        retriever.embeddedPicture?.let { saveArtwork(it, sourceUri) }

    private fun saveArtwork(bytes: ByteArray, sourceUri: String): String? {
        return runCatching {
            val dir = File(context.filesDir, "embedded_artwork").apply { mkdirs() }
            // Thousands of songs on another machine would each store a copy of their album's cover.
            val name = if (sourceUri.isWebAddress()) UUID.nameUUIDFromBytes(bytes).toString() else "${sourceUri.hashCode().toLong().absoluteValue}"
            val file = coverFile(dir, name, bytes)
            if (!file.exists() || file.length() == 0L) file.writeBytes(bytes)
            Uri.fromFile(file).toString()
        }.getOrNull()
    }

    /** Whether [cover] was taken out of the same song file as [saved], after its picture changed. */
    fun isNewerCover(cover: String?, saved: String?): Boolean =
        cover != saved && coverSong(cover) != null && coverSong(cover) == coverSong(saved)

    private fun MediaMetadataRetriever.string(key: Int): String? =
        runCatching { extractMetadata(key) }.getOrNull()?.trim()?.takeIf { it.isNotEmpty() }

    private fun String.isWebAddress(): Boolean = startsWith("http://") || startsWith("https://")

    internal companion object {
        private val COVER_FILE = Regex("/embedded_artwork/art_(\\d+)(?:_[0-9a-f-]+)?\\.jpg$")

        private fun coverSong(uri: String?): String? = uri?.let(COVER_FILE::find)?.groupValues?.get(1)

        /** A changed picture gets a new name: image caches keep showing the old one under the old name. */
        fun coverFile(dir: File, name: String, bytes: ByteArray): File {
            val first = File(dir, "art_$name.jpg")
            val isSame = !first.exists() || first.length() == 0L ||
                (first.length() == bytes.size.toLong() && first.readBytes().contentEquals(bytes))
            return if (isSame) first else File(dir, "art_${name}_${UUID.nameUUIDFromBytes(bytes)}.jpg")
        }

        const val UNKNOWN_ARTIST = "Unknown Artist"
        const val UNKNOWN_ALBUM = "Unknown Album"
        private const val MEDIASTORE_ALBUM_ART = "content://media/external/audio/albumart/"
    }
}
