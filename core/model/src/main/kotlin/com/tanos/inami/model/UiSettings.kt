package com.tanos.inami.model

import kotlinx.serialization.Serializable

@Serializable
enum class AnimationSpeed {
    NONE,
    FAST,
    SLOW,
}

/** Whether motion stays expressive or turns calm: no overshoot, no looping decoration, quieter transitions. */
@Serializable
enum class ReduceMotion {
    SYSTEM,
    ON,
    OFF,
}

/** How running background work (downloads, scans, enrichment, upgrades…) is surfaced in the app. */
@Serializable
enum class ActivityIndicatorStyle {
    FLOATING_BUTTON,
    PILL_AND_SHEET,
    MINI_PLAYER_STRIP,
}

@Serializable
enum class TabIndicatorStyle {
    UNDERLINE,
    PILL,
}

@Serializable
enum class LibraryTab {
    HOME,
    TRACKS,
    ALBUMS,
    ARTISTS,
    PLAYLISTS,
    FOLDERS,
    GENRES,
    FAVOURITES,
    ;

    companion object {
        val DEFAULT_ENABLED: List<LibraryTab> = listOf(HOME, TRACKS, ALBUMS, ARTISTS, PLAYLISTS)
    }
}

@Serializable
enum class UiPreset {
    DEFAULT,
    SPOTIFY,
    YOUTUBE_MUSIC,
    SAMSUNG_MUSIC,
}
