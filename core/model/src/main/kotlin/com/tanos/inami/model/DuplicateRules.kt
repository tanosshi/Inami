package com.tanos.inami.model

import kotlinx.serialization.Serializable

@Serializable
enum class DuplicateKeepPreference(val label: String, val description: String) {
    BEST_QUALITY("Best quality", "Highest bitrate and sample rate wins"),
    MOST_COMPLETE("Most complete tags", "The copy with the richest tags and artwork wins"),
}

@Serializable
data class DuplicateRules(
    val matchSimilarTitles: Boolean = true,
    val durationToleranceMs: Int = 2_500,
    val mergeArtists: Boolean = true,
    val keep: DuplicateKeepPreference = DuplicateKeepPreference.BEST_QUALITY,
) {
    companion object {
        val DurationToleranceRangeMs = 500..5_000
    }
}
