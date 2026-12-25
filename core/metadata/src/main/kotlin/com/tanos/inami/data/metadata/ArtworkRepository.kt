package com.tanos.inami.data.metadata

import android.content.Context
import coil3.ImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/** ArtworkImage's row bucket; unsized requests decode iTunes/Deezer art at 1000-1400px. */
const val LIST_ARTWORK_PREFETCH_PX = 192

@Singleton
class ArtworkRepository @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val imageLoader: ImageLoader,
    @param:Dispatcher(InamiDispatcher.IO) private val ioDispatcher: CoroutineDispatcher,
) {
    suspend fun cachedArtworkUri(artworkUrl: String): String? {
        if (artworkUrl.isBlank()) return null
        return withContext(ioDispatcher) {
            val request = ImageRequest.Builder(context)
                .data(artworkUrl)
                .diskCacheKey(artworkUrl)
                .size(LIST_ARTWORK_PREFETCH_PX)
                .evenWhenSavingData()
                .build()
            val result = runCatching { imageLoader.execute(request) }.getOrNull()
            if (result !is SuccessResult) return@withContext null

            val diskCache = imageLoader.diskCache ?: return@withContext null
            val snapshot = runCatching { diskCache.openSnapshot(artworkUrl) }.getOrNull()
                ?: return@withContext null
            snapshot.use { snap ->
                val path = snap.data
                if (diskCache.fileSystem.exists(path)) {
                    "file://${path.toFile().absolutePath}"
                } else {
                    null
                }
            }
        }
    }
}
