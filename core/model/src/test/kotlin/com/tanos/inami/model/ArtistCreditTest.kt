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

    @Test
    fun `same-case names joined by ampersand or slash stay whole`() {
        assertEquals("COOL & CREATE", ArtistCredit.primary("COOL & CREATE"))
        assertEquals("abc & def", ArtistCredit.primary("abc & def"))
        assertEquals(listOf("COOL & CREATE", "Guest"), ArtistCredit.split("COOL & CREATE feat. Guest"))
        assertEquals(listOf("Skrillex", "COOL & CREATE"), ArtistCredit.split("Skrillex, COOL & CREATE"))
        assertEquals(listOf("COOL", "create"), ArtistCredit.split("COOL & create"))
    }

    @Test
    fun `splitOn keeps same-case joins for any separator pattern`() {
        val separators = Regex("""\s*[,;&/]\s*""")
        assertEquals(listOf("COOL&CREATE"), ArtistCredit.splitOn("COOL&CREATE", separators))
        assertEquals(listOf("AC/DC"), ArtistCredit.splitOn("AC/DC", separators))
        assertEquals(listOf("test / name"), ArtistCredit.splitOn("test / name", separators))
        assertEquals(listOf("AAA & BBB & CCC"), ArtistCredit.splitOn("AAA & BBB & CCC", separators))
        assertEquals(listOf("Simon", "Garfunkel"), ArtistCredit.splitOn("Simon & Garfunkel", separators))
        assertEquals(listOf("COOL", "create"), ArtistCredit.splitOn("COOL & create", separators))
        assertEquals(listOf("test", "Name"), ArtistCredit.splitOn("test / Name", separators))
        assertEquals(listOf("初音ミク", "重音テト"), ArtistCredit.splitOn("初音ミク&重音テト", separators))
        assertEquals(listOf("ABC", "DEF"), ArtistCredit.splitOn("ABC, DEF", separators))
        assertEquals("COOL & CREATE", ArtistCredit.leadOn("COOL & CREATE; Other", separators))
    }

    @Test
    fun `an ampersand before a later comma stays inside one name`() {
        assertEquals(
            listOf("CA7RIEL & Paco Amoroso", "PinkPantheress", "Fred again..", "Etienne de Crécy"),
            ArtistCredit.split("CA7RIEL & Paco Amoroso, PinkPantheress, Fred again.., Etienne de Crécy"),
        )
        assertEquals("CA7RIEL & Paco Amoroso", ArtistCredit.primary("CA7RIEL & Paco Amoroso, PinkPantheress, Fred again.. & Etienne de Crécy"))
        assertEquals(listOf("Fred again..", "Etienne de Crécy"), ArtistCredit.split("Fred again.. & Etienne de Crécy"))
    }

    @Test
    fun `the billed act stops at a list comma but keeps one act whole`() {
        assertEquals("VALORANT", ArtistCredit.billedAct("VALORANT, Grabbitz, Oli Sykes, Courtney LaPlante"))
        assertEquals("ROUND TABLE featuring Nino", ArtistCredit.billedAct("ROUND TABLE featuring Nino"))
        assertEquals("MYTH & ROID", ArtistCredit.billedAct("MYTH & ROID"))
        assertEquals("Tyler, The Creator", ArtistCredit.billedAct("Tyler, The Creator"))
        assertEquals("Skrillex", ArtistCredit.billedAct("Skrillex; Fred again.."))
    }
}
