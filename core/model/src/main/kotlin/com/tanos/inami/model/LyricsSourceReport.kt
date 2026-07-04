package com.tanos.inami.model

data class LyricsSourceAttempt(
    val source: String,
    val matched: Boolean,
    val accuracyPercent: Int,
)

data class LyricsSourceReport(
    val attempts: List<LyricsSourceAttempt>,
    val chosen: String?,
    /** Song the report belongs to; null on legacy reports. Guards against stale reports across song changes. */
    val songId: Long? = null,
)
