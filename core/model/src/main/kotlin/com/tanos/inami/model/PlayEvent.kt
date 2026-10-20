package com.tanos.inami.model

/** A listen. Streamed songs carry their own [title], [artist] and [sourceUrl]; library plays copy them from the song. */
data class PlayEvent(
    val id: Long = 0,
    val songId: Long,
    val playedAtSec: Long,
    val msPlayed: Long,
    val completed: Boolean,
    val title: String? = null,
    val artist: String? = null,
    val durationMs: Long? = null,
    val sourceUrl: String? = null,
)

data class SongPlayCount(
    val songId: Long,
    val title: String,
    val playCount: Int,
    val lastPlayedSec: Long,
)

data class RecentPlay(
    val eventId: Long,
    val songId: Long,
    val title: String,
    val artist: String,
    val album: String,
    val artworkUri: String?,
    val playedAtSec: Long,
)

data class HistorySongPlayCount(
    val songId: Long,
    val title: String,
    val artist: String,
    val album: String,
    val artworkUri: String?,
    val playCount: Int,
    val lastPlayedSec: Long,
)

data class ArtistPlayCount(
    val artistId: Long,
    val name: String,
    val playCount: Int,
)

data class GenrePlayCount(
    val genre: String,
    val playCount: Int,
)
