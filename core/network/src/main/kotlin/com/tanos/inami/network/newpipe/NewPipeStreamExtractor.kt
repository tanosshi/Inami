package com.tanos.inami.network.newpipe

import android.util.Log
import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.StreamResult
import com.tanos.inami.model.StreamSource
import com.tanos.inami.model.StreamingFallbackSettings
import com.tanos.inami.model.YouTubeMusicResultInfo
import com.tanos.inami.network.StreamExtractor
import com.tanos.inami.network.StreamingFallbackSettingsProvider
import com.tanos.inami.network.expiryFromUrl
import com.tanos.inami.network.streamPlaybackHeaders
import com.tanos.inami.network.youtubeVideoIdOf
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import org.schabi.newpipe.extractor.InfoItem
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.StreamingService
import org.schabi.newpipe.extractor.search.SearchExtractor
import org.schabi.newpipe.extractor.services.youtube.YoutubeParsingHelper
import org.schabi.newpipe.extractor.services.youtube.linkHandler.YoutubeSearchQueryHandlerFactory
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import javax.inject.Inject

class NewPipeStreamExtractor @Inject constructor(
    private val client: OkHttpClient,
    @Dispatcher(InamiDispatcher.IO) private val ioDispatcher: CoroutineDispatcher,
    private val directClient: YouTubeDirectClient,
    private val fallbackSettings: StreamingFallbackSettingsProvider,
) : StreamExtractor {

    override val backend: StreamSource = StreamSource.NEWPIPE

    private val youtube: StreamingService get() = ServiceList.YouTube

    override suspend fun search(query: String, limit: Int): List<RemoteTrack> {
        if (!fallbacks().youTubeMusicSearchFallback) return searchWith(query, limit, musicOnly = false)
        val primary = try {
            // Leave the YouTube Music retry part of the caller's search budget.
            return withTimeout(PRIMARY_SEARCH_BUDGET_MS) { searchWith(query, limit, musicOnly = false) }
        } catch (timeout: TimeoutCancellationException) {
            timeout
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (error: Exception) {
            error
        }
        // The caller's own deadline also arrives as a timeout; only our search budget running out may continue.
        currentCoroutineContext().ensureActive()
        Log.i(TAG, "YouTube search failed (${primary.javaClass.simpleName}); retrying on YouTube Music")
        return try {
            searchWith(query, limit, musicOnly = true)
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (error: Exception) {
            throw error.apply { addSuppressed(primary) }
        }
    }

    private suspend fun searchWith(query: String, limit: Int, musicOnly: Boolean): List<RemoteTrack> =
        runInterruptible(ioDispatcher) {
            NewPipeInitializer.ensureInitialized(client)
            val extractor: SearchExtractor = if (musicOnly) {
                youtube.getSearchExtractor(query, listOf(YoutubeSearchQueryHandlerFactory.MUSIC_SONGS), "")
            } else {
                youtube.getSearchExtractor(query)
            }
            extractor.fetchPage()
            extractor.initialPage.items
                .asSequence()
                .filterIsInstance<StreamInfoItem>()
                .filter { it.infoType == InfoItem.InfoType.STREAM }
                .take(limit)
                .map { it.toRemoteTrack(musicOnly) }
                .toList()
        }

    override suspend fun resolve(track: RemoteTrack): StreamResult {
        val videoId = (track.youtubeInfo?.videoId ?: youtubeVideoIdOf(track.sourceUrl))
            ?.takeIf { fallbacks().directClientFallback }
            ?: return resolveWithNewPipe(track)
        if (directClient.isPreferred) {
            try {
                return directClient.resolve(videoId)
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (error: Exception) {
                Log.i(TAG, "visionOS client failed for $videoId; back to NewPipe", error)
                directClient.stopPreferring()
                return resolveWithNewPipe(track)
            }
        }
        val newPipeError = try {
            return resolveWithNewPipe(track)
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (error: Exception) {
            error
        }
        Log.i(TAG, "NewPipe failed for $videoId (${newPipeError.javaClass.simpleName}); asking as visionOS")
        return try {
            directClient.resolve(videoId).also { directClient.preferForAWhile() }
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (directError: Exception) {
            // NewPipe's error stays the headline: callers look for DRM, removal and bot-check wording in it.
            throw newPipeError.apply { addSuppressed(directError) }
        }
    }

    private suspend fun resolveWithNewPipe(track: RemoteTrack): StreamResult = runInterruptible(ioDispatcher) {
        NewPipeInitializer.ensureInitialized(client)
        val info = StreamInfo.getInfo(youtube, track.sourceUrl)
        val best = info.audioStreams
            .filter { !it.content.isNullOrBlank() }
            .maxByOrNull { it.averageBitrate.takeIf { b -> b > 0 } ?: 0 }
            ?: error("NewPipe: no audio stream for ${track.sourceUrl}")

        StreamResult(
            url = best.content,
            mimeType = best.format?.mimeType,
            bitrateKbps = best.averageBitrate.takeIf { it > 0 },
            isLossless = best.format?.name?.contains("flac", ignoreCase = true) == true,
            httpHeaders = playbackHeadersFor(best.content),
            expiresAtMillis = expiryFromUrl(best.content),
            backend = StreamSource.NEWPIPE,
            artist = info.uploaderName?.takeIf { it.isNotBlank() },
        )
    }

    private suspend fun fallbacks(): StreamingFallbackSettings =
        runCatching { fallbackSettings.get() }.getOrDefault(StreamingFallbackSettings())

    /** VISIONOS stream URLs are fetched as the VISIONOS app, like NewPipe's own player does; browser headers would claim another client. */
    private fun playbackHeadersFor(url: String): Map<String, String> =
        if (YoutubeParsingHelper.isVisionOsStreamingUrl(url)) {
            mapOf("User-Agent" to YoutubeParsingHelper.getVisionOsUserAgent(null))
        } else {
            streamPlaybackHeaders()
        }

    private fun StreamInfoItem.toRemoteTrack(fromMusicSearch: Boolean): RemoteTrack {
        val durationMs = if (duration > 0) duration * 1000L else 0L
        return RemoteTrack(
            sourceId = url.substringAfterLast('=').substringBefore('&').ifBlank { url },
            sourceUrl = url,
            title = name.orEmpty(),
            artist = uploaderName,
            durationMs = durationMs,
            thumbnailUrl = thumbnails.maxByOrNull { it.width }?.url,
            backend = StreamSource.NEWPIPE,
            youtubeInfo = YouTubeMusicResultInfo(
                resultType = "song".takeIf { fromMusicSearch },
                videoId = url.videoIdOrNull(),
            ),
        )
    }

    private fun String.videoIdOrNull(): String? =
        substringAfter("v=", "")
            .substringBefore('&')
            .takeIf { it.isNotBlank() }

    private companion object {
        const val TAG = "NewPipeStreamExtractor"
        const val PRIMARY_SEARCH_BUDGET_MS = 6_000L

        @Suppress("unused")
        val downloaderHandle get() = NewPipe.getDownloader()
    }
}
