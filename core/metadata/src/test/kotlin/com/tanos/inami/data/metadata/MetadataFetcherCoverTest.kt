package com.tanos.inami.data.metadata

import com.tanos.inami.model.CustomMetadataProvider
import com.tanos.inami.model.CustomProviderCategory
import com.tanos.inami.model.CustomProviderFields
import com.tanos.inami.model.MetadataEnricherOption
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

class MetadataFetcherCoverTest {

    private val input = MetadataInput(title = "Illegal", artist = "PinkPantheress", album = "Fancy That", durationMs = 149_000)

    @Test
    fun `iTunes song match supplies canonical names and cover`() = runTest {
        val requests = mutableListOf<String>()
        val fetcher = fetcher(requests) { url ->
            if ("itunes.apple.com" in url && "entity=song" in url) ITUNES_SONG else EMPTY_ITUNES
        }

        val match = fetcher.fetchCover(input, setOf(MetadataEnricherOption.COVERS_ITUNES), emptyList())

        assertEquals("PinkPantheress", match?.artist)
        assertEquals("Illegal", match?.title)
        assertEquals("Fancy That", match?.album)
        assertEquals("https://img.test/1000x1000bb.jpg", match?.artworkUrl)
    }

    @Test
    fun `custom cover provider fills in when catalogue sources have nothing`() = runTest {
        val requests = mutableListOf<String>()
        val fetcher = fetcher(requests) { url ->
            if ("covers.test" in url) """{"image":"https://covers.test/illegal.jpg"}""" else EMPTY_ITUNES
        }

        val match = fetcher.fetchCover(
            input,
            setOf(MetadataEnricherOption.COVERS_ITUNES),
            listOf(coverProvider(enabled = true), coverProvider(enabled = false).copy(id = "off")),
        )

        assertEquals("https://covers.test/illegal.jpg", match?.artworkUrl)
        assertEquals(1, requests.count { "covers.test" in it })
    }

    @Test
    fun `nothing is requested when every cover source is switched off`() = runTest {
        val requests = mutableListOf<String>()
        val fetcher = fetcher(requests) { ITUNES_SONG }

        val match = fetcher.fetchCover(input, setOf(MetadataEnricherOption.LYRICS_LRCLIB), emptyList())

        assertNull(match)
        assertTrue(requests.isEmpty())
    }

    @Test
    fun `scrobble cover costs one Deezer request`() = runTest {
        val requests = mutableListOf<String>()
        val fetcher = fetcher(requests) { DEEZER_SONG }

        val cover = fetcher.quickTrackCover("PinkPantheress", "Illegal", 149_000, setOf(MetadataEnricherOption.COVERS_DEEZER))

        assertEquals("https://img.test/deezer.jpg", cover)
        assertEquals(1, requests.size)
    }

    @Test
    fun `scrobble cover leaves Deezer alone when it is off`() = runTest {
        val requests = mutableListOf<String>()
        val fetcher = fetcher(requests) { DEEZER_SONG }

        assertNull(fetcher.quickTrackCover("PinkPantheress", "Illegal", null, setOf(MetadataEnricherOption.COVERS_ITUNES)))
        assertTrue(requests.isEmpty())
    }

    private fun coverProvider(enabled: Boolean) = CustomMetadataProvider(
        id = "covers",
        name = "Covers",
        category = CustomProviderCategory.COVERS,
        urlTemplate = "https://covers.test/api?song={song}&artist={artist}",
        rootPath = "",
        mappings = mapOf(CustomProviderFields.VALUE to "image"),
        enabled = enabled,
    )

    private fun fetcher(requests: MutableList<String>, respond: (String) -> String) = MetadataFetcher(
        client = OkHttpClient.Builder()
            .addInterceptor(Interceptor { chain ->
                val url = chain.request().url.toString()
                requests += url
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(respond(url).toResponseBody("application/json".toMediaType()))
                    .build()
            })
            .build(),
    )

    private companion object {
        const val EMPTY_ITUNES = """{"resultCount":0,"results":[]}"""
        const val DEEZER_SONG = """{"data":[{"title":"Illegal","duration":149,"artist":{"name":"PinkPantheress"},
            "album":{"title":"Fancy That","md5_image":"abc","cover_xl":"https://img.test/deezer.jpg"}}]}"""
        const val ITUNES_SONG = """{"resultCount":1,"results":[{"wrapperType":"track","kind":"song",
            "artistName":"PinkPantheress","trackName":"Illegal","collectionName":"Fancy That",
            "trackTimeMillis":149000,"artworkUrl100":"https://img.test/100x100bb.jpg"}]}"""
    }
}
