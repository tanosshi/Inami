package com.tanos.inami.feature.library.home

import java.time.LocalDate
import java.util.Locale
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

class HomeHighlightTextTest {
    private val locale = Locale.getDefault()

    @Before
    fun english() = Locale.setDefault(Locale.ENGLISH)

    @After
    fun restore() = Locale.setDefault(locale)

    @Test
    fun `tapping in step gives the tempo and a pause starts over`() {
        val taps = TapTempo()
        assertNull(taps.tap(0))
        assertNull(taps.tap(500))
        assertNull(taps.tap(1_000))
        assertEquals(120, taps.tap(1_500))
        assertEquals(120, taps.tap(2_000))

        assertNull(taps.tap(9_000))
        assertNull(taps.tap(9_400))
        assertNull(taps.tap(9_800))
        assertEquals(150, taps.tap(10_200))
    }

    @Test
    fun `the week is compared in plain words`() {
        val hour = 3_600_000L
        assertEquals("1 h more than the week before", weekComparison(4 * hour, 3 * hour))
        assertEquals("1 h less than the week before", weekComparison(3 * hour, 4 * hour))
        assertEquals("About as much as the week before", weekComparison(3 * hour, 3 * hour + 60_000L))
        assertEquals("In the last seven days", weekComparison(3 * hour, 0L))
    }

    @Test
    fun `a last play long ago names its year`() {
        val today = LocalDate.of(2026, 12, 26)
        assertEquals("62 plays, last one in June", forgottenLine(62, LocalDate.of(2026, 6, 3), today))
        assertEquals("62 plays, last one in June 2025", forgottenLine(62, LocalDate.of(2025, 6, 3), today))
    }
}
