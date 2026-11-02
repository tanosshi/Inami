package com.tanos.inami.model

import kotlinx.serialization.Serializable

@Serializable
data class ListeningHabitsSettings(
    val skipAwareRanking: Boolean = false,
    val autoPlaylists: Set<AutoPlaylistKind> = emptySet(),
    val onlineMix: OnlineMixSettings = OnlineMixSettings(),
    val autoPlaylistExcludedArtists: Set<String> = emptySet(),
    val autoPlaylistExcludedGenres: Set<String> = emptySet(),
)

@Serializable
data class OnlineMixSettings(
    val enabled: Boolean = false,
    val includeUnderplayed: Boolean = false,
    val includeForgotten: Boolean = false,
    val interval: Int = DEFAULT_ONLINE_MIX_INTERVAL,
    /** How many online picks the queue keeps lined up ahead of the playing song. */
    val lookahead: Int = DEFAULT_ONLINE_MIX_LOOKAHEAD,
    /** The queue becomes a Song Radio of the playing song, without songs already in the library. */
    val onlineOnly: Boolean = false,
    /** The radio starts only from a long press on the shuffle button; a tap stays plain Smart Shuffle. */
    val holdToStart: Boolean = false,
) {

    val kinds: Set<OnlineMixKind>
        get() = buildSet {
            add(OnlineMixKind.SIMILAR)
            if (includeUnderplayed) add(OnlineMixKind.UNDERPLAYED)
            if (includeForgotten) add(OnlineMixKind.FORGOTTEN)
        }
}

@Serializable
enum class OnlineMixKind(val label: String) {
    SIMILAR("Similar"),
    UNDERPLAYED("Underplayed"),
    FORGOTTEN("Forgotten"),
}

@Serializable
enum class AutoPlaylistKind(val playlistName: String, val title: String, val description: String) {
    ON_REPEAT(
        playlistName = "On repeat lately",
        title = "On repeat lately",
        description = "Songs you suddenly play far more than usual",
    ),
    FORGOTTEN_FAVOURITES(
        playlistName = "Forgotten favourites",
        title = "Forgotten favourites",
        description = "Songs you loved that have gone quiet for months",
    ),
    THIS_WEEK_PAST_YEARS(
        playlistName = "This week, years ago",
        title = "This week, years ago",
        description = "What you played this same week in earlier years",
    ),
}

val ONLINE_MIX_INTERVALS: List<Int> = listOf(2, 3, 4, 5)
const val DEFAULT_ONLINE_MIX_INTERVAL = 2
val ONLINE_MIX_LOOKAHEAD_RANGE: IntRange = 1..10
const val DEFAULT_ONLINE_MIX_LOOKAHEAD = 3

/** Beyond this many picks lined up, most are found and downloaded long before they could play. */
const val ONLINE_MIX_LOOKAHEAD_WASTEFUL_ABOVE = 6
