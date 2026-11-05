package com.tanos.inami.model

import kotlinx.serialization.Serializable

/** Brings the songs played most on Last.fm lately, but missing on this device, into the library. */
@Serializable
data class LastFmLibraryImport(
    val enabled: Boolean = false,
    val period: LastFmImportPeriod = LastFmImportPeriod.MONTH,
    val mode: LastFmImportMode = LastFmImportMode.STREAM,
    val excludedArtists: Set<String> = emptySet(),
    val excludedGenres: Set<String> = emptySet(),
    val minSongs: Int = DEFAULT_MIN_SONGS,
    val maxSongs: Int = DEFAULT_MAX_SONGS,
) {
    fun normalized(): LastFmLibraryImport {
        val max = maxSongs.coerceIn(SONG_COUNT_RANGE)
        return copy(maxSongs = max, minSongs = minSongs.coerceIn(SONG_COUNT_RANGE.first, max))
    }

    companion object {
        const val DEFAULT_MIN_SONGS = 10
        const val DEFAULT_MAX_SONGS = 30
        val SONG_COUNT_RANGE = 1..100
    }
}

@Serializable
enum class LastFmImportPeriod(val label: String, val lastFmPeriod: LastFmPeriod) {
    MONTH("Last month", LastFmPeriod.MONTH),
    QUARTER("Last 3 months", LastFmPeriod.QUARTER),
}

@Serializable
enum class LastFmImportMode {
    /** Added to the library as online songs, streamed when played. */
    STREAM,

    /** Also downloaded into the music folder; each file replaces its online library song. */
    DOWNLOAD,
}
