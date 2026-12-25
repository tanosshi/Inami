package com.tanos.inami.provider.youtube.network.ytdlp

import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.StreamResult
import com.tanos.inami.model.StreamSource
import com.tanos.inami.model.YouTubeMusicResultInfo
import com.tanos.inami.model.uploaderArtistOrNull
import com.tanos.inami.network.StreamExtractor
import com.tanos.inami.network.StreamPick
import com.tanos.inami.network.YtDlpEngine
import com.tanos.inami.network.YtDlpInfo
import com.tanos.inami.network.YtDlpPlaylistEntry
import com.tanos.inami.network.YtDlpResult
import com.tanos.inami.network.expiryFromUrl
import com.tanos.inami.network.streamPlaybackHeaders
import javax.inject.Inject

class YtDlpStreamExtractor @Inject constructor(
    private val engine: YtDlpEngine,
) : StreamExtractor {

    override val backend: StreamSource = StreamSource.YT_DLP

    override suspend fun search(query: String, limit: Int): List<RemoteTrack> {
        val searchUrl = "ytsearch$limit:$query"
        val flat = engine.getFlatPlaylist(searchUrl)
        if (flat is YtDlpResult.Ok) return flat.value.mapNotNull { it.toRemoteTrackOrNull() }.take(limit)
        return when (val r = engine.getInfo(searchUrl)) {
            is YtDlpResult.Ok -> listOfNotNull(r.value.toRemoteTrackOrNull(searchUrl))
            is YtDlpResult.Err -> throw IllegalStateException("yt-dlp search failed: ${r.message}", r.cause)
        }
    }

    private fun YtDlpPlaylistEntry.toRemoteTrackOrNull(): RemoteTrack? {
        val videoId = id.videoIdOrNull() ?: id.takeIf { VIDEO_ID.matches(it) } ?: return null
        val watchUrl = "https://www.youtube.com/watch?v=$videoId"
        return RemoteTrack(
            sourceId = watchUrl,
            sourceUrl = watchUrl,
            title = title,
            artist = artist,
            album = album,
            durationMs = (durationSec ?: 0L) * 1000L,
            thumbnailUrl = thumbnailUrl,
            backend = StreamSource.YT_DLP,
            youtubeInfo = YouTubeMusicResultInfo(videoId = videoId),
        )
    }

    override suspend fun resolve(track: RemoteTrack): StreamResult = resolve(track, StreamPick())

    override suspend fun resolve(track: RemoteTrack, pick: StreamPick): StreamResult =
        when (val r = engine.getInfo(track.sourceUrl, pick.light)) {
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
            artist = uploader?.uploaderArtistOrNull(),
            durationMs = (durationSec ?: 0L) * 1000L,
            thumbnailUrl = thumbnailUrl,
            backend = StreamSource.YT_DLP,
            youtubeInfo = YouTubeMusicResultInfo(videoId = (url ?: sourceUrl).videoIdOrNull()),
        )
    }

    private companion object {
        val VIDEO_ID = Regex("[A-Za-z0-9_-]{11}")
    }

    private fun String.videoIdOrNull(): String? = when {
        "v=" in this -> substringAfter("v=").substringBefore('&')
        "youtu.be/" in this -> substringAfter("youtu.be/").substringBefore('?').substringBefore('/')
        else -> null
    }?.takeIf { it.isNotBlank() }
}
