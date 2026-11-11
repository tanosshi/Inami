package com.tanos.inami.playback.queue

import androidx.media3.common.util.UnstableApi
import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.common.InamiResult
import com.tanos.inami.data.StreamCacheWarmer
import com.tanos.inami.data.StreamingRepository
import com.tanos.inami.model.RemoteTrack
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

@UnstableApi
@Singleton
internal class StreamCacheWarmerImpl @Inject constructor(
    private val streamingRepository: StreamingRepository,
    private val cache: StreamMediaCache,
    @param:Dispatcher(InamiDispatcher.IO) private val ioDispatcher: CoroutineDispatcher,
) : StreamCacheWarmer {

    override suspend fun warm(tracks: List<RemoteTrack>, budgetBytes: Long): Pair<Int, Long> = withContext(ioDispatcher) {
        if (!streamingRepository.isAvailable) return@withContext 0 to 0L
        var songs = 0
        var bytes = 0L
        for (track in tracks) {
            ensureActive()
            if (bytes >= budgetBytes) break
            val spec = (streamingRepository.prefetchToSpec(track) as? InamiResult.Success)?.data ?: continue
            val cached = try {
                cache.warmFully(spec, ioDispatcher)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                null
            } ?: continue
            songs++
            bytes += cached
        }
        songs to bytes
    }
}
