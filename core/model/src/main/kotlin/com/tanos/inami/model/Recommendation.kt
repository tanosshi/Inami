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
    CONSECUTIVE_SKIPS,
    LONG_IDLE,
    REPEAT_LOOP,
    LONG_PAUSE,
}

data class TagWeight(
    val tag: String,
    val playCount: Int,
    val weight: Float,
)
