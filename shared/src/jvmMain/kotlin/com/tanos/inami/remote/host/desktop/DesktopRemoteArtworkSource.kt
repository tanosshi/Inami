package com.tanos.inami.remote.host.desktop

import com.tanos.inami.data.PlayerController
import com.tanos.inami.database.AlbumDao
import com.tanos.inami.database.ArtistDao
import com.tanos.inami.database.PlaylistDao
import com.tanos.inami.database.SongDao
import com.tanos.inami.remote.host.RemoteArtworkEntity
import com.tanos.inami.remote.host.RemoteArtworkSize
import com.tanos.inami.remote.host.RemoteHostArtwork
import com.tanos.inami.remote.host.RemoteHostArtworkSource
import com.tanos.inami.remote.host.RemoteHostSmartPlaylists
import com.tanos.inami.remote.host.logicalHash
import com.tanos.inami.remote.host.remoteId
import java.awt.Color
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.URI
import java.nio.file.Files
import java.nio.file.Path
import javax.imageio.IIOImage
import javax.imageio.ImageIO
import javax.imageio.ImageWriteParam
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * Artwork of this PC's library for the Remote host: host IDs are resolved to the app's own artwork (the
 * embedded-art cache, local files or the online images it already shows), then served as a bounded JPEG.
 * Clients never send a path or URL.
 */
class DesktopRemoteArtworkSource(
    private val songs: SongDao,
    private val albums: AlbumDao,
    private val artists: ArtistDao,
    private val playlists: PlaylistDao,
    private val player: PlayerController,
    private val http: OkHttpClient? = null,
) : RemoteHostArtworkSource {
    override suspend fun load(entity: RemoteArtworkEntity, id: String, size: RemoteArtworkSize): RemoteHostArtwork? =
        withContext(Dispatchers.IO) {
            if (entity == RemoteArtworkEntity.PLAYLIST && RemoteHostSmartPlaylists.isSmart(id)) return@withContext null
            val localId = remoteId(id)
            val uri = when (entity) {
                RemoteArtworkEntity.SONG -> songs.getById(localId)?.takeUnless { it.isDeleted }?.artworkUri
                    ?: player.state.value.queue.firstOrNull { it.id == localId }?.artworkUri
                RemoteArtworkEntity.ALBUM -> albums.remoteByIds(listOf(localId)).firstOrNull()?.artworkUri
                RemoteArtworkEntity.ARTIST -> artists.remoteByIds(listOf(localId)).firstOrNull()?.imageUri
                RemoteArtworkEntity.PLAYLIST -> playlists.remoteByIds(listOf(localId)).firstOrNull()?.playlist?.customArtworkUri
                    ?: playlists.remoteItems(localId, -1, 0, 1).firstOrNull()?.let { songs.getById(it.songId)?.artworkUri }
            }?.takeIf { it.isNotBlank() } ?: return@withContext null
            val source = read(uri) ?: return@withContext null
            val jpeg = DesktopArtworkScaler.toJpeg(source, size.maxDimensionPx) ?: return@withContext null
            if (jpeg.size > MAX_SERVED_BYTES) return@withContext null
            RemoteHostArtwork(jpeg, "image/jpeg", logicalHash(uri, size.wireName))
        }

    private fun read(uri: String): ByteArray? = when {
        uri.startsWith("http://", ignoreCase = true) || uri.startsWith("https://", ignoreCase = true) -> fetch(uri)
        else -> localFile(uri)?.takeIf { Files.isRegularFile(it) && Files.size(it) <= DesktopArtworkScaler.MAX_SOURCE_BYTES }
            ?.let { runCatching { Files.readAllBytes(it) }.getOrNull() }
    }

    private fun localFile(uri: String): Path? = runCatching {
        if (uri.startsWith("file:", ignoreCase = true)) Path.of(URI(uri)) else Path.of(uri).takeIf { it.isAbsolute }
    }.getOrNull()

    private fun fetch(url: String): ByteArray? {
        val client = http ?: return null
        return runCatching {
            client.newCall(Request.Builder().url(url).build()).execute().use { response ->
                val body = response.body?.takeIf { response.isSuccessful } ?: return null
                if (body.contentLength() > DesktopArtworkScaler.MAX_SOURCE_BYTES) return null
                body.byteStream().use { it.readBounded(DesktopArtworkScaler.MAX_SOURCE_BYTES) }
            }
        }.getOrNull()
    }

    private fun InputStream.readBounded(limit: Long): ByteArray? {
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(64 * 1024)
        var total = 0L
        while (true) {
            val read = read(buffer)
            if (read < 0) return output.toByteArray()
            total += read
            if (total > limit) return null
            output.write(buffer, 0, read)
        }
    }

    private companion object {
        const val MAX_SERVED_BYTES = 8 * 1024 * 1024
    }
}

/** Decodes an image at no more than twice the wanted size and encodes a smooth JPEG. */
object DesktopArtworkScaler {
    const val MAX_SOURCE_BYTES = 32L * 1024 * 1024
    private const val MAX_SOURCE_PIXELS = 100_000_000L
    private const val QUALITY = 0.85f

    fun toJpeg(bytes: ByteArray, maxDimension: Int): ByteArray? = runCatching {
        ImageIO.createImageInputStream(ByteArrayInputStream(bytes)).use { input ->
            input ?: return null
            val reader = ImageIO.getImageReaders(input).asSequence().firstOrNull() ?: return null
            try {
                reader.setInput(input, true, true)
                val width = reader.getWidth(0)
                val height = reader.getHeight(0)
                if (width <= 0 || height <= 0 || width.toLong() * height > MAX_SOURCE_PIXELS) return null
                // Subsampling while decoding keeps memory near the served size, even for huge scans.
                val step = max(1, max(width, height) / (maxDimension * 2))
                val param = reader.defaultReadParam.apply { setSourceSubsampling(step, step, 0, 0) }
                encode(scaled(reader.read(0, param), maxDimension))
            } finally {
                reader.dispose()
            }
        }
    }.getOrNull()

    private fun scaled(image: BufferedImage, maxDimension: Int): BufferedImage {
        val scale = min(1.0, maxDimension.toDouble() / max(image.width, image.height))
        val width = max(1, (image.width * scale).roundToInt())
        val height = max(1, (image.height * scale).roundToInt())
        val target = BufferedImage(width, height, BufferedImage.TYPE_INT_RGB)
        val graphics = target.createGraphics()
        try {
            graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC)
            graphics.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY)
            graphics.color = Color.BLACK
            graphics.fillRect(0, 0, width, height)
            graphics.drawImage(image, 0, 0, width, height, null)
        } finally {
            graphics.dispose()
        }
        return target
    }

    private fun encode(image: BufferedImage): ByteArray? {
        val writer = ImageIO.getImageWritersByFormatName("jpeg").asSequence().firstOrNull() ?: return null
        val output = ByteArrayOutputStream()
        try {
            ImageIO.createImageOutputStream(output).use { stream ->
                writer.output = stream
                val param = writer.defaultWriteParam.apply {
                    compressionMode = ImageWriteParam.MODE_EXPLICIT
                    compressionQuality = QUALITY
                }
                writer.write(null, IIOImage(image, null, null), param)
            }
        } finally {
            writer.dispose()
        }
        return output.toByteArray()
    }
}
