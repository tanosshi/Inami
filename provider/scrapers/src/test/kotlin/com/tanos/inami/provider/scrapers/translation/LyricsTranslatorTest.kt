package com.tanos.inami.provider.scrapers.translation

import com.tanos.inami.provider.scrapers.fetchers.GoogleChromeTranslation
import com.tanos.inami.provider.scrapers.fetchers.GoogleGtxTranslation
import com.tanos.inami.provider.scrapers.fetchers.MozhiTranslation
import com.tanos.inami.provider.scrapers.fetchers.MusixmatchTranslation
import com.tanos.inami.data.metadata.fetchers.MetadataHttp
import com.tanos.inami.provider.scrapers.fetchers.MusixmatchSession
import com.tanos.inami.model.TranslationProvider
import kotlinx.coroutines.test.runTest
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ConcurrentLinkedQueue
import com.tanos.inami.data.metadata.translation.LyricsTranslator
import com.tanos.inami.data.metadata.translation.chunkLinesByBytes

class LyricsTranslatorTest {

    /** Routes requests by URL substring; unmatched URLs get a 404. Each route pops a queue. */
    private class FakeServer {
        val requestedUrls = Collections.synchronizedList(mutableListOf<String>())
        private val routes = ConcurrentHashMap<String, ConcurrentLinkedQueue<String>>()

        fun enqueue(urlPart: String, body: String) {
            routes.computeIfAbsent(urlPart) { ConcurrentLinkedQueue() }.add(body)
        }

        fun client(): OkHttpClient = OkHttpClient.Builder()
            .addInterceptor(Interceptor { chain ->
                val url = chain.request().url.toString()
                requestedUrls += url
                val queue = routes.entries.firstOrNull { url.contains(it.key) }?.value
                val body = queue?.poll()
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(if (body == null) 404 else 200)
                    .message("test")
                    .body((body ?: "").toResponseBody("application/json".toMediaType()))
                    .build()
            })
            .build()
    }

    private fun translator(server: FakeServer): LyricsTranslator {
        val http = MetadataHttp(server.client())
        return LyricsTranslator(
            http,
            listOf(GoogleGtxTranslation(), GoogleChromeTranslation(), MozhiTranslation(), MusixmatchTranslation(MusixmatchSession())),
        )
    }

    private val lines = listOf("こんにちは", "世界")

    @Test
    fun `gtx batched success wins with first provider`() = runTest {
        val server = FakeServer()
        server.enqueue(
            "translate.googleapis.com",
            """[[["Hello\n","こんにちは\n",null,null,1],["World","世界",null,null,1]],null,"ja"]""",
        )
        val result = translator(server).translate(
            lines, "en", "ja", listOf(TranslationProvider.GOOGLE_GTX), null,
        )
        assertEquals(listOf("Hello", "World"), result?.lines)
        assertEquals(TranslationProvider.GOOGLE_GTX, result?.provider)
        assertEquals(1, server.requestedUrls.size)
    }

    @Test
    fun `gtx merged batch falls back to per-line requests`() = runTest {
        val server = FakeServer()
        // Batched response merges both lines into one → count mismatch → per-line retry.
        server.enqueue("translate.googleapis.com", """[[["Hello World","...",null,null,1]],null,"ja"]""")
        server.enqueue("translate.googleapis.com", """[[["Hello","こんにちは",null,null,1]],null,"ja"]""")
        server.enqueue("translate.googleapis.com", """[[["World","世界",null,null,1]],null,"ja"]""")

        val result = translator(server).translate(
            lines, "en", "ja", listOf(TranslationProvider.GOOGLE_GTX), null,
        )
        assertEquals(listOf("Hello", "World"), result?.lines)
        assertEquals(3, server.requestedUrls.size)
    }

