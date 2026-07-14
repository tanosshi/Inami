package com.tanos.inami.network.newpipe

import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.StreamResult
import com.tanos.inami.model.StreamSource
import com.tanos.inami.network.StreamExtractor
import com.tanos.inami.network.expiryFromUrl
import com.tanos.inami.network.streamPlaybackHeaders
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.runInterruptible
import okhttp3.OkHttpClient
import org.schabi.newpipe.extractor.InfoItem
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import javax.inject.Inject

class SoundCloudStreamExtractor @Inject constructor(
    private val client: OkHttpClient,
    @Dispatcher(InamiDispatcher.IO) private val ioDispatcher: CoroutineDispatcher,
) : StreamExtractor {

    override val backend = StreamSource.SOUNDCLOUD

    override suspend fun search(query: String, limit: Int): List<RemoteTrack> =
        runInterruptible(ioDispatcher) {
            NewPipeInitializer.ensureInitialized(client)
            val extractor = ServiceList.SoundCloud.getSearchExtractor(query)
            extractor.fetchPage()
            extractor.initialPage.items
                .asSequence()
                .filterIsInstance<StreamInfoItem>()
                .filter { it.infoType == InfoItem.InfoType.STREAM }
                .take(limit)
                .map { item ->
                    RemoteTrack(
                        sourceId = item.url.soundCloudId(),
                        sourceUrl = item.url,
                        title = item.name.orEmpty(),
                        artist = item.uploaderName,
                        durationMs = item.duration.takeIf { it > 0 }?.times(1000L) ?: 0L,
                        thumbnailUrl = item.thumbnails.maxByOrNull { it.width }?.url,
                        backend = StreamSource.SOUNDCLOUD,
                    )
                }
                .toList()
        }

    override suspend fun resolve(track: RemoteTrack): StreamResult = runInterruptible(ioDispatcher) {
        NewPipeInitializer.ensureInitialized(client)
        val info = StreamInfo.getInfo(ServiceList.SoundCloud, track.sourceUrl)
        val best = info.audioStreams
            .filter { !it.content.isNullOrBlank() }
            .maxByOrNull { it.averageBitrate.takeIf { bitrate -> bitrate > 0 } ?: 0 }
            ?: error("SoundCloud: no audio stream for ${track.sourceUrl}")

        StreamResult(
            url = best.content,
            mimeType = best.format?.mimeType,
            bitrateKbps = best.averageBitrate.takeIf { it > 0 },
            isLossless = best.format?.name?.contains("flac", ignoreCase = true) == true,
            httpHeaders = streamPlaybackHeaders(),
            expiresAtMillis = expiryFromUrl(best.content),
            backend = StreamSource.SOUNDCLOUD,
            artist = info.uploaderName?.takeIf { it.isNotBlank() },
        )
    }
}

private fun String.soundCloudId(): String =
    substringBefore('?')
        .trimEnd('/')
        .substringAfterLast('/')
        .ifBlank { this }
