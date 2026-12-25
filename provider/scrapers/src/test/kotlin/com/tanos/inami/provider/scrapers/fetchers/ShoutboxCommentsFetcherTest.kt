package com.tanos.inami.provider.scrapers.fetchers

import okhttp3.ResponseBody.Companion.toResponseBody
import com.tanos.inami.common.InamiConstants
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Ignore
import org.junit.Test
import kotlinx.coroutines.runBlocking
import com.tanos.inami.data.metadata.fetchers.MetadataHttp

class ShoutboxCommentsFetcherTest {

    private val http = MetadataHttp(OkHttpClient())
    private val fetcher = ShoutboxCommentsFetcher()
    private val client = OkHttpClient()

    @Test
    fun `profile picture is read from the user's page in the large size`() = runBlocking {
        var opened = ""
        val pictures = LastFmProfilePictures { url ->
            opened = url
            BrowserPage.Loaded("https://lastfm.freetls.fastly.net/i/u/avatar170s/abc.png")
        }

        assertEquals("https://lastfm.freetls.fastly.net/i/u/300x300/abc.png", pictures.pictureUrl("listener"))
        assertEquals("https://www.last.fm/user/listener", opened)
        assertEquals(null, LastFmProfilePictures { BrowserPage.RateLimited }.pictureUrl("listener"))
    }

    @Test
    @Ignore("Manual Last.fm integration diagnostic; the service rate-limits automated runs")
    fun `diagnoses real Lastfm song shoutbox request`() {
        val artist = System.getProperty("inami.test.artist") ?: DEFAULT_ARTIST
        val song = System.getProperty("inami.test.song") ?: DEFAULT_SONG
        val url = "https://www.last.fm/music/${artist.lastFmPathSegment()}/_/${song.lastFmPathSegment()}/+shoutbox?sort=popular"

        val request = Request.Builder()
            .url(url)
            .header("User-Agent", InamiConstants.USER_AGENT)
            .build()

        client.newCall(request).execute().use { response ->
            val body = response.body?.string().orEmpty()
            println("URL: $url")
            println("HTTP: ${response.code} ${response.message}")
            println("Final URL: ${response.request.url}")
            println("Body length: ${body.length}")
            println("Contains shout-list-item: ${body.contains("shout-list-item")}")
            println("Contains shout-body: ${body.contains("shout-body")}")
            println("Body preview:")
            println(body.take(1_000))

            val comments = fetcher.extract(body, normalizeAvatar = false)
            println("Parsed comments: ${comments.size}")
            comments.take(10).forEachIndexed { index, comment ->
                println("${index + 1}. ${comment.user}: ${comment.text}")
            }
        }
    }

    @Test
    @Ignore("Manual Last.fm integration test; use the system-property test for an explicit probe")
    fun `fetches real Lastfm song shoutbox comments`() {
        val artist = System.getProperty("inami.test.artist") ?: DEFAULT_ARTIST
        val song = System.getProperty("inami.test.song") ?: DEFAULT_SONG

        val comments = runBlocking { fetcher.songComments(artist, song, http) }.also { assertTrue(it.diagnostic, it.completed) }.comments

        println("Fetched ${comments.size} song comments for $artist - $song")
        comments.take(5).forEachIndexed { index, comment ->
            println("${index + 1}. ${comment.user}: ${comment.text}")
        }
        assertFalse("Expected Last.fm song shoutbox comments for $artist - $song", comments.isEmpty())
    }

    @Test
    @Ignore("Manual Last.fm integration test; the service rate-limits automated runs")
    fun `fetches real Lastfm artist shoutbox comments`() {
        val artist = System.getProperty("inami.test.artist") ?: DEFAULT_ARTIST

        val comments = runBlocking { fetcher.artistComments(artist, http) }

        println("Fetched ${comments.size} artist comments for $artist")
        comments.take(5).forEachIndexed { index, comment ->
            println("${index + 1}. ${comment.user}: ${comment.text}")
        }
        assertFalse("Expected Last.fm artist shoutbox comments for $artist", comments.isEmpty())
    }

