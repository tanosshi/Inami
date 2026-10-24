package com.tanos.inami.network

import com.tanos.inami.model.MediaItemSpec

interface StreamResolver {
    suspend fun resolve(sourceUrl: String): MediaItemSpec
}
