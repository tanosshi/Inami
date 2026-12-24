package com.tanos.inami.common

import android.text.format.DateUtils
import androidx.core.os.ConfigurationCompat
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "nl-rBE")
class AppLanguageTest {
    private val original = Locale.getDefault()

    @After
    fun restore() = Locale.setDefault(original)

    @Test
    fun `dates are English on a Dutch phone and the phone's language stays known`() {
        val context = RuntimeEnvironment.getApplication()
        val localized = context.withAppLanguage()

        assertEquals("en-BE", Locale.getDefault().toLanguageTag())
        assertEquals("en-BE", ConfigurationCompat.getLocales(localized.resources.configuration)[0]?.toLanguageTag())
        assertEquals("nl", deviceLanguageCode(context))
        assertEquals("March 2026", LocalDate.of(2026, 3, 1).format(DateTimeFormatter.ofPattern("MMMM yyyy")))

        val now = 1_800_000_000_000L
        assertEquals("just now", timeAgo(now - 5_000, now))
        assertEquals("5 minutes ago", timeAgo(now - 5 * DateUtils.MINUTE_IN_MILLIS, now))
        assertEquals("yesterday", timeAgo(now - DateUtils.DAY_IN_MILLIS, now))
    }

    @Test
    fun `region and its preferences survive, the script and digits do not`() {
        assertEquals("en-EG", appLocale(Locale.forLanguageTag("ar-EG-u-nu-arab")).toLanguageTag())
        assertEquals("en-TW-u-fw-mon", appLocale(Locale.forLanguageTag("zh-Hant-TW-u-fw-mon")).toLanguageTag())
        assertEquals("en", appLocale(Locale.forLanguageTag("ja")).toLanguageTag())
        assertEquals("en-AU", appLocale(Locale.forLanguageTag("en-AU")).toLanguageTag())
    }
}