    @Test
    fun `extract parses custom shoutbox html`() {
        val customHtml = """
            <ol class="shout-list">
                <li class="shout-list-item">
                    <a class="link-block-target" href="/user/testuser">testuser</a>
                    <img src="https://lastfm.freetls.fastly.net/i/u/avatar170s/example.png" />
                    <div class="shout-body">
                        <p>This song is great &amp; weird</p>
                    </div>
                    <time datetime="2026-06-19T12:00:00Z"></time>
                </li>
            </ol>
        """.trimIndent()

        val comments = fetcher.extract(customHtml, normalizeAvatar = false)

        assertEquals(1, comments.size)
        assertEquals("testuser", comments[0].user)
        assertEquals("This song is great & weird", comments[0].text)
        assertEquals("https://lastfm.freetls.fastly.net/i/u/avatar170s/example.png", comments[0].profile)
        assertEquals("2026-06-19T12:00:00Z", comments[0].date)
    }

    @Test
    fun `extract normalizes artist avatar size when requested`() {
        val customHtml = """
            <li class="shout-list-item">
                <a class="link-block-target">artistfan</a>
                <img src="https://lastfm.freetls.fastly.net/i/u/avatar170s/example.png" />
                <div class="shout-body"><p>artist page comment</p></div>
                <time datetime="2026-06-19T13:00:00Z"></time>
            </li>
        """.trimIndent()

        val comments = fetcher.extract(customHtml, normalizeAvatar = true)

        assertEquals("https://lastfm.freetls.fastly.net/i/u/avatar34s/example.png", comments.single().profile)
    }

    @Test
    fun `extract ignores blank comments and too-short users`() {
        val customHtml = """
            <li class="shout-list-item">
                <a class="link-block-target">abc</a>
                <div class="shout-body"><p>too-short user should be ignored</p></div>
            </li>
            <li class="shout-list-item">
                <a class="link-block-target">validuser</a>
                <div class="shout-body"><p>   </p></div>
            </li>
        """.trimIndent()

        val comments = fetcher.extract(customHtml, normalizeAvatar = false)

        assertTrue(comments.isEmpty())
    }

    @Test
    fun `shout markup that parses no comments is a retryable failure`() {
        val result = fetcher.extractResult(
            "<ol class=\"shout-list\"><li class=\"shout-list-item\">changed markup</li></ol>",
            normalizeAvatar = false,
        )

        assertFalse(result.completed)
        assertTrue(result.diagnostic.orEmpty().contains("none could be parsed"))
    }

    @Test
    fun `recognized empty shout list is a completed fetch`() {
        val result = fetcher.extractResult("<ol class=\"shout-list\"></ol>", normalizeAvatar = false)

        assertTrue(result.completed)
        assertTrue(result.comments.isEmpty())
    }

    @Test
    fun `fetches real Lastfm song shoutbox comments from required system properties`() {
        val artist = System.getProperty("inami.test.artist")
        val song = System.getProperty("inami.test.song")
        assumeTrue("Set -Dinami.test.artist and -Dinami.test.song to run this custom target test", !artist.isNullOrBlank() && !song.isNullOrBlank())
        val requiredArtist = requireNotNull(artist)
        val requiredSong = requireNotNull(song)

        val comments = runBlocking { fetcher.songComments(requiredArtist, requiredSong, http) }.also { assertTrue(it.diagnostic, it.completed) }.comments

        println("Fetched ${comments.size} song comments for $requiredArtist - $requiredSong")
        comments.take(10).forEachIndexed { index, comment ->
            println("${index + 1}. ${comment.user}: ${comment.text}")
        }
        assertFalse("Expected Last.fm song shoutbox comments for $requiredArtist - $requiredSong", comments.isEmpty())
    }

