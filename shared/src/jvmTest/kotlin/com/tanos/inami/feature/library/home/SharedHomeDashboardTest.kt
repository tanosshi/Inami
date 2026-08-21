package com.tanos.inami.feature.library.home

import org.junit.Assert.assertEquals
import org.junit.Test

class SharedHomeDashboardTest {
    @Test
    fun `mosaic keeps compact libraries compact`() {
        assertEquals(SharedSuggestionMosaicLayout(0, 0, 0), sharedSuggestionMosaicLayout(0))
        assertEquals(SharedSuggestionMosaicLayout(3, 3, 0), sharedSuggestionMosaicLayout(3))
    }

    @Test
    fun `mosaic caps artwork and reserves first four hero items`() {
        assertEquals(SharedSuggestionMosaicLayout(4, 0, 0), sharedSuggestionMosaicLayout(4))
        assertEquals(SharedSuggestionMosaicLayout(9, 0, 5), sharedSuggestionMosaicLayout(15))
    }
}
