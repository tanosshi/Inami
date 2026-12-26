package com.tanos.inami.model

import kotlinx.serialization.Serializable

/** What happens to lyrics in letters the listener may not read. */
@Serializable
enum class LyricsRomanization {
    OFF,

    /** Latin letters small above each line. */
    ABOVE,

    /** Latin letters instead of the original ones. */
    REPLACE,
}

/** Whether readings that only Google knows, such as those of kanji, can be asked for right now. */
enum class ReadingsAccess { OPEN, TRANSLATIONS_OFF, GOOGLE_OFF, WAITING }

fun AppSettings.readingsAccess(): ReadingsAccess = when {
    !networking.translationsEnabled -> ReadingsAccess.TRANSLATIONS_OFF
    TranslationProvider.GOOGLE_GTX !in effectiveTranslationProviders(translationProviderOrder, translationProvidersEnabled) ->
        ReadingsAccess.GOOGLE_OFF
    !networking.looksUpByItself -> ReadingsAccess.WAITING
    else -> ReadingsAccess.OPEN
}
