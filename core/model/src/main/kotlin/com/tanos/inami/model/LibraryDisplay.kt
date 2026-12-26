package com.tanos.inami.model

import kotlinx.serialization.Serializable

@Serializable
data class LibraryDisplaySettings(
    val pinAutoPlaylists: Boolean = false,
    /** Name of the library sort field the playlists tab uses. */
    val playlistsSort: String = "TITLE",
    val playlistsSortDescending: Boolean = false,
    val recycleBinEnabled: Boolean = true,
    val playlistScreenStyle: PlaylistScreenStyle = PlaylistScreenStyle.POSTER,
    val playlistsLayout: CollectionLayout = CollectionLayout.LIST,
    val albumsLayout: CollectionLayout = CollectionLayout.GRID,
    val artistsLayout: CollectionLayout = CollectionLayout.LIST,
    val artistGridShape: ArtistGridShape = ArtistGridShape.CIRCLE,
)

@Serializable
enum class ArtistGridShape(val label: String, val description: String) {
    CIRCLE("Circle", "Round photos"),
    ROUNDED("Rounded", "Soft, nearly round"),
    APP_CORNERS("Your corners", "Matches your corner radius"),
}

/** How an opened playlist is laid out. */
@Serializable
enum class PlaylistScreenStyle(val label: String, val description: String) {
    CLASSIC("Classic", "Cover beside the title"),
    POSTER("Poster", "Full-width cover"),
}

/** How the playlists, albums and artists tabs lay out their entries. */
@Serializable
enum class CollectionLayout(val label: String, val description: String) {
    LIST("List", "Compact rows"),
    CARDS("Cards", "Large rounded rows"),
    GRID("Grid", "Two big covers a row"),
    COMPACT_GRID("Small grid", "Three covers a row"),
}
