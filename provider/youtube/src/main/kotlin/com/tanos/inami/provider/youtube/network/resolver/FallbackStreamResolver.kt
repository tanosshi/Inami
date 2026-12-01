package com.tanos.inami.provider.youtube.network.resolver

import com.tanos.inami.model.MediaItemSpec
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.SongSource
import com.tanos.inami.model.StreamSource
import com.tanos.inami.provider.youtube.network.StreamResolver
import javax.inject.Inject

class FallbackStreamResolver @Inject constructor(
    private val resolver: FallbackMediaResolver,
) : StreamResolver {

    override suspend fun resolve(sourceUrl: String): MediaItemSpec {
        val seed = RemoteTrack(
            sourceId = sourceUrl,
            sourceUrl = sourceUrl,
            title = sourceUrl,
            artist = null,
            durationMs = 0L,
            thumbnailUrl = null,
            backend = StreamSource.YT_DLP,
        )
        val resolved = resolver.resolve(seed).getOrThrow()
        return MediaItemSpec(
            id = sourceUrl.hashCode().toString(),
            uri = resolved.url,
            title = seed.title,
            artist = seed.artist ?: "Unknown",
            artworkUri = seed.thumbnailUrl,
            source = SongSource.STREAM,
        )
    }
}
