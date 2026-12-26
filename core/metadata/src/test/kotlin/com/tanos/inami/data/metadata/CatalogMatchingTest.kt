package com.tanos.inami.data.metadata

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CatalogMatchingTest {

    @Test
    fun `another act with the same song title is not the same act`() {
        assertFalse(creditsShareAct("ILLIT", "Maroon 5"))
        assertFalse(creditsShareAct("The Weeknd", "The Killers"))
    }

    @Test
    fun `spellings and extra credits of one act still match`() {
        assertTrue(creditsShareAct("ILLIT (아일릿)", "ILLIT"))
        assertTrue(creditsShareAct("Beyoncé", "Beyonce"))
        assertTrue(creditsShareAct("Sabrina Carpenter & Jennifer Lopez", "Sabrina Carpenter"))
        assertTrue(creditsShareAct("Maroon 5", "Maroon 5 feat. Cardi B"))
    }

    @Test
    fun `a featured artist in the title does not change the song`() {
        assertTrue(titlesAgree("Sunday Morning", "Sunday Morning"))
        assertTrue(titlesAgree("Girls Like You", "Girls Like You (feat. Cardi B)"))
    }

    @Test
    fun `another version of the song is not the song`() {
        assertFalse(titlesAgree("Sunday Morning", "Sunday Morning (Live)"))
        assertFalse(titlesAgree("Magnetic", "Magnetic (Sped Up)"))
        assertFalse(titlesAgree("Sunday Morning", "Monday Morning"))
    }

    @Test
    fun `release labels do not change the album`() {
        assertTrue(albumsAgree("SUPER REAL ME", "SUPER REAL ME - EP"))
        assertTrue(albumsAgree("Songs About Jane", "Songs About Jane (10th Anniversary Deluxe Edition)"))
        assertFalse(albumsAgree("Songs About Jane", "Overexposed"))
    }

    @Test
    fun `an invisible uploader name matches no act`() {
        assertFalse(creditsShareAct("ㅤ", "ㅤ"))
    }

    @Test
    fun `a credit that only drops artists is told apart from a different one`() {
        assertTrue(leavesOutActs("Rx Papi, Gud", "Rx Papi"))
        assertTrue(leavesOutActs("Weezer feat. Ado & Perfume", "Weezer & Ado"))
        assertFalse(leavesOutActs("Rx Papi", "Rx Papi, Gud"))
        assertFalse(leavesOutActs("Rx Papi, Gud", "Someone Else"))
        assertFalse(leavesOutActs("Cafuné", "CAFUNÉ"))
        assertFalse(leavesOutActs("Rx Papi, Gud", ""))
    }
}
