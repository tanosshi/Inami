package com.tanos.inami.data.metadata

import android.content.Context
import android.graphics.Bitmap
import androidx.palette.graphics.Palette
import coil3.ImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.model.ArtworkPalette
import com.tanos.inami.common.MusicServerUris
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext

@Singleton
class ArtworkColorRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val imageLoader: ImageLoader,
    @Dispatcher(InamiDispatcher.Default) private val dispatcher: CoroutineDispatcher,
) {
    private val colors = lruCache<Long?>(CACHE_SIZE)
    private val palettes = lruCache<ArtworkPalette?>(PALETTE_CACHE_SIZE)

    suspend fun colorFor(artworkUri: String?): Long? {
        val key = artworkUri?.takeIf(String::isNotBlank) ?: return null
        synchronized(colors) {
            if (colors.containsKey(key)) return colors[key]
        }
        val extracted = extractColor(key)
        if (extracted != null || !key.isOnline()) synchronized(colors) { colors[key] = extracted }
        return extracted
    }

    suspend fun paletteFor(artworkUri: String?): ArtworkPalette? {
        val key = artworkUri?.takeIf(String::isNotBlank) ?: return null
        synchronized(palettes) {
            if (palettes.containsKey(key)) return palettes[key]
        }
        val extracted = extractPalette(key)
        if (extracted != null || !key.isOnline()) synchronized(palettes) { palettes[key] = extracted }
        return extracted
    }

    /** A missing online cover may only be waiting for a connection, so it is asked for again. */
    private fun String.isOnline(): Boolean = startsWith("http", ignoreCase = true) || MusicServerUris.isServer(this)

    private suspend fun extractColor(artworkUri: String): Long? = withContext(dispatcher) {
        runCatching {
            val palette = Palette.from(loadBitmap(artworkUri, 256) ?: return@runCatching null).generate()
            val rgb = palette.vibrantSwatch?.rgb
                ?: palette.lightVibrantSwatch?.rgb
                ?: palette.darkVibrantSwatch?.rgb
                ?: palette.dominantSwatch?.rgb
                ?: palette.mutedSwatch?.rgb
                ?: return@runCatching null
            opaque(rgb)
        }.getOrElse { error ->
            if (error is CancellationException) throw error
            null
        }
    }

    private suspend fun extractPalette(artworkUri: String): ArtworkPalette? = withContext(dispatcher) {
        runCatching {
            val bitmap = loadBitmap(artworkUri, PALETTE_SAMPLE_PX) ?: return@runCatching null
            val width = bitmap.width
            val height = bitmap.height
            if (width < EDGE_COLUMNS || height < 2) return@runCatching null
            val pixels = IntArray(width * height)
            bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
            val bandTop = (height * (1f - EDGE_BAND_FRACTION)).toInt().coerceIn(0, height - 1)
            val edges = List(EDGE_COLUMNS) { column ->
                averageColor(
                    pixels = pixels,
                    stride = width,
                    left = width * column / EDGE_COLUMNS,
                    right = width * (column + 1) / EDGE_COLUMNS,
                    top = bandTop,
                    bottom = height,
                )
            }
            val palette = Palette.from(bitmap).generate()
            val deep = palette.darkMutedSwatch?.rgb
                ?: palette.darkVibrantSwatch?.rgb
                ?: palette.dominantSwatch?.rgb
                ?: edges[EDGE_COLUMNS / 2]
            val accent = palette.vibrantSwatch?.rgb
                ?: palette.lightVibrantSwatch?.rgb
                ?: palette.dominantSwatch?.rgb
                ?: edges[EDGE_COLUMNS / 2]
            ArtworkPalette(
                edgeColors = edges.map(::opaque),
                deepColor = opaque(deep),
                accentColor = opaque(accent),
            )
        }.getOrElse { error ->
            if (error is CancellationException) throw error
            null
        }
    }

    private suspend fun loadBitmap(artworkUri: String, sizePx: Int): Bitmap? {
        val request = ImageRequest.Builder(context)
            .data(artworkUri)
            .size(sizePx, sizePx)
            .allowHardware(false)
            .build()
        val result = imageLoader.execute(request) as? SuccessResult ?: return null
        return result.image.toBitmap()
    }

    private fun averageColor(pixels: IntArray, stride: Int, left: Int, right: Int, top: Int, bottom: Int): Int {
        var red = 0L
        var green = 0L
        var blue = 0L
        var count = 0L
        for (y in top until bottom) {
            val row = y * stride
            for (x in left until right) {
                val pixel = pixels[row + x]
                red += (pixel shr 16) and 0xFF
                green += (pixel shr 8) and 0xFF
                blue += pixel and 0xFF
                count++
            }
        }
        if (count == 0L) return 0
        return ((red / count).toInt() shl 16) or ((green / count).toInt() shl 8) or (blue / count).toInt()
    }

    private fun opaque(rgb: Int): Long = 0xFF000000L or (rgb.toLong() and 0xFFFFFFL)

    private companion object {
        const val CACHE_SIZE = 96
        const val PALETTE_CACHE_SIZE = 32
        const val PALETTE_SAMPLE_PX = 96
        const val EDGE_COLUMNS = 3
        const val EDGE_BAND_FRACTION = 0.14f

        fun <V> lruCache(capacity: Int) = object : LinkedHashMap<String, V>(capacity, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, V>): Boolean = size > capacity
        }
    }
}
