package com.tanos.inami.model

data class ProfileUiState(
    val avatarUrl: String? = null,
    val username: String = "",
    val scrobblesToday: Int = 0,
    val totalScrobbles: Long = 0L,
    val artistCount: Int = 0,
    val albumCount: Int = 0,
    val trackCount: Int = 0,
    val isLoggedIn: Boolean = false,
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
