package com.tanos.inami.playback.session

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.media3.common.MediaMetadata
import androidx.media3.common.util.BitmapLoader
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.BitmapUtil
import androidx.media3.datasource.DataSourceBitmapLoader
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.ListeningExecutorService
import com.google.common.util.concurrent.MoreExecutors
import java.util.concurrent.Executors
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Covers the session shouldn't fetch by address itself, such as another Inami device's artwork (`inami-remote:`) or
 * online ones while data is saved. The app registers a loader for them; it runs on the session's artwork thread and
 * may block.
 */
object SessionArtworkSchemes {
    private class Entry(val applies: () -> Boolean, val load: (Uri) -> Bitmap?)

    @Volatile private var entries: Map<String, Entry> = emptyMap()

    @Synchronized
    fun register(scheme: String, applies: () -> Boolean = { true }, loader: (Uri) -> Bitmap?) {
        entries = entries + (scheme to Entry(applies, loader))
    }

    internal fun loaderFor(uri: Uri): ((Uri) -> Bitmap?)? = uri.scheme?.let { entries[it] }?.takeIf { it.applies() }?.load
}

// Every session update parcels this bitmap to system_server on main: scaled to [MAX_DIMENSION_PX], ashmem-shared.
// The next cover is prefetched so a track change publishes once, with artwork.
@UnstableApi
internal class SessionArtworkBitmapLoader(context: Context) : BitmapLoader {
    private val executor: ListeningExecutorService = MoreExecutors.listeningDecorator(
        Executors.newSingleThreadExecutor { task -> Thread(task, THREAD_NAME) },
    )

    // Power-of-two subsampling lands in [MAX_DIMENSION_PX, 2 * MAX_DIMENSION_PX); the exact fit happens after.
    private val decoder = DataSourceBitmapLoader.Builder(context)
        .setExecutorService(executor)
        .setMaximumOutputDimension(MAX_DIMENSION_PX * 2 - 1)
        .build()

    private val byUri = object : LinkedHashMap<Uri, ListenableFuture<Bitmap>>(URI_CACHE_SIZE + 1, 1f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Uri, ListenableFuture<Bitmap>>): Boolean =
            size > URI_CACHE_SIZE
    }
    private var lastData: ByteArray? = null
    private var lastDataFuture: ListenableFuture<Bitmap>? = null

    override fun supportsMimeType(mimeType: String): Boolean = decoder.supportsMimeType(mimeType)

    @Synchronized
    override fun decodeBitmap(data: ByteArray): ListenableFuture<Bitmap> {
        val cached = lastDataFuture
        val previous = lastData
        if (cached != null && previous != null && !cached.failed() &&
            (previous === data || previous.contentEquals(data))
        ) {
            return cached
        }
        return fit(decoder.decodeBitmap(data)).also {
            lastData = data
            lastDataFuture = it
        }
    }

    @Synchronized
    override fun loadBitmap(uri: Uri): ListenableFuture<Bitmap> {
        val source = SessionArtworkUri.unwrap(uri)
        byUri[source]?.takeUnless { it.failed() }?.let { return it }
        val external = SessionArtworkSchemes.loaderFor(source)
        val loaded = if (external != null) {
            executor.submit<Bitmap> { external(source) ?: throw java.io.IOException("No artwork for ${source.scheme}") }
        } else {
            decoder.loadBitmap(source)
        }
        return fit(loaded, ownsSource = external == null).also { byUri[source] = it }
    }

    /** Starts loading [metadata]'s cover by address; embedded covers only exist once the song is prepared. */
    fun prefetch(metadata: MediaMetadata) {
        if (metadata.artworkData != null) return
        metadata.artworkUri?.let(::loadBitmap)
    }

    fun release() {
        executor.shutdown()
    }

    /** [ownsSource] is false for a bitmap from outside: the app's image cache still holds and draws that one. */
    private fun fit(source: ListenableFuture<Bitmap>, ownsSource: Boolean = true): ListenableFuture<Bitmap> =
        Futures.transform(source, { scaleAndShare(it, ownsSource) }, executor)

    private fun scaleAndShare(bitmap: Bitmap, ownsSource: Boolean): Bitmap {
        val largest = max(bitmap.width, bitmap.height)
        if (largest <= MAX_DIMENSION_PX) return BitmapUtil.makeShared(bitmap)
        val scale = MAX_DIMENSION_PX.toFloat() / largest
        val scaled = Bitmap.createScaledBitmap(
            bitmap,
            (bitmap.width * scale).roundToInt().coerceAtLeast(1),
            (bitmap.height * scale).roundToInt().coerceAtLeast(1),
            true,
        )
        if (ownsSource && scaled !== bitmap) bitmap.recycle()
        return BitmapUtil.makeShared(scaled)
    }

    private fun ListenableFuture<Bitmap>.failed(): Boolean =
        isDone && (isCancelled || runCatching { Futures.getDone(this) }.isFailure)

    private companion object {
        const val MAX_DIMENSION_PX = 512
        const val URI_CACHE_SIZE = 3
        const val THREAD_NAME = "InamiSessionArtwork"
    }
}
