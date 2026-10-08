package com.tanos.inami.model

import org.junit.Assert.assertEquals
import org.junit.Test

class ArtistCreditTest {

    @Test
    fun `lead artist is taken from every credit style`() {
        assertEquals("Skrillex", ArtistCredit.primary("Skrillex, Fred again.. & Flowdan"))
        assertEquals("Fred again..", ArtistCredit.primary("Fred again.. & Skrillex"))
        assertEquals("Artist1", ArtistCredit.primary("Artist1; Artist2"))
        assertEquals("Skrillex", ArtistCredit.primary("Skrillex feat. Sirah"))
        assertEquals("Skrillex", ArtistCredit.primary("Skrillex ft Sirah"))
        assertEquals("Skrillex", ArtistCredit.primary("Skrillex x Fred again.."))
    }

    @Test
    fun `single artists with separator-like text stay whole`() {
        assertEquals("Tyler, The Creator", ArtistCredit.primary("Tyler, The Creator"))
        assertEquals("Florence + the Machine", ArtistCredit.primary("Florence + the Machine"))
        assertEquals("Lil Nas X", ArtistCredit.primary("Lil Nas X"))
        assertEquals("AC/DC", ArtistCredit.primary("AC/DC"))
        assertEquals("Abc, de F", ArtistCredit.primary("Abc, de F"))
        assertEquals("Tyler, the Creator", ArtistCredit.primary("Tyler, the Creator & Kali Uchis"))
    }

    @Test
    fun `comma, ampersand and as credits show the lead artist`() {
        assertEquals("abc", ArtistCredit.primary("abc, def"))
        assertEquals("abc", ArtistCredit.primary("abc as def"))
        assertEquals("abc", ArtistCredit.primary("abc & def"))
        assertEquals("Abc", ArtistCredit.primary("Abc, Def Ghi"))
    }

    @Test
    fun `split keeps every credited artist in order`() {
        assertEquals(
            listOf("Skrillex", "Fred again..", "Flowdan"),
            ArtistCredit.split("Skrillex, Fred again.. & Flowdan"),
        )
        assertEquals(listOf("Tyler, The Creator", "Kali Uchis"), ArtistCredit.split("Tyler, The Creator & Kali Uchis"))
        assertEquals(emptyList<String>(), ArtistCredit.split("  "))
    }
}
