package com.tanos.inami.model

/** One track in a year, read from the recap store, not from the trimmed telemetry log. */
data class YearRecapSong(
    val songId: Long,
    val title: String,
    val artist: String,
    val album: String?,
    val plays: Int,
    val starts: Int,
    val skips: Int,
    val earlySkips: Int,
    val msPlayed: Long,
    val lastPlayedSec: Long,
    val sourceUrl: String?,
)

data class YearRecapArtist(
    val name: String,
    val playCount: Int,
    val msPlayed: Long,
    val songCount: Int,
)

data class YearRecapAlbum(
    val name: String,
    val artist: String,
    val playCount: Int,
    val msPlayed: Long,
)

data class YearRecapTotals(
    val songs: Int,
    val artists: Int,
    val plays: Int,
    val starts: Int,
    val skips: Int,
    val earlySkips: Int,
    val msPlayed: Long,
    val firstPlayedSec: Long,
    val lastPlayedSec: Long,
)

data class YearRecap(
    val year: Int,
    val totals: YearRecapTotals,
    val topSongs: List<YearRecapSong>,
    val mostSkippedSongs: List<YearRecapSong>,
    val topArtists: List<YearRecapArtist>,
    val topAlbums: List<YearRecapAlbum>,
    val topGenres: List<GenrePlayCount>,
)
