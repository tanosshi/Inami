package com.tanos.inami.data.impl

import com.tanos.inami.data.metadata.MetadataInput
import com.tanos.inami.data.metadata.MetadataResult
import com.tanos.inami.data.metadata.MetadataSourceAttempt
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class MetadataArtistRetryTest {

    @Test
    fun `primary artist removes every supported contributor separator`() {
        assertEquals("Artist", "Artist, Guest".primaryArtistForMetadataRetry())
        assertEquals("Artist", "Artist | Guest".primaryArtistForMetadataRetry())
        assertEquals("Artist", "Artist feat. Guest".primaryArtistForMetadataRetry())
        assertEquals("Artist", "Artist FEAT Guest".primaryArtistForMetadataRetry())
        assertEquals("Artist", "Artist & Guest".primaryArtistForMetadataRetry())
        assertEquals("Artist", "Artist".primaryArtistForMetadataRetry())
        assertEquals("COOL & CREATE", "COOL & CREATE".primaryArtistForMetadataRetry())
        assertEquals("COOL&CREATE", "COOL&CREATE, Guest".primaryArtistForMetadataRetry())
        assertEquals("COOL", "COOL & Create".primaryArtistForMetadataRetry())
    }

    @Test
    fun `failed sources retry with primary artist and initial result as cache`() = runTest {
        val input = MetadataInput("Track", "Artist feat. Guest", "Album")
        val initial = result(MetadataSourceAttempt("Provider", false, "HTTP 500"))
        val recovered = result(MetadataSourceAttempt("Provider", true, "worked"))
        val inputs = mutableListOf<MetadataInput>()
        var retryCache: MetadataResult? = null

        val output = fetchMetadataWithPrimaryArtistRetry(input, existing = null) { next, cache ->
            inputs += next
            if (inputs.size == 1) {
                initial
            } else {
                retryCache = cache
                recovered
            }
        }

        assertEquals(listOf("Artist feat. Guest", "Artist"), inputs.map { it.artist })
        assertSame(initial, retryCache)
        assertEquals(recovered.sourceAttempts, output.sourceAttempts)
        assertEquals(
            "Retried failed metadata sources with primary artist Artist.",
            output.notes.single(),
        )
    }

    @Test
    fun `provider exception retries with primary artist`() = runTest {
        val input = MetadataInput("Track", "Artist | Guest", "Album")
        val recovered = result(MetadataSourceAttempt("Provider", true, "worked"))
        val artists = mutableListOf<String>()

        val output = fetchMetadataWithPrimaryArtistRetry(input, existing = null) { next, _ ->
            artists += next.artist
            if (artists.size == 1) throw IllegalStateException("provider failed")
            recovered
        }

        assertEquals(listOf("Artist | Guest", "Artist"), artists)
        assertEquals(recovered.sourceAttempts, output.sourceAttempts)
    }

    @Test
    fun `successful sources do not retry`() = runTest {
        val input = MetadataInput("Track", "Artist & Guest", "Album")
        var calls = 0

        fetchMetadataWithPrimaryArtistRetry(input, existing = null) { _, _ ->
            calls += 1
            result(MetadataSourceAttempt("Provider", true, "worked"))
        }

        assertEquals(1, calls)
    }

    @Test
    fun `title artist fallback supports service separators`() {
        listOf(" - ", " – ", " — ", " | ", " : ").forEach { separator ->
            val retry = MetadataInput("Real Artist${separator}Track", "Reposter", "")
                .titleArtistForMetadataRetry()

            assertEquals("Real Artist", retry?.artist)
            assertEquals("Track", retry?.title)
        }
        assertEquals(null, MetadataInput("Spider-Man", "Reposter", "").titleArtistForMetadataRetry())
    }

    @Test
    fun `empty enrichment performs title artist third check`() = runTest {
        val input = MetadataInput("Real Artist - Track", "Reposter feat. Channel", "")
        val failed = result(MetadataSourceAttempt("Provider", false, "not found"))
        val recovered = result(
            attempt = MetadataSourceAttempt("Provider", true, "worked"),
            artworkUrl = "https://example.test/cover.jpg",
        )
        val inputs = mutableListOf<MetadataInput>()

        val output = fetchMetadataWithPrimaryArtistRetry(input, existing = null) { next, _ ->
            inputs += next
            if (inputs.size < 3) failed else recovered
        }

        assertEquals(
            listOf(
                "Reposter feat. Channel" to "Real Artist - Track",
                "Reposter" to "Real Artist - Track",
                "Real Artist" to "Track",
            ),
            inputs.map { it.artist to it.title },
        )
        assertEquals("https://example.test/cover.jpg", output.artworkUrl)
        assertEquals(
            listOf(
                "Retried failed metadata sources with primary artist Reposter.",
                "Retried empty metadata with artist Real Artist and title Track.",
            ),
            output.notes,
        )
    }

    @Test
    fun `useful metadata skips title artist retry`() = runTest {
        val input = MetadataInput("Real Artist - Track", "Reposter", "")
        var calls = 0

        val output = fetchMetadataWithPrimaryArtistRetry(input, existing = null) { _, _ ->
            calls += 1
            result(
                attempt = MetadataSourceAttempt("Artwork", false, "secondary source failed"),
                artworkUrl = "https://example.test/cover.jpg",
            )
        }

        assertEquals(1, calls)
        assertEquals("https://example.test/cover.jpg", output.artworkUrl)
    }

    private fun result(
        attempt: MetadataSourceAttempt,
        artworkUrl: String? = null,
    ) = MetadataResult(
        title = null,
        artist = null,
        album = null,
        artworkUrl = artworkUrl,
        lyrics = null,
        releaseDate = null,
        genres = emptyList(),
        artistMbid = null,
        artistCountry = null,
        sources = emptyList(),
        notes = emptyList(),
        sourceAttempts = listOf(attempt),
    )
}