    @Test
    fun `gtx merged batch splits in halves instead of one request per line`() = runTest {
        val server = FakeServer()
        server.enqueue("translate.googleapis.com", """[[["One Two\n","...",null,null,1],["Three\n","...",null,null,1],["Four","...",null,null,1]],null,"ja"]""")
        server.enqueue("translate.googleapis.com", """[[["One\n","一\n",null,null,1],["Two","二",null,null,1]],null,"ja"]""")
        server.enqueue("translate.googleapis.com", """[[["Three\n","三\n",null,null,1],["Four","四",null,null,1]],null,"ja"]""")

        val result = translator(server).translate(
            listOf("一", "二", "三", "四"), "en", "ja", listOf(TranslationProvider.GOOGLE_GTX), null,
        )
        assertEquals(listOf("One", "Two", "Three", "Four"), result?.lines)
        assertEquals(3, server.requestedUrls.size)
    }

    @Test
    fun `gtx retries an unchanged CJK batch line in isolation`() = runTest {
        val server = FakeServer()
        val mixedLines = listOf("君の名前を呼ぶよ", "嘟嘟噜", "ずっとそばにいる")
        server.enqueue(
            "translate.googleapis.com",
            """[[["I'll call your name\n","君の名前を呼ぶよ\n",null,null,1],["嘟嘟噜\n","嘟嘟噜\n",null,null,1],["I'll always be by your side","ずっとそばにいる",null,null,1]],null,"ja"]""",
        )
        server.enqueue(
            "translate.googleapis.com",
            """[[["Dudulu","嘟嘟噜",null,null,1]],null,"zh-CN"]""",
        )

        val result = translator(server).translate(
            mixedLines, "en", "ja", listOf(TranslationProvider.GOOGLE_GTX), null,
        )

        assertEquals(listOf("I'll call your name", "Dudulu", "I'll always be by your side"), result?.lines)
        assertEquals(2, server.requestedUrls.size)
    }

    @Test
    fun `failed provider falls through to the next in priority order`() = runTest {
        val server = FakeServer()
        // No gtx route → 404; clients5 succeeds.
        server.enqueue("clients5.google.com", """["Hello\nWorld"]""")

        val result = translator(server).translate(
            lines,
            "en",
            "ja",
            listOf(TranslationProvider.GOOGLE_GTX, TranslationProvider.GOOGLE_CLIENTS5),
            null,
        )
        assertEquals(server.requestedUrls.toString(), TranslationProvider.GOOGLE_CLIENTS5, result?.provider)
        assertEquals(listOf("Hello", "World"), result?.lines)
        assertTrue(server.requestedUrls.any { it.contains("translate.googleapis.com") })
    }

    @Test
    fun `all providers run concurrently while configured preference wins`() = runTest {
        val server = FakeServer()
        server.enqueue(
            "translate.googleapis.com",
            """[[["Preferred\n","こんにちは\n",null,null,1],["Result","世界",null,null,1]],null,"ja"]""",
        )
        server.enqueue("clients5.google.com", """["Secondary\nResult"]""")

        val result = translator(server).translate(
            lines,
            "en",
            "ja",
            listOf(TranslationProvider.GOOGLE_GTX, TranslationProvider.GOOGLE_CLIENTS5),
            null,
        )

        assertEquals(TranslationProvider.GOOGLE_GTX, result?.provider)
        assertEquals(listOf("Preferred", "Result"), result?.lines)
        assertTrue(server.requestedUrls.any { it.contains("translate.googleapis.com") })
        assertTrue(server.requestedUrls.any { it.contains("clients5.google.com") })
    }

    @Test
    fun `all providers failing returns null`() = runTest {
        val server = FakeServer()
        val result = translator(server).translate(
            lines, "en", "ja", TranslationProvider.DEFAULT_ORDER - TranslationProvider.MUSIXMATCH, null,
        )
        assertNull(result)
    }

    @Test
    fun `mozhi response translates via json field`() = runTest {
        val server = FakeServer()
        server.enqueue("mozhi.adminforge.de", """{"translated-text":"Hello\nWorld"}""")
        val result = translator(server).translate(
            lines, "en", "ja", listOf(TranslationProvider.MOZHI), null,
        )
        assertEquals(listOf("Hello", "World"), result?.lines)
    }

