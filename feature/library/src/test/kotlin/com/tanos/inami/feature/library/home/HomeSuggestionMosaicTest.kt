package com.tanos.inami.feature.library.home

import org.junit.Assert.assertEquals
import org.junit.Test

class HomeSuggestionMosaicTest {
    @Test
    fun `zero suggestions keeps empty layout`() {
        assertEquals(
            SuggestionMosaicLayout(visibleCount = 0, compactCount = 0, bottomCount = 0),
            suggestionMosaicLayout(0),
        )
    }

    @Test
    fun `one to three suggestions use compact row`() {
        assertEquals(
            SuggestionMosaicLayout(visibleCount = 3, compactCount = 3, bottomCount = 0),
            suggestionMosaicLayout(3),
        )
    }

    @Test
    fun `four to nine suggestions use top mosaic and bounded bottom row`() {
        assertEquals(
            SuggestionMosaicLayout(visibleCount = 4, compactCount = 0, bottomCount = 0),
            suggestionMosaicLayout(4),
        )
        assertEquals(
            SuggestionMosaicLayout(visibleCount = 8, compactCount = 0, bottomCount = 4),
            suggestionMosaicLayout(8),
        )
        assertEquals(
            SuggestionMosaicLayout(visibleCount = 9, compactCount = 0, bottomCount = 5),
            suggestionMosaicLayout(12),
        )
    }
}
