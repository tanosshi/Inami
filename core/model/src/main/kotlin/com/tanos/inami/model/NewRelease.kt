package com.tanos.inami.model

import kotlinx.serialization.Serializable

@Serializable
enum class ReleaseType(val label: String) {
    ALBUM("Album"),
    EP("EP"),
    SINGLE("Single"),
}

@Serializable
data class NewRelease(
    val artistName: String,
    val artistImageUrl: String? = null,
    val title: String,
    val coverUrl: String? = null,
    val releaseDate: String,
    val type: ReleaseType,
    val catalogId: Long,
) {
    val year: String get() = releaseDate.take(4)
}

data class NewReleaseTrack(
    val title: String,
    val artist: String,
    val durationMs: Long,
    val position: Int,
)

@Serializable
data class NewReleaseSettings(
    val minPlays: Int = 10,
    val artistLimit: Int = 15,
    val showMultiple: Boolean = true,
    val maxShown: Int = 5,
    val windowDays: Int = 60,
) {
    companion object {
        val MinPlaysRange = 1..200
        val ArtistLimitRange = 1..50
        val MaxShownRange = 2..10
        val WindowDaysRange = 7..180
    }
}
