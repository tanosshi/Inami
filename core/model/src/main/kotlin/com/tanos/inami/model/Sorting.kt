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
    TRACK_NUMBER_ASC,
    TRACK_NUMBER_DESC,
    FILE_SIZE_ASC,
    FILE_SIZE_DESC,
    PLAY_COUNT_ASC,
    PLAY_COUNT_DESC,
    LAST_PLAYED_ASC,
    LAST_PLAYED_DESC,
    SHUFFLED,
    USUALLY_PLAYED_NOW,
    SKIP_RATE_ASC,
    SKIP_RATE_DESC,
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
