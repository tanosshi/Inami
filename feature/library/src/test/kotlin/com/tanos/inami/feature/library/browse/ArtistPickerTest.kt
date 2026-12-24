package com.tanos.inami.feature.library.browse

import com.tanos.inami.model.Artist
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ArtistPickerTest {
    @Test
    fun `one artist opens without asking`() {
        listOf("Mars Argo", "Tyler, The Creator", "MYTH & ROID").forEach { credit ->
            assertEquals(listOf(CreditedAct(credit)), creditedActs(credit))
        }
    }

    @Test
    fun `every artist of a credit can be picked once`() {
        assertEquals(listOf("Artist A", "Guest B"), creditedActs("Artist A feat. Guest B; artist a").map(CreditedAct::name))
    }

    @Test
    fun `a duo can be opened as one act`() {
        assertEquals(
            listOf(CreditedAct("Simon"), CreditedAct("Garfunkel"), CreditedAct("Simon & Garfunkel", together = true)),
            creditedActs("Simon & Garfunkel"),
        )
    }

    @Test
    fun `missing names lead nowhere`() {
        listOf("", "  ", "Unknown Artist", "<unknown>").forEach { assertEquals(emptyList<CreditedAct>(), creditedActs(it)) }
    }

    @Test
    fun `an artist is found by name before a joined credit`() {
        val artists = listOf(Artist(1, "Beyoncé, Jay-Z"), Artist(2, "Beyoncé"), Artist(3, "Jay-Z & Kanye West"))
        assertEquals(2L, artists.namedLike("beyonce")?.id)
        assertEquals(3L, artists.namedLike("Jay-Z")?.id)
        assertNull(artists.namedLike("Kanye West"))
    }
}
