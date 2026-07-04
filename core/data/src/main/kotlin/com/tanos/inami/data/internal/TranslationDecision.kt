package com.tanos.inami.data.internal

import com.tanos.inami.model.Lyrics
import com.tanos.inami.model.TranslationProvider

/** The effective target language: explicit preference wins, blank follows the device. */
internal fun resolveTargetLanguage(pref: String, deviceLang: String): String =
    pref.ifBlank { deviceLang }.ifBlank { "en" }.lowercase()

/** Whether an automatic translation fetch should fire for freshly loaded lyrics. */
internal fun shouldAutoTranslate(
    lyrics: Lyrics,
    detectedLang: String?,
    targetLang: String,
    cachedTranslationLang: String?,
    providers: List<TranslationProvider>,
): Boolean {
    if (lyrics !is Lyrics.Synced && lyrics !is Lyrics.Plain) return false
    if (providers.isEmpty()) return false
    if (detectedLang != null && detectedLang == targetLang) return false
    if (cachedTranslationLang == targetLang) return false
    return true
}