    @Test
    fun `mymemory chunks long inputs into multiple calls`() = runTest {
        val server = FakeServer()
        val manyLines = (1..30).map { "line number $it with some padding text" }
        val chunks = chunkLinesByBytes(manyLines)
        chunks.forEach { chunk ->
            server.enqueue(
                "api.mymemory.translated.net",
                """{"responseData":{"translatedText":"${chunk.joinToString("\\n") { "T-$it" }}"}}""",
            )
        }
        val result = translator(server).translate(
            manyLines, "en", "ja", listOf(TranslationProvider.MYMEMORY), null,
        )
        assertEquals(manyLines.map { "T-$it" }, result?.lines)
        assertEquals(chunks.size, server.requestedUrls.size)
        assertTrue(chunks.size > 1)
    }

    @Test
    fun `mymemory is skipped without a detected source language`() = runTest {
        val server = FakeServer()
        val result = translator(server).translate(
            lines, "en", null, listOf(TranslationProvider.MYMEMORY), null,
        )
        assertNull(result)
        assertTrue(server.requestedUrls.isEmpty())
    }

    @Test
    fun `musixmatch resolves token then track then crowd translations`() = runTest {
        val server = FakeServer()
        server.enqueue(
            "token.get",
            """{"message":{"header":{"status_code":200},"body":{"user_token":"tok123"}}}""",
        )
        server.enqueue(
            "macro.subtitles.get",
            """{"message":{"body":{"macro_calls":{"matcher.track.get":
                {"message":{"body":{"track":{"track_id":987}}}}}}}}""",
        )
        server.enqueue(
            "crowd.track.translations.get",
            """{"message":{"body":{"translations_list":[
                {"translation":{"subtitle_matched_line":"こんにちは","description":"Hello"}}
            ]}}}""",
        )

        val result = translator(server).translate(
            lines,
            "en",
            "ja",
            listOf(TranslationProvider.MUSIXMATCH),
            LyricsTranslator.TrackContext(artist = "Artist", title = "Song"),
        )
        // Matched line is translated; the unmatched one keeps its original text.
        assertEquals(listOf("Hello", "世界"), result?.lines)
        assertEquals(TranslationProvider.MUSIXMATCH, result?.provider)
        assertTrue(server.requestedUrls.any { it.contains("track_id=987") })
    }

    @Test
    fun `musixmatch without track context is skipped`() = runTest {
        val server = FakeServer()
        val result = translator(server).translate(
            lines, "en", "ja", listOf(TranslationProvider.MUSIXMATCH), null,
        )
        assertNull(result)
        assertTrue(server.requestedUrls.isEmpty())
    }

    @Test
    fun `musixmatch with empty translations list fails over`() = runTest {
        val server = FakeServer()
        server.enqueue(
            "token.get",
            """{"message":{"header":{"status_code":200},"body":{"user_token":"tok123"}}}""",
        )
        server.enqueue(
            "macro.subtitles.get",
            """{"message":{"body":{"macro_calls":{"matcher.track.get":
                {"message":{"body":{"track":{"track_id":987}}}}}}}}""",
        )
        server.enqueue("crowd.track.translations.get", """{"message":{"body":{"translations_list":[]}}}""")
        server.enqueue("mozhi.adminforge.de", """{"translated-text":"Hello\nWorld"}""")

        val result = translator(server).translate(
            lines,
            "en",
            "ja",
            listOf(TranslationProvider.MUSIXMATCH, TranslationProvider.MOZHI),
            LyricsTranslator.TrackContext(artist = "Artist", title = "Song"),
        )
        assertEquals(server.requestedUrls.toString(), TranslationProvider.MOZHI, result?.provider)
    }

    @Test
    fun `empty providers or blank target make no requests`() = runTest {
        val server = FakeServer()
        assertNull(translator(server).translate(lines, "en", "ja", emptyList(), null))
        assertNull(
            translator(server).translate(lines, "", "ja", TranslationProvider.DEFAULT_ORDER, null),
        )
        assertNull(translator(server).translate(emptyList(), "en", "ja", TranslationProvider.DEFAULT_ORDER, null))
        assertTrue(server.requestedUrls.isEmpty())
    }
}
