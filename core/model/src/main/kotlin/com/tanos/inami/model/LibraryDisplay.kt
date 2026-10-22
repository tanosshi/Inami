package com.tanos.inami.model

import kotlinx.serialization.Serializable

@Serializable
data class LibraryDisplaySettings(
    val pinAutoPlaylists: Boolean = false,
    val recycleBinEnabled: Boolean = true,
    val playlistScreenStyle: PlaylistScreenStyle = PlaylistScreenStyle.CLASSIC,
    val playlistsLayout: CollectionLayout = CollectionLayout.LIST,
    val albumsLayout: CollectionLayout = CollectionLayout.GRID,
    val artistsLayout: CollectionLayout = CollectionLayout.LIST,
    val artistPageStyle: ArtistPageStyle = ArtistPageStyle.MATERIAL,
    /** Apple Music style only: draws the artist's logo in place of the name when one can be found. */
    val artistLogos: Boolean = true,
)

/** How an opened playlist is laid out. */
@Serializable
enum class PlaylistScreenStyle(val label: String, val description: String) {
    CLASSIC("Classic", "Cover beside the title"),
    POSTER("Poster", "Full-width cover fading into the songs"),
}

/** How the playlists, albums and artists tabs lay out their entries. */
@Serializable
enum class CollectionLayout(val label: String, val description: String) {
    LIST("List", "Compact rows"),
    CARDS("Cards", "Large rounded rows"),
    GRID("Grid", "Two big covers a row"),
    COMPACT_GRID("Small grid", "Three covers a row"),
}

@Serializable
enum class ArtistPageStyle(val label: String, val description: String) {
    MATERIAL("Material You", "Photo banner with the name beneath"),
    APPLE("Apple Music", "Edge-to-edge photo with the name or logo on it"),
}
