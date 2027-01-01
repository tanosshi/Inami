package com.tanos.inami.provider.youtube.data.impl

import com.tanos.inami.model.ReleaseType
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.IOException

class ArtistCatalogTest {
    @get:Rule
    val folder = TemporaryFolder()

    private var clock = 1_000_000_000_000L
    private var offline = false
    private val asked = mutableListOf<String>()

    private val catalog by lazy {
        ArtistCatalog(folder.root, { clock }) { endpoint, payload ->
            if (offline) throw IOException("offline")
            val target = payload["browseId"]?.jsonPrimitive?.content ?: endpoint
            asked += target
            answer(target, payload)
        }
    }

    @Test
    fun `a preview row is replaced by the full list and a short row is kept`() = runBlocking {
        val found = requireNotNull(catalog.discography("Ado"))

        assertEquals("Ado", found.artistName)
        assertEquals("VLsongs", found.songsPlaylistId)
        assertEquals(listOf("MPREalbum1", "MPREalbum2", "MPREep", "MPREsingle"), found.releases.map { it.id })
        assertEquals(
            listOf(ReleaseType.ALBUM, ReleaseType.ALBUM, ReleaseType.EP, ReleaseType.SINGLE),
            found.releases.map { it.type },
        )
        assertEquals(listOf(2026, 2024, 2023, null), found.releases.map { it.year })
    }

    @Test
    fun `release songs take the release credit and skip rows that cannot play`() = runBlocking {
        val release = requireNotNull(catalog.discography("Ado")).releases.first()

        val tracks = catalog.releaseTracks(release)

        assertEquals(listOf("v1", "v2"), tracks.map { it.sourceId })
        assertEquals(listOf("Ado & Guest", "Ado"), tracks.map { it.artist })
        assertEquals(listOf(245_000L, 3_723_000L), tracks.map { it.durationMs })
        assertEquals("Album one", tracks.first().album)
    }

    @Test
    fun `a song the search leaves out is read from its album`() = runBlocking {
        val song = catalog.songOnAlbum("Two", "Ado", "Album one", 3_722_000L)
        assertEquals("v2", song?.sourceId)
        assertEquals("song", song?.youtubeInfo?.resultType)
        assertNull(catalog.songOnAlbum("Two", "Ado", "Album one", 200_000L))
        assertNull(catalog.songOnAlbum("Two", "Someone else", "Album one", 3_722_000L))
    }

    @Test
    fun `saved pages answer without a request and survive a lost connection`() = runBlocking {
        val first = catalog.discography("Ado")
        val requests = asked.size
        assertEquals(first, catalog.discography("ado"))
        assertEquals(requests, asked.size)

        clock += 13 * 60 * 60 * 1_000L
        offline = true
        assertEquals(first, catalog.discography("Ado"))
        assertTrue(runCatching { catalog.discography("Someone else") }.exceptionOrNull() is IOException)
    }

    @Test
    fun `picks the same artist and never a namesake`() {
        val results = listOf(ArtistResult("UC1", "Phantom Siita"), ArtistResult("UC2", "ADO"))
        assertEquals("UC2", pickArtist("Ado", results)?.browseId)
        assertEquals("UC3", pickArtist("Hikaru Utada", listOf(ArtistResult("UC3", "Utada")))?.browseId)
        assertEquals("UC4", pickArtist("米津玄師", listOf(ArtistResult("UC4", "Kenshi Yonezu")))?.browseId)
        assertNull(pickArtist("John", listOf(ArtistResult("UC5", "John Legend"))))
        assertNull(pickArtist("Nobody", listOf(ArtistResult("UC6", "Daft Punk"))))
    }

    private fun answer(target: String, payload: JsonObject): JsonElement = Json.parseToJsonElement(
        when (target) {
            "search" -> """{"rows":[${artistRow("Phantom Siita", "UC1")},${artistRow("Ado", "UC2")},
                ${albumRow("Album one", "Album • Nobody • 2020", "MPREother")},${albumRow("Album one", "Album • Ado • 2026", "MPREalbum1")}]}"""
            "UC2" -> """{"rows":[
                {"musicShelfRenderer":{"contents":[],"bottomEndpoint":{"browseEndpoint":{"browseId":"VLsongs"}}}},
                ${shelf("Albums", listOf(tile("Album one", "2026", "MPREalbum1")), more = true)},
                ${shelf("Singles & EPs", listOf(tile("Extended", "EP • 2023", "MPREep"), tile("One", "Single", "MPREsingle")), more = false)},
                ${shelf("Featured on", listOf(tile("Mix", "Playlist", "MPREmix")), more = false)}]}"""
            "MPADalbums" -> {
                assertEquals("all", payload["params"]?.jsonPrimitive?.content)
                """{"items":[${tile("Album one", "Album • 2026", "MPREalbum1")},${tile("Album two", "Album • 2024", "MPREalbum2")}]}"""
            }
            "MPREalbum1" -> """{"header":{"musicResponsiveHeaderRenderer":{"straplineTextOne":{"runs":[{"text":"Ado"}]}}},
                "shelf":{"musicShelfRenderer":{"contents":[
                ${songRow("One", listOf("Ado", " & ", "Guest"), "4:05", "v1")},
                ${songRow("Two", emptyList(), "1:02:03", "v2")},
                ${songRow("Gone", emptyList(), "2:00", null)}]}}}"""
            else -> error("Unexpected request for $target")
        },
    )

    private fun runs(vararg texts: String): String =
        texts.joinToString(",", prefix = "{\"runs\":[", postfix = "]}") { "{\"text\":\"$it\"}" }

    private fun artistRow(name: String, id: String) =
        """{"musicResponsiveListItemRenderer":{"flexColumns":[${column(runs(name))}],
            "navigationEndpoint":{"browseEndpoint":{"browseId":"$id"}}}}"""

    private fun albumRow(title: String, details: String, id: String) =
        """{"musicResponsiveListItemRenderer":{"flexColumns":[${column(runs(title))},${column(runs(details))}],
            "navigationEndpoint":{"browseEndpoint":{"browseId":"$id"}}}}"""

    private fun column(text: String) = """{"musicResponsiveListItemFlexColumnRenderer":{"text":$text}}"""

    private fun tile(title: String, subtitle: String, id: String) =
        """{"musicTwoRowItemRenderer":{"title":${runs(title)},"subtitle":${runs(subtitle)},
            "navigationEndpoint":{"browseEndpoint":{"browseId":"$id"}}}}"""

    private fun shelf(title: String, tiles: List<String>, more: Boolean): String {
        val button = if (!more) {
            ""
        } else {
            ",\"moreContentButton\":{\"buttonRenderer\":{\"navigationEndpoint\":" +
                "{\"browseEndpoint\":{\"browseId\":\"MPADalbums\",\"params\":\"all\"}}}}"
        }
        return """{"musicCarouselShelfRenderer":{"header":{"musicCarouselShelfBasicHeaderRenderer":
            {"title":${runs(title)}$button}},"contents":[${tiles.joinToString(",")}]}}"""
    }

    private fun songRow(title: String, artist: List<String>, length: String, id: String?): String {
        val credit = if (artist.isEmpty()) "{}" else runs(*artist.toTypedArray())
        val video = if (id == null) "" else ",\"playlistItemData\":{\"videoId\":\"$id\"}"
        return """{"musicResponsiveListItemRenderer":{"flexColumns":[${column(runs(title))},${column(credit)}],
            "fixedColumns":[{"musicResponsiveListItemFixedColumnRenderer":{"text":${runs(length)}}}]$video}}"""
    }
}
