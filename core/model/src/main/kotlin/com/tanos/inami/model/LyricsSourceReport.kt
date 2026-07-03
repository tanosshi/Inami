package com.tanos.inami.model

data class LyricsSourceAttempt(
    val source: String,
    val matched: Boolean,
    val accuracyPercent: Int,
)

data class LyricsSourceReport(
    val attempts: List<LyricsSourceAttempt>,
    val chosen: String?,
)
