package com.tanos.inami.common

import android.content.Context
import androidx.core.app.LocaleManagerCompat
import androidx.core.os.ConfigurationCompat
import java.util.Locale

/**
 * The user's preferred ISO-639-1 language code. Prefers the ordered system locale list over
 * `Locale.getDefault()` (which only reflects the top app locale and is mutable).
 */
fun deviceLanguageCode(context: Context): String {
    val locale = LocaleManagerCompat.getSystemLocales(context).get(0)
        ?: ConfigurationCompat.getLocales(context.resources.configuration).get(0)
        ?: Locale.getDefault()
    return locale.language.ifBlank { "en" }
}
