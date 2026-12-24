package com.tanos.inami.model

enum class PlaylistSortField(val label: String, val ascendingLabel: String, val descendingLabel: String) {
    PLAYLIST_ORDER("Playlist order", "First to last", "Last to first"),
    TITLE("Title", "A to Z", "Z to A"),
    ARTIST("Artist", "A to Z", "Z to A"),
    ALBUM("Album", "A to Z", "Z to A"),
    DURATION("Length", "Shortest first", "Longest first"),
}

/** How a playlist is shown and played. The order stored in the playlist itself never changes with it. */
data class PlaylistSort(
    val field: PlaylistSortField = PlaylistSortField.PLAYLIST_ORDER,
    val descending: Boolean = false,
) {
    val isPlaylistOrder: Boolean get() = this == PlaylistSort()
    val directionLabel: String get() = if (descending) this.field.descendingLabel else this.field.ascendingLabel
}
