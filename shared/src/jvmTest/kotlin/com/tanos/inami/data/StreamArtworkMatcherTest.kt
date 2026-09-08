package com.tanos.inami.data

import com.tanos.inami.data.metadata.StreamArtworkMatcher
import com.tanos.inami.data.metadata.fetchers.matchesTrackArtwork
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.MetadataEnricherOption
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.*
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger

class StreamArtworkMatcherTest {
    @Test fun rejectsWrongArtistVersionAlbumAndDuration() {
        fun matches(artist: String = "Doja Cat", title: String = "Say So", album: String = "Hot Pink", duration: Long = 237000) =
            matchesTrackArtwork("Doja Cat", "Say So", "Hot Pink", 237000, artist, title, album, duration)
        assertTrue(matches())
        assertTrue(matchesTrackArtwork("Doja Cat - Topic", "Say So (Official Video)", "", 237000,
            "Doja Cat", "Say So", "Hot Pink", 237000))
        assertFalse(matches(artist = "Cover Band"))
        assertFalse(matches(title = "Say So Remix"))
        assertFalse(matches(album = "Unrelated"))
        assertFalse(matches(duration = 190000))
    }
    @Test fun settingsGateRequestsAndConcurrentMatchesShareCache() = runBlocking {
        val calls = AtomicInteger()
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            calls.incrementAndGet()
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                .body("""{"results":[{"artistName":"Doja Cat","trackName":"Say So","collectionName":"Hot Pink","trackTimeMillis":237000,"artworkUrl100":"https://test/100x100.jpg"}]}""".toResponseBody()).build()
        }.build()
        val matcher = StreamArtworkMatcher(client)
        suspend fun match(settings: AppSettings) = matcher.match("Doja Cat", "Say So", "Hot Pink", 237000, settings)
        val defaults = AppSettings()
        assertTrue(defaults.improveStreamedAlbumCovers)
        assertFalse(defaults.autoEnrichEnabled)
        assertNull(match(defaults.copy(improveStreamedAlbumCovers = false)))
        assertNull(match(defaults.copy(networking = defaults.networking.copy(offlineMode = true))))
        assertNull(match(defaults.copy(metadataEnricherOptions = setOf(MetadataEnricherOption.TAGS_ITUNES))))
        assertEquals(0, calls.get())
        val results = List(10) { async { match(defaults) } }.awaitAll()
        assertTrue(results.all { it == "https://test/1400x1400.jpg" })
        assertEquals(1, calls.get())
        assertEquals("https://test/1400x1400.jpg", match(defaults))
        assertEquals(1, calls.get())
    }
}
