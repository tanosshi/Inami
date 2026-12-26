package com.tanos.inami.model

import kotlinx.serialization.Serializable

@Serializable
data class ListeningHabitsSettings(
    val skipAwareRanking: Boolean = false,
    val autoPlaylists: Set<AutoPlaylistKind> = emptySet(),
    val onlineMix: OnlineMixSettings = OnlineMixSettings(),
    val autoPlaylistExcludedArtists: Set<String> = emptySet(),
    val autoPlaylistExcludedGenres: Set<String> = emptySet(),
    /** Playlists cut from how songs sound (energy, tempo, brightness), at most [maxSoundPlaylists] of them. */
    val soundPlaylists: Boolean = false,
    /** The limit from when there were six styles; only read until the user picks a [soundPlaylistCount]. */
    val soundPlaylistLimit: Int = OLD_SOUND_PLAYLIST_LIMIT,
    val soundPlaylistCount: Int? = null,
) {
    /** Settings are stored with their defaults, so the old default can't be told from a choice and moves up. */
    val maxSoundPlaylists: Int
        get() = (soundPlaylistCount ?: soundPlaylistLimit.takeIf { it != OLD_SOUND_PLAYLIST_LIMIT } ?: DEFAULT_SOUND_PLAYLIST_LIMIT)
            .coerceIn(SOUND_PLAYLIST_LIMIT_RANGE)
}

/** Below this Inami doesn't make a playlist by itself, and drops one it made unless the user edited it. */
const val MIN_AUTO_PLAYLIST_SONGS = 6

val SOUND_PLAYLIST_LIMIT_RANGE: IntRange = 1..24
const val DEFAULT_SOUND_PLAYLIST_LIMIT = 12
private const val OLD_SOUND_PLAYLIST_LIMIT = 3

@Serializable
data class OnlineMixSettings(
    val enabled: Boolean = false,
    val includeUnderplayed: Boolean = false,
    val includeForgotten: Boolean = false,
    val interval: Int = DEFAULT_ONLINE_MIX_INTERVAL,
    val lookahead: Int = DEFAULT_ONLINE_MIX_LOOKAHEAD,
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
    DISLIKED(
        playlistName = "Disliked",
        title = "Disliked",
        description = "Songs you've skipped more than played lately",
    ),
    ;

    val usesLastFmHistory: Boolean get() = this == FORGOTTEN_FAVOURITES || this == THIS_WEEK_PAST_YEARS

    /** Built from what the user turns away from, so it never feeds "more like this" or skip filtering. */
    val isNegative: Boolean get() = this == DISLIKED
}

val ONLINE_MIX_INTERVALS: List<Int> = listOf(2, 3, 4, 5)
const val DEFAULT_ONLINE_MIX_INTERVAL = 2
val ONLINE_MIX_LOOKAHEAD_RANGE: IntRange = 1..10
const val DEFAULT_ONLINE_MIX_LOOKAHEAD = 3

const val ONLINE_MIX_LOOKAHEAD_WASTEFUL_ABOVE = 6
