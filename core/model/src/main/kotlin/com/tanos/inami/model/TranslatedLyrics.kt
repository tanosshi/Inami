package com.tanos.inami.model

/** A cached translation of a song's lyrics. */
data class TranslatedLyrics(
    val lyrics: Lyrics,
    /** ISO-639-1 target language the translation is in. */
    val language: String,
    val provider: TranslationProvider,
)
