package com.tanos.inami.provider.youtube.network.newpipe

import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.common.OnlineRowPurpose
import com.tanos.inami.provider.youtube.data.internal.SearchPipeline
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.StreamSource
import com.tanos.inami.model.YouTubeMusicResultInfo
import com.tanos.inami.model.uploaderArtistOrNull
import java.net.URI
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.runInterruptible
import okhttp3.OkHttpClient
import org.schabi.newpipe.extractor.InfoItem
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import com.tanos.inami.network.RelatedTracksSource
import javax.inject.Inject
import com.tanos.inami.provider.newpipe.NewPipeInitializer

class NewPipeRelatedItemsProvider @Inject constructor(
    private val client: OkHttpClient,
    @Dispatcher(InamiDispatcher.IO) private val ioDispatcher: CoroutineDispatcher,
) : RelatedTracksSource {
    override suspend fun related(seedUrl: String, limit: Int): List<RemoteTrack> =
        runInterruptible(ioDispatcher) {
            NewPipeInitializer.ensureInitialized(client)
            StreamInfo.getInfo(ServiceList.YouTube, seedUrl).relatedItems
                .asSequence()
                .filterIsInstance<StreamInfoItem>()
                .filter { it.infoType == InfoItem.InfoType.STREAM }
                .filter { it.duration > 0L && it.name?.isNotBlank() == true }
                .mapNotNull { it.toRemoteTrack() }
                .distinctBy(RemoteTrack::sourceId)
                .toList()
                .let { SearchPipeline.cleanOnlineRows(it, OnlineRowPurpose.DISCOVERY) }
                .take(limit.coerceIn(1, MAX_RELATED_ITEMS))
        }

    private fun StreamInfoItem.toRemoteTrack(): RemoteTrack? {
        val id = youtubeVideoId(url) ?: return null
        return RemoteTrack(
            sourceId = id,
            sourceUrl = url,
            title = name.orEmpty(),
            artist = uploaderName?.uploaderArtistOrNull(),
            durationMs = duration * 1_000L,
            thumbnailUrl = thumbnails.maxByOrNull { it.width }?.url,
            backend = StreamSource.NEWPIPE,
            youtubeInfo = YouTubeMusicResultInfo(videoId = id, channelIds = listOfNotNull(youtubeChannelId(uploaderUrl))),
        )
    }

    private fun youtubeVideoId(value: String): String? {
        val uri = runCatching { URI(value) }.getOrNull() ?: return null
        val host = uri.host?.lowercase().orEmpty()
        val id = when {
            host == "youtu.be" || host.endsWith(".youtu.be") -> uri.path.orEmpty().trim('/').substringBefore('/')
            host == "youtube.com" || host.endsWith(".youtube.com") -> uri.rawQuery.orEmpty()
                .split('&')
                .firstNotNullOfOrNull { part ->
                    part.substringBefore('=', "").takeIf { it == "v" }
                        ?.let { part.substringAfter('=', "") }
                }
            else -> null
        }
        return id?.takeIf { it.matches(VIDEO_ID) }
    }

    private companion object {
        const val MAX_RELATED_ITEMS = 50
        val VIDEO_ID = Regex("^[A-Za-z0-9_-]{11}$")
    }
}
