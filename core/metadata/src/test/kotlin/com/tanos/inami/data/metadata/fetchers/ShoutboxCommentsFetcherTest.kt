package com.tanos.inami.data.metadata.fetchers

import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Ignore
import org.junit.Test

class ShoutboxCommentsFetcherTest {

    private val fetcher = ShoutboxCommentsFetcher(MetadataHttp(OkHttpClient()))
    private val client = OkHttpClient()

    @Test
    @Ignore("Manual Last.fm integration diagnostic; the service rate-limits automated runs")
    fun `diagnoses real Lastfm song shoutbox request`() {
        val artist = System.getProperty("inami.test.artist") ?: DEFAULT_ARTIST
        val song = System.getProperty("inami.test.song") ?: DEFAULT_SONG
        val url = "https://www.last.fm/music/${artist.lastFmPathSegment()}/_/${song.lastFmPathSegment()}/+shoutbox?sort=popular"

        val request = Request.Builder()
            .url(url)
            .header("User-Agent", randomBrowserUserAgent())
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

        val comments = fetcher.fetchSongComments(artist, song)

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

        val comments = fetcher.fetchArtistComments(artist)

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

        val comments = fetcher.fetchSongComments(requiredArtist, requiredSong)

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
}

private fun String.lastFmPathSegment(): String =
    trim().replace(Regex("\\s+"), "+")
