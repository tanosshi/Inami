package com.tanos.inami.data.internal

import com.tanos.inami.database.MetadataCacheEntity

/** Where stored lyrics came from; the names are what the database holds. */
internal enum class LyricsOrigin {
    /** The song's own file or tags. */
    LOCAL,
    ONLINE,

    /** Written or changed by the person; nothing else replaces these. */
    EDITED,
}

internal val MetadataCacheEntity.hasEditedLyrics: Boolean
    get() = lyricsOrigin == LyricsOrigin.EDITED.name && !lyrics.isNullOrBlank()
