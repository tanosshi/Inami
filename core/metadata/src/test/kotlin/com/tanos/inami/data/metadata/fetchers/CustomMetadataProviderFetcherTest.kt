package com.tanos.inami.data.metadata.fetchers

import com.tanos.inami.data.metadata.MetadataInput
import com.tanos.inami.model.CustomMetadataProvider
import com.tanos.inami.model.CustomProviderCategory
import com.tanos.inami.model.CustomProviderFields
import com.tanos.inami.model.CustomProviderResponseFormat
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CustomMetadataProviderFetcherTest {

    @Test
    fun `expands song and artist and reads indexed lyrics path`() {
        var requestedUrl = ""
        val fetcher = fetcherReturning("""[{"syncedLyrics":"[00:01.00]Hello"}]""") { requestedUrl = it }
        val provider = provider(
            category = CustomProviderCategory.LYRICS,
            rootPath = "0",
            mappings = mapOf(CustomProviderFields.VALUE to "syncedLyrics"),
        )

        val result = fetcher.fetch(provider, MetadataInput("A Song", "An Artist", "Album"))

        assertTrue(result.error, result.worked)
        assertEquals("[00:01.00]Hello", result.lyrics)
        assertTrue(requestedUrl.contains("song=A+Song"))
        assertTrue(requestedUrl.contains("artist=An+Artist"))
    }

    @Test
    fun `maps tag fields and genre arrays`() {
        val fetcher = fetcherReturning(
            """{"result":{"title":"Track","artist":"Artist","genres":["Rock","Indie"]}}""",
        )
        val result = fetcher.fetch(
            provider(
                category = CustomProviderCategory.TAGS,
                rootPath = "result",
                mappings = mapOf(
                    CustomProviderFields.TITLE to "title",
                    CustomProviderFields.ARTIST to "artist",
                    CustomProviderFields.GENRES to "genres",
                ),
            ),
            MetadataInput("Song", "Artist", "Album"),
        )

        assertEquals("Track", result.title)
        assertEquals(listOf("Rock", "Indie"), result.genres)
    }

    @Test
    fun `maps each item in a comments array`() {
        val fetcher = fetcherReturning(
            """{"comments":[{"who":"Ada","message":"Great","at":1200},{"who":"Lin","message":"Love it","at":2400}]}""",
        )
        val result = fetcher.fetch(
            provider(
                category = CustomProviderCategory.COMMENTS,
                rootPath = "comments",
                mappings = mapOf(
                    CustomProviderFields.COMMENT_USER to "who",
                    CustomProviderFields.COMMENT_TEXT to "message",
                    CustomProviderFields.COMMENT_POSITION_MS to "at",
                ),
            ),
            MetadataInput("Song", "Artist", "Album"),
        )

        assertEquals(2, result.comments.size)
        assertEquals("Ada", result.comments.first().user)
        assertEquals(1200L, result.comments.first().streamPositionMs)
    }

    @Test
    fun `scrapes Lastfm style HTML selectors and attributes`() {
        val fetcher = fetcherReturning(
            """
                <ul class="shout-list">
                  <li class="shout-list-item">
                    <a class="link-block-target">radio_head_fan</a>
                    <img src="https://lastfm.freetls.fastly.net/avatar.jpg" />
                    <div class="shout-body"><p>No alarms and no surprises.</p></div>
                    <time datetime="2026-06-22T10:00:00Z">today</time>
                  </li>
                </ul>
            """.trimIndent(),
        )
        val result = fetcher.fetch(
            provider(
                category = CustomProviderCategory.COMMENTS,
                rootPath = "li.shout-list-item",
                mappings = mapOf(
                    CustomProviderFields.COMMENT_USER to ".link-block-target",
                    CustomProviderFields.COMMENT_TEXT to ".shout-body p",
                    CustomProviderFields.COMMENT_PROFILE to "img",
                    CustomProviderFields.COMMENT_DATE to "time",
                ),
            ).copy(
                responseFormat = CustomProviderResponseFormat.HTML,
                mappingAttributes = mapOf(
                    CustomProviderFields.COMMENT_USER to "text",
                    CustomProviderFields.COMMENT_TEXT to "text",
                    CustomProviderFields.COMMENT_PROFILE to "src",
                    CustomProviderFields.COMMENT_DATE to "datetime",
                ),
            ),
            MetadataInput("No Surprises", "Radiohead", "OK Computer"),
        )

        assertTrue(result.error, result.worked)
        assertEquals("radio_head_fan", result.comments.single().user)
        assertEquals("No alarms and no surprises.", result.comments.single().text)
        assertEquals("https://lastfm.freetls.fastly.net/avatar.jpg", result.comments.single().profile)
        assertEquals("2026-06-22T10:00:00Z", result.comments.single().date)
    }

    private fun provider(
        category: CustomProviderCategory,
        rootPath: String,
        mappings: Map<String, String>,
    ) = CustomMetadataProvider(
        id = "test",
        name = "Test provider",
        category = category,
        urlTemplate = "https://example.test/api?song={song}&artist={artist}",
        rootPath = rootPath,
        mappings = mappings,
    )

    private fun fetcherReturning(body: String, onRequest: (String) -> Unit = {}): CustomMetadataProviderFetcher {
        val client = OkHttpClient.Builder()
            .addInterceptor(Interceptor { chain ->
                onRequest(chain.request().url.toString())
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(body.toResponseBody("application/json".toMediaType()))
                    .build()
            })
            .build()
        return CustomMetadataProviderFetcher(MetadataHttp(client))
    }
}
