package com.tanos.inami.network.ytdlp

import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.StreamResult
import com.tanos.inami.model.StreamSource
import com.tanos.inami.model.YouTubeMusicResultInfo
import com.tanos.inami.network.StreamExtractor
import com.tanos.inami.network.YtDlpEngine
import com.tanos.inami.network.YtDlpInfo
import com.tanos.inami.network.YtDlpResult
import com.tanos.inami.network.expiryFromUrl
import com.tanos.inami.network.streamPlaybackHeaders
import javax.inject.Inject

class YtDlpStreamExtractor @Inject constructor(
    private val engine: YtDlpEngine,
) : StreamExtractor {

    override val backend: StreamSource = StreamSource.YT_DLP

    override suspend fun search(query: String, limit: Int): List<RemoteTrack> {
        // TODO: yt-dlp flat `ytsearch` returns a playlist of entries. The narrow
        val searchUrl = "ytsearch$limit:$query"
        return when (val r = engine.getInfo(searchUrl)) {
            is YtDlpResult.Ok -> listOfNotNull(r.value.toRemoteTrackOrNull(searchUrl))
            is YtDlpResult.Err -> throw IllegalStateException("yt-dlp search failed: ${r.message}", r.cause)
        }
    }

    override suspend fun resolve(track: RemoteTrack): StreamResult =
        when (val r = engine.getInfo(track.sourceUrl)) {
            is YtDlpResult.Ok -> r.value.toStreamResult()
            is YtDlpResult.Err ->
                throw IllegalStateException("yt-dlp resolve failed: ${r.message}", r.cause)
        }

    private fun YtDlpInfo.toStreamResult(): StreamResult {
        val resolvedUrl = url ?: error("yt-dlp: no audio url")
        return StreamResult(
            url = resolvedUrl,
            mimeType = null,
            bitrateKbps = audioBitrateKbps,
            isLossless = audioCodec?.contains("flac", ignoreCase = true) == true,
            httpHeaders = httpHeaders.ifEmpty { streamPlaybackHeaders() },
            expiresAtMillis = expiryFromUrl(resolvedUrl),
            backend = StreamSource.YT_DLP,
        )
    }

    private fun YtDlpInfo.toRemoteTrackOrNull(sourceUrl: String): RemoteTrack? {
        val resolvedTitle = title ?: return null
        return RemoteTrack(
            sourceId = sourceUrl,
            sourceUrl = url ?: sourceUrl,
            title = resolvedTitle,
            artist = uploader,
            durationMs = (durationSec ?: 0L) * 1000L,
            thumbnailUrl = thumbnailUrl,
            backend = StreamSource.YT_DLP,
            youtubeInfo = YouTubeMusicResultInfo(videoId = (url ?: sourceUrl).videoIdOrNull()),
        )
    }

    private fun String.videoIdOrNull(): String? = when {
        "v=" in this -> substringAfter("v=").substringBefore('&')
        "youtu.be/" in this -> substringAfter("youtu.be/").substringBefore('?').substringBefore('/')
        else -> null
    }?.takeIf { it.isNotBlank() }
}
