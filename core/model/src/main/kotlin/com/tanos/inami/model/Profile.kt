package com.tanos.inami.model

import kotlinx.serialization.Serializable

@Serializable
data class ProfileUiState(
    val avatarUrl: String? = null,
    val username: String = "",
    val realName: String = "",
    val scrobblesToday: Int = 0,
    val totalScrobbles: Long = 0L,
    val artistCount: Int = 0,
    val albumCount: Int = 0,
    val trackCount: Int = 0,
    val recentTracks: List<LastFmRecentTrack> = emptyList(),
    val topArtists: List<LastFmArtistPlayCount> = emptyList(),
    val topTracks: List<LastFmTrackPlayCount> = emptyList(),
    val topAlbums: List<LastFmAlbumPlayCount> = emptyList(),
    val lastUpdatedEpochMillis: Long = 0L,
    val isLoggedIn: Boolean = false,
)

@Serializable
data class LastFmRecentTrack(
    val name: String,
    val artist: String,
    val album: String? = null,
    val artworkUrl: String? = null,
    val playedAtEpochSec: Long? = null,
    val isNowPlaying: Boolean = false,
)

@Serializable
data class LastFmArtistPlayCount(
    val name: String,
    val playCount: Long,
    val artworkUrl: String? = null,
)

@Serializable
data class LastFmTrackPlayCount(
    val name: String,
    val artist: String,
    val playCount: Long,
    val artworkUrl: String? = null,
)

@Serializable
data class LastFmAlbumPlayCount(
    val name: String,
    val artist: String,
    val playCount: Long,
    val artworkUrl: String? = null,
)

data class LastFmVerification(
    val profile: ProfileUiState,
)

data class LastFmProfile(
    val username: String,
    val sessionKey: String,
    val avatarUrl: String? = null,
)

data class LastFmStats(
    val totalScrobbles: Long,
    val artistCount: Int,
    val albumCount: Int,
    val trackCount: Int,
    val scrobblesToday: Int,
)

data class Scrobble(
    val artist: String,
    val track: String,
    val album: String? = null,
    val timestampSec: Long,
    val durationSec: Int? = null,
)
