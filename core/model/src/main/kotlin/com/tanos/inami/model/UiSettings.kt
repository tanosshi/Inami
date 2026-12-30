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

    /** Every tab in its own container, like a connected button group. */
    CONNECTED,

    /** Page names in display type, starting with the open one. */
    HEADLINE,
}

/** Screen edge of the navigation rail on wide windows, and of the side bar on phones. */
@Serializable
enum class NavRailSide {
    LEFT,
    RIGHT,
}

/** Look of the side bar while [NavMode.SIDE] is active. */
@Serializable
enum class SideNavStyle {
    TEXT,
    ICONS,
}

/** Look of the bottom navigation bar while [NavMode.BOTTOM] is active. */
@Serializable
enum class BottomBarStyle {
    FLOATING,
    STANDARD,
    TEXT,
    SPOTLIGHT,

    /** Square connected tiles; the open one turns round. */
    BLOCKS,

    /** A floating tab pill next to the round cover of the playing song, which replaces the mini player. */
    DOCK,
}

@Serializable
enum class LibraryTab {
    HOME,
    LIBRARY,
    TRACKS,
    ALBUMS,
    ARTISTS,
    PLAYLISTS,
    FOLDERS,
    GENRES,
    FAVOURITES,
    ;

    companion object {
        /** For everyone who never picked their tabs, so an update leaves the row as it was. */
        val DEFAULT_ENABLED: List<LibraryTab> = listOf(HOME, TRACKS, ALBUMS, ARTISTS, PLAYLISTS)

        /** Stored when setup is finished for the first time: Library already opens all the other pages. */
        val NEW_INSTALL: List<LibraryTab> = listOf(HOME, LIBRARY)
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
