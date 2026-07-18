package com.tanos.inami.data.metadata

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MetadataQualityTest {

    @Test
    fun `recognizes artist branded uploader names`() {
        assertTrue("BomfunkMCsVEVO".isLikelyArtistChannel("Bomfunk MC's"))
        assertTrue("DJ SHARPNEL - Topic".isLikelyArtistChannel("DJ SHARPNEL"))
        assertTrue("Massive Attack Official".isLikelyArtistChannel("Massive Attack"))
    }

    @Test
    fun `does not treat unrelated title as artist channel`() {
        assertFalse("Freestyler".isLikelyArtistChannel("Bomfunk MC's"))
        assertFalse("Official Audio".isLikelyArtistChannel("Bomfunk MC's"))
    }
}
