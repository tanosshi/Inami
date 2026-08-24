package com.tanos.inami.data.internal

/**
 * Central registry for `language:` search tags: human names and ISO 639-1 codes.
 * Matching is case-insensitive.
 */
object LyricLanguageNames {
    private val codeToName: Map<String, String> = mapOf(
        "en" to "English",
        "es" to "Spanish",
        "ru" to "Russian",
        "ja" to "Japanese",
        "ko" to "Korean",
        "de" to "German",
        "fr" to "French",
        "it" to "Italian",
        "pt" to "Portuguese",
        "tr" to "Turkish",
        "nl" to "Dutch",
        "zh" to "Chinese",
        "el" to "Greek",
        "th" to "Thai",
        "he" to "Hebrew",
        "ar" to "Arabic",
        "hi" to "Hindi",
    )

    private val nameToCode: Map<String, String> = buildMap {
        for ((code, name) in codeToName) {
            put(code, code)
            put(name.lowercase(), code)
        }
        // Common aliases
        put("castilian", "es")
        put("mandarin", "zh")
        put("cantonese", "zh")
        put("brazilian", "pt")
        put("portuguese", "pt")
    }

    /** Resolves a user tag (`Russian`, `ru`, `RUSSIAN`) to an ISO 639-1 code, or null if unknown. */
    fun normalize(raw: String): String? {
        val key = raw.trim().lowercase()
        if (key.isEmpty()) return null
        return nameToCode[key]
    }

    fun displayName(code: String): String? = codeToName[code.lowercase()]
}
