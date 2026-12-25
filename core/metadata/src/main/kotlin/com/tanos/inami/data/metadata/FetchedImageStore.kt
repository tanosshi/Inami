package com.tanos.inami.data.metadata

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import coil3.ImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext

/**
 * Keeps covers and artist photos that a source returned as files in app storage, so library rows point at a local
 * file instead of the source's URL. Coil's disk cache evicts; without this, a cover would be fetched again from a
 * source the user has since uninstalled. Large originals are scaled down to [MAX_EDGE_PX].
 */
@Singleton
class FetchedImageStore @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val imageLoader: ImageLoader,
    @param:Dispatcher(InamiDispatcher.IO) private val ioDispatcher: CoroutineDispatcher,
) {
    private val dir: File by lazy { File(context.filesDir, DIR_NAME).apply { mkdirs() } }

    /** The local file URI for [url], downloading it once; [url] itself when it is already local or the copy fails. */
    suspend fun keep(url: String?): String? {
        if (url.isNullOrBlank() || !url.isRemote()) return url
        return withContext(ioDispatcher) {
            val target = File(dir, "${url.sha1()}.img")
            if (target.length() > 0L) return@withContext Uri.fromFile(target).toString()
            try {
                copyFromCache(url, target)?.let { Uri.fromFile(it).toString() } ?: url
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                url
            }
        }
    }

    private suspend fun copyFromCache(url: String, target: File): File? {
        val request = ImageRequest.Builder(context)
            .data(url)
            .diskCacheKey(url)
            .size(LIST_ARTWORK_PREFETCH_PX)
            .evenWhenSavingData()
            .build()
        if (imageLoader.execute(request) !is SuccessResult) return null
        val cache = imageLoader.diskCache ?: return null
        val source = cache.openSnapshot(url)?.use { it.data.toFile() }?.takeIf(File::exists) ?: return null
        val partial = File(dir, "${target.name}.part")
        val written = if (source.length() > MAX_COPY_BYTES) downscale(source, partial) else {
            source.copyTo(partial, overwrite = true)
            true
        }
        if (!written || partial.length() == 0L || !partial.renameTo(target)) {
            partial.delete()
            return null
        }
        return target
    }

    private fun downscale(source: File, out: File): Boolean {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(source.path, bounds)
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= MAX_EDGE_PX) sample *= 2
        val bitmap = BitmapFactory.decodeFile(source.path, BitmapFactory.Options().apply { inSampleSize = sample })
            ?: return false
        return try {
            out.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, it) }
        } finally {
            bitmap.recycle()
        }
    }

    private fun String.isRemote() = startsWith("https://", ignoreCase = true) || startsWith("http://", ignoreCase = true)

    private fun String.sha1(): String =
        MessageDigest.getInstance("SHA-1").digest(toByteArray()).joinToString("") { "%02x".format(it) }

    companion object {
        const val DIR_NAME = "fetched_artwork"
        private const val MAX_COPY_BYTES = 1_500_000L
        private const val MAX_EDGE_PX = 1400
        private const val JPEG_QUALITY = 90

        /** True for a file this store wrote: still a fetched cover, so a later enrichment may replace it. */
        fun isStoredCopy(uri: String?): Boolean = uri?.contains("/$DIR_NAME/") == true
    }
}
