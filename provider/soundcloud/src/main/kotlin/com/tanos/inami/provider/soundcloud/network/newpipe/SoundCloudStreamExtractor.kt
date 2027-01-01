package com.tanos.inami.provider.soundcloud.network.newpipe

import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.common.withVersionFromLink
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.StreamDeliveryMethod
import com.tanos.inami.model.StreamResult
import com.tanos.inami.model.StreamSource
import com.tanos.inami.model.visibleTextOrNull
import com.tanos.inami.network.StreamExtractor
import com.tanos.inami.provider.soundcloud.network.soundcloud.SoundCloudDirectClient
import com.tanos.inami.provider.soundcloud.network.soundcloud.SoundCloudUnplayableException
import com.tanos.inami.network.expiryFromUrl
import com.tanos.inami.network.soundCloudPlaybackHeaders
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.runInterruptible
import okhttp3.OkHttpClient
import org.schabi.newpipe.extractor.InfoItem
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.stream.AudioStream
import org.schabi.newpipe.extractor.stream.DeliveryMethod
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import android.util.Log
import java.net.URI
import javax.inject.Inject
import com.tanos.inami.provider.newpipe.NewPipeInitializer

class SoundCloudStreamExtractor @Inject constructor(
    private val client: OkHttpClient,
    private val directClient: SoundCloudDirectClient,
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
                    val cleanUrl = normalizeSoundCloudUrl(item.url)
                    RemoteTrack(
                        sourceId = cleanUrl.soundCloudId(),
                        sourceUrl = cleanUrl,
                        title = item.name.orEmpty(),
                        artist = item.uploaderName?.visibleTextOrNull(),
                        durationMs = item.duration.takeIf { it > 0 }?.times(1000L) ?: 0L,
                        thumbnailUrl = item.thumbnails.maxByOrNull { it.width }?.url,
                        backend = StreamSource.SOUNDCLOUD,
                        viewCount = item.viewCount.coerceAtLeast(0L),
                    ).withVersionFromLink()
                }
                .toList()
        }

    override suspend fun resolve(track: RemoteTrack): StreamResult {
        // The v2 API reads the same public track, but keeps every transcoding the extractor may drop.
        try {
            return directClient.resolve(track)
        } catch (unplayable: SoundCloudUnplayableException) {
            // NewPipe reads the same policy and fails the same way; the stand-in should start now, not after it.
            throw unplayable
        } catch (cancel: kotlinx.coroutines.CancellationException) {
            throw cancel
        } catch (error: Exception) {
            Log.i(TAG, "Direct SoundCloud resolve failed for ${track.sourceId}: ${error.message}")
        }
        return runInterruptible(ioDispatcher) { resolveWithNewPipe(track) }
    }

    override suspend fun resolveFallback(track: RemoteTrack): StreamResult =
        runInterruptible(ioDispatcher) { resolveWithNewPipe(track) }

    private fun resolveWithNewPipe(track: RemoteTrack): StreamResult {
        NewPipeInitializer.ensureInitialized(client)
        val cleanUrl = normalizeSoundCloudUrl(track.sourceUrl)
        val info = StreamInfo.getInfo(ServiceList.SoundCloud, cleanUrl)
        val best = selectSoundCloudAudioCandidate(info.audioStreams.mapNotNull(AudioStream::toCandidate))
            ?: error("SoundCloud: no playable progressive or HLS audio stream for $cleanUrl")

        return StreamResult(
            url = best.url,
            mimeType = best.mimeType,
            deliveryMethod = best.deliveryMethod,
            bitrateKbps = best.bitrateKbps,
            isLossless = best.isLossless,
            httpHeaders = soundCloudPlaybackHeaders(),
            expiresAtMillis = expiryFromUrl(best.url),
            backend = StreamSource.SOUNDCLOUD,
            artist = info.uploaderName?.visibleTextOrNull(),
        )
    }
}

internal data class SoundCloudAudioCandidate(
    val url: String,
    val mimeType: String?,
    val deliveryMethod: StreamDeliveryMethod,
    val bitrateKbps: Int?,
    val isLossless: Boolean,
)

private fun AudioStream.toCandidate(): SoundCloudAudioCandidate? {
    val method = when (deliveryMethod) {
        DeliveryMethod.PROGRESSIVE_HTTP -> StreamDeliveryMethod.PROGRESSIVE_HTTP
        DeliveryMethod.HLS -> StreamDeliveryMethod.HLS
        else -> return null
    }
    val playbackUrl = when {
        isUrl -> content
        !manifestUrl.isNullOrBlank() -> manifestUrl
        else -> null
    }?.takeIf(::isHttpUrl) ?: return null
    return SoundCloudAudioCandidate(
        url = playbackUrl,
        mimeType = format?.mimeType,
        deliveryMethod = method,
        bitrateKbps = averageBitrate.takeIf { it > 0 },
        isLossless = format?.name?.contains("flac", ignoreCase = true) == true,
    )
}

internal fun selectSoundCloudAudioCandidate(
    candidates: List<SoundCloudAudioCandidate>,
): SoundCloudAudioCandidate? =
    candidates.maxWithOrNull(
        compareBy<SoundCloudAudioCandidate>(
            { (it.bitrateKbps ?: 0) / BITRATE_QUALITY_BUCKET_KBPS },
            { it.deliveryMethod == StreamDeliveryMethod.PROGRESSIVE_HTTP },
            { it.bitrateKbps ?: 0 },
        ),
    )

private fun isHttpUrl(value: String): Boolean =
    runCatching { URI(value) }
        .getOrNull()
        ?.let { uri -> uri.host != null && (uri.scheme == "http" || uri.scheme == "https") }
        ?: false

private const val BITRATE_QUALITY_BUCKET_KBPS = 32

private fun String.soundCloudId(): String =
    substringBefore('?')
        .trimEnd('/')
        .substringAfter("soundcloud.com/", missingDelimiterValue = "")
        .ifBlank { substringBefore('?').trimEnd('/').substringAfterLast('/') }
        .ifBlank { this }

private const val TAG = "SoundCloud"

internal fun normalizeSoundCloudUrl(url: String): String {
    val trimmed = url.trim()
    if (trimmed.isBlank()) return trimmed
    val withScheme = when {
        trimmed.startsWith("http://") || trimmed.startsWith("https://") -> trimmed
        trimmed.startsWith("/") -> "https://soundcloud.com$trimmed"
        else -> "https://soundcloud.com/$trimmed"
    }
    val desktopUrl = withScheme.replace("m.soundcloud.com", "soundcloud.com")
    return desktopUrl.substringBefore('?').trimEnd('/')
}
