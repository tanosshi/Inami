package com.tanos.inami.model

import kotlinx.serialization.Serializable

/** Where a translation goes while the player shows it. */
@Serializable
enum class TranslatedLyricsPlace {
    REPLACE,

    /** Small, above each line; the original keeps its own word timing. */
    ABOVE,
}
