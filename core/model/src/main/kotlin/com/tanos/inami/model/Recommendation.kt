package com.tanos.inami.model

data class RecCandidate(
    val trackId: Long,
    val title: String,
    val artist: String,
    val artworkUri: String? = null,
    val genres: List<String> = emptyList(),
    val score: Float,
    val reason: String,
)

enum class BoredSignal {
    NONE,

    /** A run of early skips, either inside the sliding window or a rage run. */
    CONSECUTIVE_SKIPS,
}

data class TagWeight(
    val tag: String,
    val playCount: Int,
    val weight: Float,
)
