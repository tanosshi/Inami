package com.tanos.inami.network

import com.tanos.inami.model.MediaItemSpec

interface StreamResolver {
    suspend fun resolve(sourceUrl: String): MediaItemSpec
}

class NoopStreamResolver : StreamResolver {
    override suspend fun resolve(sourceUrl: String): MediaItemSpec {
        // TODO: replace with YoutubeDL.getInfo(...) → pick best audio format → MediaItemSpec,
        return MediaItemSpec(
            id = sourceUrl.hashCode().toString(),
            uri = sourceUrl,
            title = "Unresolved stream",
            artist = "Unknown",
        )
    }
}
