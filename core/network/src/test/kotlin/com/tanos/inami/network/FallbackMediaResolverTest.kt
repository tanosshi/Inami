package com.tanos.inami.network

import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.ResolveError
import com.tanos.inami.model.StreamResult
import com.tanos.inami.model.StreamSource
import com.tanos.inami.network.resolver.CircuitBreaker
import com.tanos.inami.network.resolver.FallbackMediaResolver
import com.tanos.inami.network.resolver.ResolveException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FallbackMediaResolverTest {

    private val track = RemoteTrack(
        sourceId = "id",
        sourceUrl = "https://example.com/watch?v=id",
        title = "t",
        backend = StreamSource.YT_DLP,
    )

    private fun extractor(
        source: StreamSource,
        resolveResult: (RemoteTrack) -> StreamResult,
        searchResult: (String, Int) -> List<RemoteTrack> = { _, _ -> emptyList() },
    ) = object : StreamExtractor {
        override val backend = source
        override suspend fun search(query: String, limit: Int) = searchResult(query, limit)
        override suspend fun resolve(track: RemoteTrack) = resolveResult(track)
    }

    @Test
    fun `primary fails then fallback succeeds`() = runTest {
        val newPipeStream = StreamResult(url = "np-url", backend = StreamSource.NEWPIPE)
        val resolver = FallbackMediaResolver(
            ytDlp = extractor(StreamSource.YT_DLP, { error("yt-dlp down") }),
            newPipe = extractor(StreamSource.NEWPIPE, { newPipeStream }),
            breaker = CircuitBreaker(),
        )
        val result = resolver.resolve(track)
        assertTrue(result.isSuccess)
        assertEquals("np-url", result.getOrThrow().url)
    }

    @Test
    fun `primary succeeds short-circuits fallback`() = runTest {
        val ytStream = StreamResult(url = "yt-url", backend = StreamSource.YT_DLP)
        val resolver = FallbackMediaResolver(
            ytDlp = extractor(StreamSource.YT_DLP, { ytStream }),
            newPipe = extractor(StreamSource.NEWPIPE, { error("should not be called") }),
            breaker = CircuitBreaker(),
        )
        assertEquals("yt-url", resolver.resolve(track).getOrThrow().url)
    }

    @Test
    fun `both backends fail yields AllBackendsExhausted`() = runTest {
        val resolver = FallbackMediaResolver(
            ytDlp = extractor(StreamSource.YT_DLP, { error("yt-dlp down") }),
            newPipe = extractor(StreamSource.NEWPIPE, { error("newpipe down") }),
            breaker = CircuitBreaker(),
        )
        val result = resolver.resolve(track)
        assertTrue(result.isFailure)
        val ex = result.exceptionOrNull()
        assertTrue(ex is ResolveException)
        assertEquals(ResolveError.AllBackendsExhausted, (ex as ResolveException).error)
    }

    @Test
    fun `search prefers newpipe and falls back to yt-dlp`() = runTest {
        val ytHit = track.copy(backend = StreamSource.YT_DLP)
        val resolver = FallbackMediaResolver(
            ytDlp = extractor(StreamSource.YT_DLP, { error("n/a") }, { _, _ -> listOf(ytHit) }),
            newPipe = extractor(StreamSource.NEWPIPE, { error("n/a") }, { _, _ -> error("np search down") }),
            breaker = CircuitBreaker(),
        )
        val hits = resolver.search("q")
        assertEquals(1, hits.size)
        assertEquals(StreamSource.YT_DLP, hits.first().backend)
    }
}
