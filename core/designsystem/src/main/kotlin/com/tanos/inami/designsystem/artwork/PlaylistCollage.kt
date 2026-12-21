package com.tanos.inami.designsystem.artwork

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.util.Log
import coil3.ImageLoader
import coil3.Uri
import coil3.asImage
import coil3.decode.DataSource
import coil3.fetch.FetchResult
import coil3.fetch.Fetcher
import coil3.fetch.ImageFetchResult
import coil3.request.ImageRequest
import coil3.request.Options
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.size.pxOrElse
import coil3.toBitmap
import com.tanos.inami.model.Playlist
import java.io.IOException
import java.net.URLDecoder
import java.net.URLEncoder
import kotlin.math.min
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope

/**
 * Cover for a playlist without one of its own: a 2x2 of its first four distinct song covers, like
 * Spotify's, or the first cover when there are fewer. The grid is a plain string model, so it goes
 * wherever a cover URL goes, lands in Coil's memory cache by its tiles, and changes as the songs do.
 */
object PlaylistCollage {
    const val SCHEME = "inami-collage"
    const val TILES = 4
    private const val PREFIX = "$SCHEME://grid?"

    fun model(customArtwork: String?, songArtwork: List<String?>): String? {
        if (!customArtwork.isNullOrBlank()) return customArtwork
        val distinct = songArtwork.asSequence()
            .filterNotNull()
            .filter(String::isNotBlank)
            .distinct()
            .take(TILES)
            .toList()
        return if (distinct.size == TILES) encode(distinct) else distinct.firstOrNull()
    }

    fun encode(tiles: List<String>): String =
        PREFIX + tiles.joinToString("&") { "u=" + URLEncoder.encode(it, Charsets.UTF_8.name()) }

    fun decode(data: String): List<String>? {
        if (!data.startsWith(PREFIX)) return null
        return data.removePrefix(PREFIX)
            .split('&')
            .filter { it.startsWith("u=") }
            .map { URLDecoder.decode(it.removePrefix("u="), Charsets.UTF_8.name()) }
            .takeIf { it.isNotEmpty() }
    }
}

/** The playlist's cover as every surface should show it. */
val Playlist.coverModel: String? get() = PlaylistCollage.model(customArtworkUri, artworkUris)

class PlaylistCollageFetcher(
    private val tiles: List<String>,
    private val options: Options,
    private val imageLoader: ImageLoader,
) : Fetcher {
    override suspend fun fetch(): FetchResult = try {
        compose()
    } catch (cancelled: kotlinx.coroutines.CancellationException) {
        throw cancelled
    } catch (error: Exception) {
        Log.w(TAG, "Collage failed for ${tiles.size} tiles", error)
        throw error
    }

    private suspend fun compose(): FetchResult {
        val requested = options.size.let { maxOf(it.width.pxOrElse { DEFAULT_SIDE_PX }, it.height.pxOrElse { DEFAULT_SIDE_PX }) }
        val half = (requested.coerceIn(MIN_SIDE_PX, MAX_SIDE_PX) / 2).coerceAtLeast(1)
        // Tiles go through the same loader, so they share its caches, host guard and thumbnail sizing.
        val loaded = coroutineScope { tiles.map { tile -> async { load(tile, half) } }.awaitAll() }
        val available = loaded.filterNotNull()
        if (available.isEmpty()) throw IOException("No playlist collage tile could be loaded")
        val side = half * 2
        val collage = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(collage)
        val paint = Paint(Paint.FILTER_BITMAP_FLAG)
        repeat(PlaylistCollage.TILES) { index ->
            // A tile that failed borrows another so the grid never shows a hole.
            val bitmap = loaded.getOrNull(index) ?: available[index % available.size]
            val left = (index % 2) * half
            val top = (index / 2) * half
            canvas.drawBitmap(bitmap, bitmap.centerSquare(), Rect(left, top, left + half, top + half), paint)
        }
        return ImageFetchResult(image = collage.asImage(), isSampled = true, dataSource = DataSource.MEMORY)
    }

    private suspend fun load(tile: String, sizePx: Int): Bitmap? {
        val request = ImageRequest.Builder(options.context)
            .data(tile)
            .size(sizePx)
            .allowHardware(false)
            .build()
        return (imageLoader.execute(request) as? SuccessResult)?.image?.toBitmap()
    }

    private fun Bitmap.centerSquare(): Rect {
        val edge = min(width, height)
        val left = (width - edge) / 2
        val top = (height - edge) / 2
        return Rect(left, top, left + edge, top + edge)
    }

    class Factory : Fetcher.Factory<Uri> {
        override fun create(data: Uri, options: Options, imageLoader: ImageLoader): Fetcher? {
            if (data.scheme != PlaylistCollage.SCHEME) return null
            val tiles = PlaylistCollage.decode(data.toString()) ?: return null
            return PlaylistCollageFetcher(tiles, options, imageLoader)
        }
    }

    private companion object {
        const val TAG = "PlaylistCollage"
        const val DEFAULT_SIDE_PX = 600
        const val MIN_SIDE_PX = 96
        const val MAX_SIDE_PX = 1200
    }
}
