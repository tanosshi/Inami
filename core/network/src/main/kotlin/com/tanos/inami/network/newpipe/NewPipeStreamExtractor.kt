package com.tanos.inami.network.newpipe

import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.StreamResult
import com.tanos.inami.model.StreamSource
import com.tanos.inami.model.YouTubeMusicResultInfo
import com.tanos.inami.network.StreamExtractor
import com.tanos.inami.network.expiryFromUrl
import com.tanos.inami.network.streamPlaybackHeaders
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.runInterruptible
import okhttp3.OkHttpClient
import org.schabi.newpipe.extractor.InfoItem
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.StreamingService
import org.schabi.newpipe.extractor.services.youtube.YoutubeParsingHelper
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import javax.inject.Inject

class NewPipeStreamExtractor @Inject constructor(
    private val client: OkHttpClient,
    @Dispatcher(InamiDispatcher.IO) private val ioDispatcher: CoroutineDispatcher,
) : StreamExtractor {

    override val backend: StreamSource = StreamSource.NEWPIPE

    private val youtube: StreamingService get() = ServiceList.YouTube

    override suspend fun search(query: String, limit: Int): List<RemoteTrack> =
        runInterruptible(ioDispatcher) {
            NewPipeInitializer.ensureInitialized(client)
            val extractor = youtube.getSearchExtractor(query)
            extractor.fetchPage()
            extractor.initialPage.items
                .asSequence()
                .filterIsInstance<StreamInfoItem>()
                .filter { it.infoType == InfoItem.InfoType.STREAM }
                .take(limit)
                .map { it.toRemoteTrack() }
                .toList()
        }

    override suspend fun resolve(track: RemoteTrack): StreamResult = runInterruptible(ioDispatcher) {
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

    /** VISIONOS stream URLs are fetched as the VISIONOS app, like NewPipe's own player does; browser headers would claim another client. */
    private fun playbackHeadersFor(url: String): Map<String, String> =
        if (YoutubeParsingHelper.isVisionOsStreamingUrl(url)) {
            mapOf("User-Agent" to YoutubeParsingHelper.getVisionOsUserAgent(null))
        } else {
            streamPlaybackHeaders()
        }

    private fun StreamInfoItem.toRemoteTrack(): RemoteTrack {
        val durationMs = if (duration > 0) duration * 1000L else 0L
        return RemoteTrack(
            sourceId = url.substringAfterLast('=').substringBefore('&').ifBlank { url },
            sourceUrl = url,
            title = name.orEmpty(),
            artist = uploaderName,
            durationMs = durationMs,
            thumbnailUrl = thumbnails.maxByOrNull { it.width }?.url,
            backend = StreamSource.NEWPIPE,
            youtubeInfo = YouTubeMusicResultInfo(videoId = url.videoIdOrNull()),
        )
    }

    private fun String.videoIdOrNull(): String? =
        substringAfter("v=", "")
            .substringBefore('&')
            .takeIf { it.isNotBlank() }

    private companion object {
        @Suppress("unused")
        val downloaderHandle get() = NewPipe.getDownloader()
    }
}
