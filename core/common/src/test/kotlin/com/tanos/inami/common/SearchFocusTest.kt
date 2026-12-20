package com.tanos.inami.common

import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.StreamSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchFocusTest {

    @Test
    fun `one song keeps two rows and folds the copies away`() {
        val focused = focus(
            "toromi hearts 2",
            track("toromi hearts 2", "goreshit", 211, views = 700_000),
            track("Toromi Hearts 2", "Nightcore", 193, views = 16_000),
            track("toromi hearts 2 (slowed)", "locte", 242, views = 9_000),
            track("Toromi Hearts 2 Daycore", "puerilia", 421, views = 5_000),
            track("toromi hearts 2 [nightcore]", "samuel", 192, views = 4_000),
        )
        assertEquals(listOf("goreshit", "Nightcore"), focused.shown.map { it.lead.artist })
        assertEquals(3, focused.tail.size)
    }

    @Test
    fun `a namesake heard as much as the lead stays up front`() {
        val focused = focus(
            "i will survive",
            track("I Will Survive", "Demi Lovato", 246, views = 3_600_000),
            track("I Will Survive", "Gloria Gaynor", 195, views = 209_000_000),
            track("I Will Survive", "Tribute Band", 230, views = 40_000),
            track("I Will Survive (Rock Version)", "Metal Reimagined", 299, views = 90_000),
            track("I Will Survive (slowed)", "Glee Cast", 260, views = 1_000_000),
        )
        assertEquals(listOf("Demi Lovato", "Gloria Gaynor"), focused.shown.map { it.lead.artist })
    }

    @Test
    fun `an artist query is left whole`() {
        val groups = listOf(
            track("Girl Like Me", "PinkPantheress", 145),
            track("Illegal", "PinkPantheress", 149),
            track("Pain", "PinkPantheress", 98),
            track("Tonight", "PinkPantheress", 178),
            track("Break It Off", "PinkPantheress", 95),
        ).map(::TrackGroup)
        val focused = focusResults("PinkPantheress", groups)
        assertEquals(groups, focused.shown)
        assertTrue(focused.tail.isEmpty())
    }

    @Test
    fun `naming the artist turns other acts into tail rows`() {
        val focused = focus(
            "just for me pink",
            track("Just for Me", "PinkPantheress", 115, views = 6_000_000),
            track("Just For Me", "Kiss the Scientist", 144, views = 8_000_000),
            track("Just For Me", "Other Act", 150, views = 9_000_000),
            track("Just for Me (remix)", "PinkPantheress", 124, views = 50_000),
        )
        assertEquals(2, focused.shown.size)
        assertEquals(2, focused.tail.size)
    }

    @Test
    fun `a lead that does not explain the query keeps every row`() {
        val focused = focus(
            "marisa stole the precious thing",
            track("魔理沙は大変なものを盗んでいきました", "IOSYS", 242),
            track("Marisa Stole the Precious Thing", "IOSYS", 121),
            track("marisa stole the precious thing (slowed)", "joot", 242),
            track("Marisa Stole The Precious Thing (cover)", "relan", 243),
        )
        assertEquals(4, focused.shown.size)
        assertTrue(focused.tail.isEmpty())
    }

    @Test
    fun `another channel's upload of the same recording folds into it`() {
        val focused = focus(
            "your reality ddlc",
            track("Your Reality", "Dan Salvato", 182, views = 9_700_000),
            track("Your Reality [DDLC]", "Sedgeie", 190, views = 40_000),
            track("Your Reality", "Doki Doki Literature Club! OST", 183, views = 500_000),
            track("Your Reality (lofi remix)", "Artemisia", 200, views = 43_000),
            track("your reality (slowed)", "fishmonger", 227, views = 2_000),
        )
        assertEquals(1, focused.shown.first().versions.size)
        assertEquals(2, focused.shown.size)
    }

    @Test
    fun `stroked letters fold so polish titles still read as the song`() {
        val focused = focus(
            "gdzie jest bialy wegorz",
            track("Gdzie Jest Biały Węgorz (Zejście)", "Cypis", 230, views = 10_000),
            track("Gdzie jest biały węgorz ?", "WegorzThrowy", 260, views = 2_000),
            track("Gdzie jest biały węgorz (slowed)", "Falgrim", 324, views = 1_000),
            track("Gdzie jest biały węgorz (remix)", "Someone", 200, views = 900),
        )
        assertEquals(2, focused.shown.size)
        assertEquals(2, focused.tail.size)
    }

    @Test
    fun `a hangul twin in the lead title still reads as the song`() {
        val focused = focus(
            "red velvet russian roulette",
            track("러시안 룰렛 Russian Roulette", "Red Velvet", 211, views = 2_000_000),
            track("Russian Roulette (SHAUN Remix)", "Red Velvet", 231, views = 600_000),
            track("Russian Roulette (sped up)", "Red Velvet", 174, views = 250_000),
            track("RED VELVET 'RUSSIAN ROULETTE' mirrored dance fancam", "Mike Sandoval", 220, views = 1_000_000),
        )
        assertEquals(2, focused.shown.size)
        assertEquals(2, focused.tail.size)
    }

    private fun focus(query: String, vararg tracks: RemoteTrack) = focusResults(query, tracks.map(::TrackGroup))

    private fun track(title: String, artist: String, seconds: Long, views: Long = 0) =
        RemoteTrack(
            sourceId = "$artist:$title",
            sourceUrl = "https://example.test/$artist/$title",
            title = title,
            artist = artist,
            durationMs = seconds * 1000,
            backend = StreamSource.NEWPIPE,
            viewCount = views,
        )
}
