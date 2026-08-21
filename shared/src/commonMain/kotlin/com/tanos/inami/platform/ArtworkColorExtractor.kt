package com.tanos.inami.platform

interface ArtworkColorExtractor {
    suspend fun colorFor(artworkUri: String?): Long?
}
