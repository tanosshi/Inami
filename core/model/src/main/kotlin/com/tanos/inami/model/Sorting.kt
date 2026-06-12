package com.tanos.inami.model

enum class SortOrder {
    TITLE_ASC,
    TITLE_DESC,
    ARTIST_ASC,
    ARTIST_DESC,
    ALBUM_ASC,
    ALBUM_DESC,
    DATE_ADDED_DESC,
    DATE_ADDED_ASC,
    YEAR_DESC,
    YEAR_ASC,
    DURATION_ASC,
    DURATION_DESC,
    PLAY_COUNT_DESC,
    LAST_PLAYED_DESC,
}

enum class LibraryFilter {
    SONGS,
    ALBUMS,
    ARTISTS,
    GENRES,
    PLAYLISTS,
}

enum class ScanSource {
    MEDIA_STORE,
    SAF_TREE,
}
