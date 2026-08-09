package com.tanos.inami.model

import kotlinx.serialization.Serializable

/** Keyless lyric-translation backends. Declaration order = default priority (top = most preferred). */
@Serializable
enum class TranslationProvider(val label: String) {
    GOOGLE_GTX("Google Translate"),
    GOOGLE_CLIENTS5("Google (Chrome)"),
    MOZHI("Mozhi"),
    MYMEMORY("MyMemory"),
    MUSIXMATCH("Musixmatch"),
    ;

    companion object {
        val DEFAULT_ORDER: List<TranslationProvider> = entries.toList()
    }
}

/** The priority box contents and the attempt order: user order filtered to enabled providers. */
fun effectiveTranslationProviders(
    order: List<TranslationProvider>,
    enabled: Set<TranslationProvider>,
): List<TranslationProvider> = order.filter { it in enabled }

fun AppSettings.activeTranslationProviders(): List<TranslationProvider> {
    if (networking.offlineMode || !networking.translationsEnabled) return emptyList()
    val providers = effectiveTranslationProviders(translationProviderOrder, translationProvidersEnabled)
    return if (networking.singleTranslationEngine) providers.take(1) else providers
}

/** Dedupes a persisted order and appends any missing providers (enum grew / corrupt pref). */
fun repairedTranslationOrder(stored: List<TranslationProvider>): List<TranslationProvider> {
    val seen = stored.distinct()
    return seen + TranslationProvider.DEFAULT_ORDER.filter { it !in seen }
}
