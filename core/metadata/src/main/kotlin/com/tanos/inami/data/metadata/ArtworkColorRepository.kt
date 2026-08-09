package com.tanos.inami.data.metadata

import android.content.Context
import androidx.palette.graphics.Palette
import coil3.ImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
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
    private val colors = object : LinkedHashMap<String, Long?>(CACHE_SIZE, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Long?>): Boolean =
            size > CACHE_SIZE
    }

    suspend fun colorFor(artworkUri: String?): Long? {
        val key = artworkUri?.takeIf(String::isNotBlank) ?: return null
        synchronized(colors) {
            if (colors.containsKey(key)) return colors[key]
        }
        val extracted = extractColor(key)
        synchronized(colors) { colors[key] = extracted }
        return extracted
    }

    private suspend fun extractColor(artworkUri: String): Long? = withContext(dispatcher) {
        runCatching {
            val request = ImageRequest.Builder(context)
                .data(artworkUri)
                .size(256, 256)
                .allowHardware(false)
                .build()
            val result = imageLoader.execute(request) as? SuccessResult ?: return@runCatching null
            val palette = Palette.from(result.image.toBitmap()).generate()
            val rgb = palette.vibrantSwatch?.rgb
                ?: palette.lightVibrantSwatch?.rgb
                ?: palette.darkVibrantSwatch?.rgb
                ?: palette.dominantSwatch?.rgb
                ?: palette.mutedSwatch?.rgb
                ?: return@runCatching null
            0xFF000000L or (rgb.toLong() and 0xFFFFFFL)
        }.getOrElse { error ->
            if (error is CancellationException) throw error
            null
        }
    }

    private companion object {
        const val CACHE_SIZE = 96
    }
}
