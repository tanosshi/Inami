package com.tanos.inami.model

enum class AnimationSpeed {
    NONE,
    FAST,
    SLOW,
}

enum class TabIndicatorStyle {
    UNDERLINE,
    PILL,
}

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
        val DEFAULT_ENABLED: List<LibraryTab> = listOf(TRACKS, ALBUMS, ARTISTS, PLAYLISTS)
    }
}

enum class UiPreset {
    DEFAULT,
    SPOTIFY,
    YOUTUBE_MUSIC,
    SAMSUNG_MUSIC,
}
