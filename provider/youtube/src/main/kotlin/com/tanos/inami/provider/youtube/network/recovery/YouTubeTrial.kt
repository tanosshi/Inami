package com.tanos.inami.provider.youtube.network.recovery

import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.network.YtDlpEngine
import com.tanos.inami.network.YtDlpResult
import com.tanos.inami.provider.youtube.network.newpipe.requireServedMedia
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient

/** Asks yt-dlp for real songs and reads a piece of each, the way playback would. */
@Singleton
class YouTubeTrial @Inject constructor(
    private val engine: YtDlpEngine,
    private val client: OkHttpClient,
    private val health: YouTubeHealth,
    @param:Dispatcher(InamiDispatcher.IO) private val ioDispatcher: CoroutineDispatcher,
) {
    /** True as soon as yt-dlp gets one of these songs; a single song can be blocked for reasons of its own. */
    suspend fun toolWorks(): Boolean = listOfNotNull(REFERENCE_VIDEO, health.lastPlayedId).distinct().any { toolPlays(it) }

    suspend fun toolPlays(videoId: String): Boolean {
        health.testing = true
        return try {
            val answer = withTimeoutOrNull(TRIAL_TIMEOUT_MS) { engine.getInfo("https://www.youtube.com/watch?v=$videoId") }
            val info = (answer as? YtDlpResult.Ok)?.value ?: return false
            val url = info.url ?: return false
            runInterruptible(ioDispatcher) { client.requireServedMedia(url, info.httpHeaders, "yt-dlp trial") }
            true
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (_: Exception) {
            false
        } finally {
            health.testing = false
        }
    }

    companion object {
        /**
         * An ordinary song several megabytes long. YouTube hands short and extremely popular videos even to clients it
         * refuses everywhere else, so testing with one of those would approve a client that can't play music.
         */
        const val REFERENCE_VIDEO = "fJ9rUzIMcZQ"
        private const val TRIAL_TIMEOUT_MS = 45_000L
    }
}
