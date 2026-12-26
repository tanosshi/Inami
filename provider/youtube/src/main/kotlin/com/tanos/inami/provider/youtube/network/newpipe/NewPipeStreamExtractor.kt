package com.tanos.inami.provider.youtube.network.newpipe

import android.util.Log
import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.StreamResult
import com.tanos.inami.model.StreamSource
import com.tanos.inami.model.StreamingFallbackSettings
import com.tanos.inami.model.YouTubeMusicResultInfo
import com.tanos.inami.model.uploaderArtistOrNull
import com.tanos.inami.network.StreamExtractor
import com.tanos.inami.network.StreamPick
import com.tanos.inami.network.lightestStream
import com.tanos.inami.provider.youtube.network.StreamingFallbackSettingsProvider
import com.tanos.inami.network.expiryFromUrl
import com.tanos.inami.network.isGoogleVideoUrl
import com.tanos.inami.network.streamPlaybackHeaders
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
import org.schabi.newpipe.extractor.services.youtube.extractors.YoutubeStreamExtractor
import org.schabi.newpipe.extractor.services.youtube.linkHandler.YoutubeSearchQueryHandlerFactory
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import javax.inject.Inject
import com.tanos.inami.provider.newpipe.NewPipeInitializer

private val CHANNEL_ID = Regex("UC[A-Za-z0-9_-]{22}")

internal fun youtubeChannelId(channelUrl: String?): String? = channelUrl?.let(CHANNEL_ID::find)?.value

class NewPipeStreamExtractor @Inject constructor(
    private val client: OkHttpClient,
    @Dispatcher(InamiDispatcher.IO) private val ioDispatcher: CoroutineDispatcher,
    private val fallbackSettings: StreamingFallbackSettingsProvider,
    poTokens: NewPipePoTokenProvider,
) : StreamExtractor {

    init {
        YoutubeStreamExtractor.setPoTokenProvider(poTokens)
    }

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

    override suspend fun searchSongs(query: String, limit: Int): List<RemoteTrack> = searchWith(query, limit, musicOnly = true)

    override suspend fun suggestions(query: String): List<String> = runInterruptible(ioDispatcher) {
        NewPipeInitializer.ensureInitialized(client)
        youtube.suggestionExtractor.suggestionList(query).orEmpty().map(::decodeHtmlEntities)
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

    override suspend fun resolve(track: RemoteTrack): StreamResult = resolve(track, StreamPick())

    override suspend fun resolve(track: RemoteTrack, pick: StreamPick): StreamResult = runInterruptible(ioDispatcher) {
        NewPipeInitializer.ensureInitialized(client)
        val info = StreamInfo.getInfo(youtube, track.sourceUrl)
        val playable = info.audioStreams.filter { !it.content.isNullOrBlank() }
        val best = playable.firstOrNull { pick.itag != null && it.itag == pick.itag }
            ?: (if (pick.light) playable.lightestStream { it.averageBitrate * 1_000L } else null)
            ?: playable.maxByOrNull { it.averageBitrate.takeIf { b -> b > 0 } ?: 0 }
            ?: error("NewPipe: no audio stream for ${track.sourceUrl}")

        val headers = playbackHeadersFor(best.content)
        if (isGoogleVideoUrl(best.content)) client.requireServedMedia(best.content, headers, "NewPipe")
        StreamResult(
            url = best.content,
            mimeType = best.format?.mimeType,
            bitrateKbps = best.averageBitrate.takeIf { it > 0 },
            isLossless = best.format?.name?.contains("flac", ignoreCase = true) == true,
            httpHeaders = headers,
            expiresAtMillis = expiryFromUrl(best.content),
            backend = StreamSource.NEWPIPE,
            artist = info.uploaderName?.uploaderArtistOrNull(),
            channelId = youtubeChannelId(info.uploaderUrl),
        )
    }

    private suspend fun fallbacks(): StreamingFallbackSettings =
        runCatching { fallbackSettings.get() }.getOrDefault(StreamingFallbackSettings())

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
            artist = uploaderName?.uploaderArtistOrNull(),
            durationMs = durationMs,
            thumbnailUrl = thumbnails.maxByOrNull { it.width }?.url,
            backend = StreamSource.NEWPIPE,
            youtubeInfo = YouTubeMusicResultInfo(
                resultType = "song".takeIf { fromMusicSearch },
                videoId = url.videoIdOrNull(),
                channelIds = listOfNotNull(youtubeChannelId(uploaderUrl)),
            ),
            viewCount = viewCount.coerceAtLeast(0L),
        )
    }

    private fun decodeHtmlEntities(text: String): String {
        if ('&' !in text) return text
        return HTML_ENTITY.replace(text) { match ->
            val (decimal, hex, named) = match.destructured
            val codePoint = when {
                decimal.isNotEmpty() -> decimal.toIntOrNull()
                hex.isNotEmpty() -> hex.toIntOrNull(16)
                else -> NAMED_ENTITIES[named.lowercase()]
            }
            codePoint?.takeIf(Character::isValidCodePoint)?.let { String(Character.toChars(it)) } ?: match.value
        }
    }

    private fun String.videoIdOrNull(): String? =
        substringAfter("v=", "")
            .substringBefore('&')
            .takeIf { it.isNotBlank() }

    private companion object {
        val HTML_ENTITY = Regex("&(?:#(\\d{1,7})|#[xX]([0-9a-fA-F]{1,6})|([a-zA-Z]{2,6}));")
        val NAMED_ENTITIES = mapOf("amp" to '&'.code, "quot" to '"'.code, "apos" to '\''.code, "lt" to '<'.code, "gt" to '>'.code)
        const val TAG = "NewPipeStreamExtractor"
        const val PRIMARY_SEARCH_BUDGET_MS = 6_000L

        @Suppress("unused")
        val downloaderHandle get() = NewPipe.getDownloader()
    }
}
