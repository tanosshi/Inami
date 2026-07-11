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

    private fun result(attempt: MetadataSourceAttempt) = MetadataResult(
        title = null,
        artist = null,
        album = null,
        artworkUrl = null,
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
