package com.tanos.inami.data.metadata

import com.tanos.inami.data.metadata.ProviderHealthCheck.ProbeOutcome
import com.tanos.inami.data.metadata.fetchers.MetadataHttpFailure
import com.tanos.inami.data.metadata.fetchers.MetadataHttpFailureKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ProviderHealthCheckTest {

    private fun failure(url: String, kind: MetadataHttpFailureKind, message: String?, code: Int? = null) =
        MetadataHttpFailure(sequence = 1L, url = url, kind = kind, message = message, statusCode = code)

    @Test
    fun `nothing found with only a 404 is a no match`() {
        val result = ProviderHealthCheck.classify(
            key = "LYRICS_LRCLIB",
            outcome = ProbeOutcome.Missing(),
            failures = listOf(failure("https://lrclib.net/api/get?x=1", MetadataHttpFailureKind.HTTP, "HTTP 404", 404)),
            latencyMs = 120L,
        )

        assertEquals(ProviderTestStatus.NO_MATCH, result.status)
        assertEquals(listOf("lrclib.net · HTTP 404"), result.details)
    }

    @Test
    fun `nothing found behind a block explains the block`() {
        val result = ProviderHealthCheck.classify(
            key = "LYRICS_GENIUS",
            outcome = ProbeOutcome.Missing(),
            failures = listOf(failure("https://genius.com/api/search/song", MetadataHttpFailureKind.HTTP, "HTTP 403", 403)),
            latencyMs = 300L,
        )

        assertEquals(ProviderTestStatus.FAILED, result.status)
        assertTrue(result.summary.startsWith("Access refused (HTTP 403)"))
    }

    @Test
    fun `rate limits and network errors read as plain causes`() {
        val rateLimited = failure("https://api.discogs.com/database/search", MetadataHttpFailureKind.OVERLOADED, "HTTP 429", 429)
        val offline = failure("https://lyrics.kugou.com/search", MetadataHttpFailureKind.NETWORK, "UnknownHostException")

        assertTrue(ProviderHealthCheck.describe(rateLimited).startsWith("Rate limited"))
        assertTrue(ProviderHealthCheck.describe(offline).startsWith("Couldn't find the server"))
    }

    @Test
    fun `a probe past its deadline fails and keeps its cancelled requests as details`() {
        val result = ProviderHealthCheck.classify(
            key = "TAGS_DISCOGS",
            outcome = null,
            failures = listOf(failure("https://api.discogs.com/x", MetadataHttpFailureKind.CANCELLED, "cancelled")),
            latencyMs = 25_000L,
        )

        assertEquals(ProviderTestStatus.FAILED, result.status)
        assertEquals("No answer within 25 s", result.summary)
        assertEquals(listOf("api.discogs.com · cancelled"), result.details)
    }

    @Test
    fun `found data wins over incidental failures`() {
        val result = ProviderHealthCheck.classify(
            key = "COVERS_COVER_ART_ARCHIVE",
            outcome = ProbeOutcome.Found("Cover found"),
            failures = listOf(failure("https://coverartarchive.org/release-group/a/front-1200", MetadataHttpFailureKind.HTTP, "HTTP 404", 404)),
            latencyMs = 900L,
        )

        assertEquals(ProviderTestStatus.WORKING, result.status)
        assertEquals("Cover found", result.summary)
    }
}
