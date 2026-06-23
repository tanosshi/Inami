package com.tanos.inami.model

import kotlinx.serialization.Serializable

@Serializable
enum class AnimationSpeed {
    NONE,
    FAST,
    SLOW,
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
        val DEFAULT_ENABLED: List<LibraryTab> = listOf(TRACKS, ALBUMS, ARTISTS, PLAYLISTS, GENRES)
    }
}

@Serializable
enum class UiPreset {
    DEFAULT,
    SPOTIFY,
    YOUTUBE_MUSIC,
    SAMSUNG_MUSIC,
}
