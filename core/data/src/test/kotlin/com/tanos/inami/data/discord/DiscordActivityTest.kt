package com.tanos.inami.data.discord

import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DiscordActivityTest {

    private val track = DiscordTrack(
        title = "Windowlicker",
        artist = "Aphex Twin",
        album = "Windowlicker EP",
        durationMs = 367_000L,
        playing = true,
        startedAtMs = 1_000_000L,
    )

    @Test
    fun `artist names the activity so Discord reads Listening to the artist`() {
        val json = DiscordCard.of(track, "mp:external/abc").toJson()

        assertEquals("Aphex Twin", json["name"]!!.jsonPrimitive.content)
        assertEquals(2, json["type"]!!.jsonPrimitive.content.toInt())
        assertEquals("Windowlicker", json["details"]!!.jsonPrimitive.content)
        assertEquals("Aphex Twin", json["state"]!!.jsonPrimitive.content)
        assertEquals("Windowlicker EP", json["assets"]!!.jsonObject["large_text"]!!.jsonPrimitive.content)
        assertEquals(DiscordConfig.APPLICATION_ID, json["application_id"]!!.jsonPrimitive.content)
        val assets = json["assets"]!!.jsonObject
        assertEquals("mp:external/abc", assets["large_image"]!!.jsonPrimitive.content)
        assertFalse("small_image" in assets)
        val times = json["timestamps"]!!.jsonObject
        assertEquals(1_000_000L, times["start"]!!.jsonPrimitive.long)
        assertEquals(1_367_000L, times["end"]!!.jsonPrimitive.long)
    }

    @Test
    fun `no cover means no picture at all`() {
        assertFalse("assets" in DiscordCard.of(track, null).toJson())
    }

    @Test
    fun `multi-value artist tags join with commas and keep slashes`() {
        assertEquals("Daft Punk, Pharrell", DiscordCard.artistLine("Daft Punk; Pharrell; daft punk"))
        assertEquals("AC/DC", DiscordCard.artistLine("AC/DC"))
        assertNull(DiscordCard.artistLine("<unknown>"))
        assertEquals("Inami", DiscordCard.of(track.copy(artist = " "), null).name)
    }

    @Test
    fun `lines fit Discord limits`() {
        assertEquals(128, DiscordCard.fit("a".repeat(300))!!.length)
        assertEquals(2, DiscordCard.fit("X")!!.length)
        assertNull(DiscordCard.fit("   "))
    }

    @Test
    fun `drift is not a change but a seek is`() {
        val card = DiscordCard.of(track, null)
        assertTrue(card.looksLike(DiscordCard.of(track.copy(startedAtMs = 1_001_200L), null)))
        assertFalse(card.looksLike(DiscordCard.of(track.copy(startedAtMs = 1_030_000L), null)))
        assertFalse(card.looksLike(DiscordCard.of(track, "mp:external/abc")))
    }

    @Test
    fun `send window spaces sends and caps bursts`() {
        val window = DiscordSendWindow(minGapMs = 1_000L, burstWindowMs = 20_000L, burstLimit = 5)
        assertEquals(0L, window.reserve(0L))
        assertEquals(1_000L, window.reserve(0L))
        listOf(1_000L, 2_000L, 3_000L, 4_000L).forEach { assertEquals(0L, window.reserve(it)) }
        assertEquals(15_000L, window.reserve(5_000L))
        assertEquals(0L, window.reserve(20_000L))
    }
}
