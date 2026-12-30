package com.tanos.inami.model

enum class LyricsSourceState {
    CHECKING,
    CHECKED,

    /** The source could not be reached or refused, so nothing is known about its lyrics. */
    NO_ANSWER,

    /** Never asked, because another source answered first. */
    SKIPPED,

    /** Had nothing a short while ago and is asked again in a few days. */
    ASKED_RECENTLY,
}

data class LyricsSourceAttempt(
    val source: String,
    val matched: Boolean,
    val accuracyPercent: Int,
    val state: LyricsSourceState = LyricsSourceState.CHECKED,
)

data class LyricsSourceReport(
    val attempts: List<LyricsSourceAttempt>,
    val chosen: String?,
    val searching: Boolean = false,
)