    private companion object {
        const val DEFAULT_ARTIST = "Radiohead"
        const val DEFAULT_SONG = "Creep"
    }

    @Test
    fun `404 shoutbox is complete and will not be retried`() {
        val calls = java.util.concurrent.atomic.AtomicInteger()
        val notFound = MetadataHttp(
            OkHttpClient.Builder()
                .addInterceptor(okhttp3.Interceptor { chain ->
                    calls.incrementAndGet()
                    okhttp3.Response.Builder()
                        .request(chain.request())
                        .protocol(okhttp3.Protocol.HTTP_1_1)
                        .code(404)
                        .message("test")
                        .body("".toResponseBody(null))
                        .build()
                })
                .build(),
        )

        val result = runBlocking { fetcher.songComments("missing", "track", notFound) }

        assertTrue(result.completed)
        assertTrue(result.notFound)
        assertTrue(result.comments.isEmpty())
    }

    @Test
    fun `browser check falls back to the browser and skips plain requests afterwards`() {
        val calls = java.util.concurrent.atomic.AtomicInteger()
        val reads = mutableListOf<String>()
        val fetcher = ShoutboxCommentsFetcher(
            browser = { url ->
                reads += url
                BrowserPage.Loaded(
                    listOf(
                        RawShout("listener", "  first line \n\n second\tline ", "https://x/avatar64s/a.png", "2026-01-01"),
                        RawShout("abc", "too short a name", "", ""),
                        RawShout("blankbody", "   ", "", ""),
                    ),
                )
            },
        )
        val challenged = htmlHttp(calls, CHALLENGE_PAGE)

        val first = runBlocking { fetcher.songComments("Radiohead", "Creep", challenged) }
        val second = runBlocking { fetcher.artistComments("Radiohead", challenged) }

        assertTrue(first.completed)
        assertEquals(listOf("first line\nsecond line"), first.comments.map { it.text })
        assertEquals("https://x/avatar64s/a.png", first.comments.single().profile)
        assertEquals("https://x/avatar34s/a.png", second.single().profile)
        assertEquals(1, calls.get())
        assertEquals(2, reads.size)
    }

    @Test
    fun `rate limited browser read is an incomplete fetch`() {
        val fetcher = ShoutboxCommentsFetcher(browser = { BrowserPage.RateLimited })

        val result = runBlocking {
            fetcher.songComments("Radiohead", "Creep", htmlHttp(java.util.concurrent.atomic.AtomicInteger(), CHALLENGE_PAGE))
        }

        assertFalse(result.completed)
        assertTrue(result.diagnostic.orEmpty().contains("rate-limiting"))
    }

    @Test
    fun `browser check without a browser reports it`() {
        val result = runBlocking {
            ShoutboxCommentsFetcher().songComments("Radiohead", "Creep", htmlHttp(java.util.concurrent.atomic.AtomicInteger(), CHALLENGE_PAGE))
        }

        assertFalse(result.completed)
        assertEquals("Last.fm answered with a browser check", result.diagnostic)
    }

    private fun htmlHttp(calls: java.util.concurrent.atomic.AtomicInteger, body: String) = MetadataHttp(
        OkHttpClient.Builder()
            .addInterceptor(okhttp3.Interceptor { chain ->
                calls.incrementAndGet()
                okhttp3.Response.Builder()
                    .request(chain.request())
                    .protocol(okhttp3.Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(body.toResponseBody(null))
                    .build()
            })
            .build(),
    )
}

private const val CHALLENGE_PAGE = "<html><head><title>Client Challenge</title>" +
    "<link href=\"/_fs-ch-1T1wmsGaOgGaSxcX/assets/styles.css\" rel=\"stylesheet\" /></head><body></body></html>"

private fun String.lastFmPathSegment(): String =
    trim().replace(Regex("\\s+"), "+")
