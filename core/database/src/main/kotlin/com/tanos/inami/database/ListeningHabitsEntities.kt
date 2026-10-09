package com.tanos.inami.database

import androidx.room.Entity
import androidx.room.Index

@Entity(
    tableName = "lastfm_song_links",
    primaryKeys = ["username", "trackKey", "songId"],
    indices = [Index("songId")],
)
data class LastFmSongLinkEntity(
    val username: String,
    val trackKey: String,
    val songId: Long,
)

data class SongIdentityRow(
    val id: Long,
    val title: String,
    val artist: String,
)

data class LastFmTrackIdentityRow(
    val trackKey: String,
    val displayTitle: String,
    val displayArtist: String,
)

data class SongHabitScoreRow(
    val id: Long,
    val albumId: Long?,
    val artistId: Long?,
    val score: Double,
)

data class PlaylistMemberRow(
    val playlistId: Long,
    val songId: Long,
)

data class RepeatCandidateRow(
    val songId: Long,
    val recentPlays: Int,
    val baselinePlays: Int,
    val recentSkips: Int,
)

data class SkipStatsRow(
    val songId: Long,
    val plays: Int,
    val earlySkips: Int,
)
