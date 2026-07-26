package com.tanos.inami.designsystem.util

import java.util.Locale
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

class LocalizedNumberFormatterTest {
    private lateinit var originalLocale: Locale

    @Before
    fun rememberLocale() {
        originalLocale = Locale.getDefault()
    }

    @After
    fun restoreLocale() {
        Locale.setDefault(originalLocale)
    }

    @Test
    fun `integer formatting follows the active locale`() {
        Locale.setDefault(Locale.US)
        assertEquals("1,234", formatLocalizedInteger(1_234))

        Locale.setDefault(Locale.GERMANY)
        assertEquals("1.234", formatLocalizedInteger(1_234))
    }
}
