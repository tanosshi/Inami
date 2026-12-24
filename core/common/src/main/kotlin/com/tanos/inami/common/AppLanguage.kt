package com.tanos.inami.common

import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import android.os.LocaleList
import android.text.format.DateUtils
import java.util.Locale

/**
 * Inami's text is English only, so dates and numbers are too, but written the way the phone's region writes them
 * (24-hour clock, first day of the week, separators). [deviceLanguageCode] still tells the phone's real language.
 */
fun appLocale(device: Locale): Locale {
    if (device.language == Locale.ENGLISH.language) return device
    val builder = Locale.Builder().setLanguage(Locale.ENGLISH.language).setRegion(device.country)
    // The first day of the week and the hour cycle picked in the phone's regional preferences.
    REGIONAL_KEYS.forEach { key -> device.getUnicodeLocaleType(key)?.let { builder.setUnicodeLocaleKeyword(key, it) } }
    return builder.build()
}

/** Makes [appLocale] the process default and returns this context set to it. Every activity and the application attach through it. */
fun Context.withAppLanguage(): Context {
    val locales = applyAppLanguage()
    return createConfigurationContext(Configuration().apply { setLocales(locales) })
}

/** Android puts the phone's language back as the default when its settings change; the application calls this again then. */
fun applyAppLanguage(): LocaleList {
    val device = Resources.getSystem().configuration.locales
    // The phone's own languages stay behind English: they pick the right glyphs for Chinese, Japanese and Korean titles.
    val ordered = LinkedHashSet<Locale>()
    ordered += appLocale(if (device.isEmpty) Locale.ENGLISH else device[0])
    for (index in 0 until device.size()) ordered += device[index]
    return LocaleList(*ordered.toTypedArray()).also(LocaleList::setDefault)
}

/** "just now", "5 minutes ago", "yesterday", or the date after a week. Lowercase, to sit inside a sentence. */
fun timeAgo(epochMs: Long, nowMs: Long = System.currentTimeMillis()): String {
    if (nowMs - epochMs < DateUtils.MINUTE_IN_MILLIS) return "just now"
    val text = DateUtils.getRelativeTimeSpanString(epochMs, nowMs, DateUtils.MINUTE_IN_MILLIS).toString()
    return if (text.startsWith("Yesterday")) text.replaceFirstChar(Char::lowercase) else text
}

private val REGIONAL_KEYS = listOf("fw", "hc")
