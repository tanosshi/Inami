package com.tanos.inami.model

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonNames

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

/** Screen edge the navigation rail docks to on tablets and other wide windows. */
@Serializable
enum class NavRailSide {
    LEFT,
    RIGHT,
}

/** Look of the bottom navigation bar while [NavMode.BOTTOM] is active. */
@Serializable
enum class BottomBarStyle {
    FLOATING,
    STANDARD,
    TEXT,
    SPOTLIGHT,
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

@OptIn(ExperimentalSerializationApi::class)
@Serializable
enum class UiPreset {
    DEFAULT,
    @JsonNames("YOUTUBE_MUSIC") CLASSIC,
    @JsonNames("SAMSUNG_MUSIC") DISCOD,
    ;

    companion object {
        /** Reads a stored name, including the names older versions saved. */
        fun fromStored(name: String?): UiPreset? = when (name) {
            "SPOTIFY", "IMMERSING" -> DEFAULT
            "YOUTUBE_MUSIC" -> CLASSIC
            "SAMSUNG_MUSIC" -> DISCOD
            else -> entries.firstOrNull { it.name == name }
        }
    }
}
