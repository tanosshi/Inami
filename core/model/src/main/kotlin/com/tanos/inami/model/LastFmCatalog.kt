package com.tanos.inami.model

import kotlinx.serialization.Serializable

@Serializable
data class LastFmTrackInfo(
    val title: String,
    val artist: String,
    val url: String? = null,
    val album: String? = null,
    val artworkUrl: String? = null,
    val listeners: Long? = null,
    val playCount: Long? = null,
    val userPlayCount: Long? = null,
    val loved: Boolean = false,
    val tags: List<String> = emptyList(),
    val summary: String? = null,
)

@Serializable
data class LastFmArtistInfo(
    val name: String,
    val url: String? = null,
    val imageUrl: String? = null,
    val listeners: Long? = null,
    val playCount: Long? = null,
    val userPlayCount: Long? = null,
    val tags: List<String> = emptyList(),
    val bio: String? = null,
    val similar: List<LastFmSimilarArtist> = emptyList(),
)

@Serializable
data class LastFmAlbumInfo(
    val title: String,
    val artist: String,
    val url: String? = null,
    val artworkUrl: String? = null,
    val listeners: Long? = null,
    val playCount: Long? = null,
    val userPlayCount: Long? = null,
    val tags: List<String> = emptyList(),
    val summary: String? = null,
)

@Serializable
data class LastFmSimilarArtist(
    val name: String,
    val match: Float = 0f,
    val imageUrl: String? = null,
)

@Serializable
data class LastFmSimilarTrack(
    val title: String,
    val artist: String,
    val match: Float = 0f,
    val durationMs: Long = 0L,
    val artworkUrl: String? = null,
)

enum class LastFmPeriod(val apiValue: String, val label: String) {
    WEEK("7day", "This week"),
    MONTH("1month", "This month"),
    QUARTER("3month", "Last 3 months"),
    HALF_YEAR("6month", "Last 6 months"),
    YEAR("12month", "This year"),
    OVERALL("overall", "All time"),
}

/** What the connected account listens to, each item weighted 0..1 across recent and all-time charts. */
@Serializable
data class LastFmTasteProfile(
    val tracks: List<LastFmTasteTrack> = emptyList(),
    val artists: List<LastFmTasteArtist> = emptyList(),
    val tags: List<LastFmTasteTag> = emptyList(),
) {
    val isEmpty: Boolean get() = tracks.isEmpty() && artists.isEmpty() && tags.isEmpty()
}

@Serializable
data class LastFmTasteTrack(val title: String, val artist: String, val plays: Long, val weight: Float)

@Serializable
data class LastFmTasteArtist(val name: String, val plays: Long, val weight: Float)

@Serializable
data class LastFmTasteTag(
    val name: String,
    val weight: Float,
    /** The listener's top tracks whose artist carries this tag. */
    val trackCount: Int = 0,
    val artistCount: Int = 0,
)

data class LastFmTagTaste(
    val scrobbledTracks: List<LastFmTrackPlayCount> = emptyList(),
    val artistPicks: List<LastFmTrackPlayCount> = emptyList(),
)

@Serializable
data class LastFmHomeFeed(
    val username: String = "",
    val nowPlaying: LastFmRecentTrack? = null,
    val recentTracks: List<LastFmRecentTrack> = emptyList(),
    val weeklyArtists: List<LastFmArtistPlayCount> = emptyList(),
    val weeklyTracks: List<LastFmTrackPlayCount> = emptyList(),
    val lovedTracks: List<LastFmTrackPlayCount> = emptyList(),
    val discover: List<LastFmSimilarTrack> = emptyList(),
    val scrobblesToday: Int = 0,
    val totalScrobbles: Long = 0L,
    val pendingScrobbles: Int = 0,
    val isLoading: Boolean = false,
    val error: String? = null,
) {
    val isEmpty: Boolean
        get() = recentTracks.isEmpty() && weeklyArtists.isEmpty() && weeklyTracks.isEmpty() && discover.isEmpty()
}
