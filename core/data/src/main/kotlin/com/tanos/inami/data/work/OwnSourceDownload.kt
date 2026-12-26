package com.tanos.inami.data.work

import android.util.Log
import com.tanos.inami.common.InamiResult
import com.tanos.inami.data.StreamingRepository
import com.tanos.inami.model.DownloadFailureKind
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.StreamDeliveryMethod
import com.tanos.inami.model.StreamResult
import com.tanos.inami.network.YtDlpAddress
import com.tanos.inami.network.YtDlpEngine
import com.tanos.inami.network.YtDlpResult
import com.tanos.inami.network.youtubeVideoIdOf

private const val TAG = "OwnSourceDownload"

/** One for the YouTube client, one for NewPipe. */
private const val MAX_SOURCES = 2

/** Whether a failed yt-dlp download can go better with an address Inami finds itself. */
internal fun canUseOwnSource(sourceUrl: String, reason: String): Boolean {
    if (youtubeVideoIdOf(sourceUrl) == null || "postprocessing" in reason.lowercase()) return false
    return when (failureKind(reason)) {
        DownloadFailureKind.SIGN_IN_CHECK, DownloadFailureKind.NETWORK, DownloadFailureKind.PROCESSING -> true
        else -> false
    }
}

/**
 * Downloads [track] from the sources that play it, for when YouTube turns yt-dlp's own lookup away. yt-dlp still
 * transfers and converts, so the file comes out the same. Null when no source had it or [stopped] turned true.
 */
internal suspend fun downloadFromOwnSource(
    track: RemoteTrack,
    streams: StreamingRepository,
    stopped: () -> Boolean,
    transfer: suspend (StreamResult) -> YtDlpResult<String>,
): String? {
    var refused: StreamResult? = null
    repeat(MAX_SOURCES) {
        if (stopped()) return null
        val stream = when (val found = streams.resolveForDownload(track, refused)) {
            is InamiResult.Success -> found.data
            is InamiResult.Error -> {
                Log.w(TAG, "No source of our own for ${track.sourceId}", found.throwable)
                return null
            }
            InamiResult.Loading -> return null
        }
        if (stopped() || stream.deliveryMethod == StreamDeliveryMethod.HLS) return null
        when (val done = transfer(stream)) {
            is YtDlpResult.Ok -> return done.value
            is YtDlpResult.Err -> if ("403" in done.message) refused = stream else return null
        }
    }
    return null
}

internal suspend fun YtDlpEngine.downloadAddress(
    stream: StreamResult,
    track: RemoteTrack,
    outputDir: String,
    processId: String,
    audioFormat: String,
    embedThumbnail: Boolean,
    onProgress: (progress: Float, etaSeconds: Long, line: String) -> Unit,
): YtDlpResult<String> {
    val videoId = youtubeVideoIdOf(track.sourceUrl) ?: return YtDlpResult.Err("No YouTube video in ${track.sourceUrl}")
    return downloadAddress(
        address = YtDlpAddress(
            videoId = videoId,
            url = stream.url,
            mimeType = stream.mimeType,
            httpHeaders = stream.httpHeaders,
            title = track.title.ifBlank { stream.title ?: videoId },
            artist = track.artist.orEmpty().ifBlank { stream.artist.orEmpty() },
            thumbnailUrl = stream.thumbnailUrl,
        ),
        outputDir = outputDir,
        processId = processId,
        audioFormat = audioFormat,
        embedThumbnail = embedThumbnail,
        onProgress = onProgress,
    )
}
