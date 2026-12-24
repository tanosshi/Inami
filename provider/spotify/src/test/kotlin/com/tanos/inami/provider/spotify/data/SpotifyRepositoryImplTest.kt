package com.tanos.inami.provider.spotify.data

import com.tanos.inami.common.UserFacingException
import com.tanos.inami.data.YouTubeMusicConnection
import com.tanos.inami.model.SpotifyIds
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okhttp3.mockwebserver.SocketPolicy
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Collections

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class SpotifyRepositoryImplTest {
    private val spotify = FakeSpotifyServer()
    private val store = MemoryStore()
    private val repository = repository()

    private fun repository(): SpotifyRepositoryImpl {
        val url = spotify.server.url("").toString().removeSuffix("/")
        // The player's script comes from another https host; the test server stands in for it.
        val http = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            chain.proceed(if (request.url.host == "cdn") request.newBuilder().url("$url${request.url.encodedPath}").build() else request)
        }.build()
        val client = SpotifyClient(http, store, Dispatchers.IO, url, "$url/query", "$url/playlist/v2")
        return SpotifyRepositoryImpl(client, store)
    }

    @After
    fun tearDown() = spotify.server.shutdown()

    @Test
    fun `connecting lists own, shared and liked playlists and skips what is gone`() = runBlocking {
        val library = repository.connect("open.spotify.com\tTRUE\t/\tTRUE\t0\tsp_dc\tsecret-session").getOrThrow()

        assertEquals("secret-session", store.session)
        assertEquals(listOf(SpotifyIds.LIKED_SONGS, MIX, "spotify:playlist:theirs"), library.playlists.map { it.id })
        val (liked, mix, theirs) = library.playlists
        assertTrue(liked.isLikedSongs && !liked.canEdit)
        assertTrue(mix.canEdit && mix.isOwn)
        assertTrue(!theirs.canEdit && !theirs.isOwn)
        assertEquals(library, (repository.connection.value as YouTubeMusicConnection.Connected).library)
        assertEquals(library, (repository().connection.value as YouTubeMusicConnection.Connected).library)
    }

    @Test
    fun `song counts show before a playlist is opened and only edited playlists are counted again`() = runBlocking {
        fun counts() = (repository.connection.value as YouTubeMusicConnection.Connected).library.playlists.map { it.trackCount }
        suspend fun refresh() {
            store.library = store.library?.copy(savedAtMs = 0)
            repository.refreshLibrary().getOrThrow()
        }
        spotify.songs(7)
        repository.connect("sp_dc=secret").getOrThrow()
        assertEquals(listOf(3, 7, 7), counts())
        assertEquals(2, spotify.counted)

        refresh()
        assertEquals(2, spotify.counted)

        spotify.songs(9)
        spotify.mixRevision = "r2"
        refresh()
        assertEquals(listOf(3, 9, 7), counts())
        assertEquals(3, spotify.counted)

        repository.addToPlaylist(MIX, listOf("spotify:track:new")).getOrThrow()
        assertEquals(listOf(3, 10, 7), counts())

        spotify.failingOffset = 0
        spotify.mixRevision = "r3"
        refresh()
        assertEquals("a failed count keeps the last one", listOf(3, 10, 7), counts())
        spotify.failingOffset = -1
        refresh()
        assertEquals(5, spotify.counted)
    }

    @Test
    fun `a refused login is forgotten and says so`() = runBlocking {
        spotify.tokenCode = 401
        assertTrue(repository.connect("sp_dc=old").exceptionOrNull() is SpotifyLoginExpiredException)
        assertNull(store.session)
        assertTrue(repository.connection.value is YouTubeMusicConnection.Error)
        assertTrue(repository.connect("nothing useful").exceptionOrNull() is UserFacingException)
    }

    @Test
    fun `an outdated login code and an outdated query are read again from the web player`() = runBlocking {
        store.session = "secret"
        store.webPlayer = SpotifyWebPlayer("old", "1", 1, emptyMap(), readAtMs = System.currentTimeMillis() - 3_600_000)
        assertTrue(repository.refreshLibrary().isSuccess)
        assertEquals(2, store.webPlayer?.codeVersion)

        store.webPlayer = store.webPlayer?.copy(queryHashes = emptyMap())
        assertEquals(listOf("spotify:track:0"), repository.apply { spotify.songs(1) }.currentPlaylistTracks(MIX).getOrThrow().map { it.sourceId })
    }

    @Test
    fun `a long playlist is read whole and in order, or not at all`() = runBlocking {
        store.session = "secret"
        spotify.songs(250)
        assertEquals(List(250) { "spotify:track:$it" }, repository.currentPlaylistTracks(MIX).getOrThrow().map { it.sourceId })

        spotify.failingOffset = 100
        assertTrue(repository.currentPlaylistTracks(MIX).isFailure)
        assertEquals("the last list still shows", 250, repository.playlistTracks(MIX, preferCache = false).getOrThrow().size)
    }

    @Test
    fun `songs whose answer got lost are not added twice`() = runBlocking {
        store.session = "secret"
        spotify.songs(1)
        spotify.loseNextAddAnswer = true
        repository.addToPlaylist(MIX, listOf("spotify:track:a", "spotify:track:b")).getOrThrow()
        assertEquals(listOf("spotify:track:0", "spotify:track:a", "spotify:track:b"), spotify.uris())
    }

    @Test
    fun `removing and moving work on places in the playlist`() = runBlocking {
        store.session = "secret"
        spotify.songs(5)
        repository.removeFromPlaylist(MIX, setOf("spotify:track:1", "spotify:track:gone")).getOrThrow()
        assertEquals(listOf(0, 2, 3, 4).map { "spotify:track:$it" }, spotify.uris())

        val wanted = listOf(4, 3, 0, 2).map { "spotify:track:$it" }
        repository.reorderPlaylist(MIX, wanted).getOrThrow()
        assertEquals(wanted, spotify.uris())
    }

    @Test
    fun `random new orders arrive as asked with neighbours sharing a move`() {
        val random = kotlin.random.Random(3)
        repeat(200) {
            val entries = List(14) { SpotifyEntry("u$it", spotifySong("spotify:track:$it")) }
            val wanted = entries.map { it.track.sourceId }.shuffled(random)
            var order = entries.map { it.uid }
            planMoves(entries, wanted).forEach { move -> order = moved(order, move.item, move.before?.single()) }
            assertEquals(wanted, order.map { uid -> entries.first { it.uid == uid }.track.sourceId })
        }
        val entries = List(6) { SpotifyEntry("u$it", spotifySong("spotify:track:$it")) }
        val lastThreeFirst = listOf(3, 4, 5, 0, 1, 2).map { "spotify:track:$it" }
        assertEquals(1, planMoves(entries, lastThreeFirst).size)
    }

    @Test
    fun `new, renamed and deleted playlists show at once`() = runBlocking {
        repository.connect("sp_dc=secret").getOrThrow()
        fun titles() = (repository.connection.value as YouTubeMusicConnection.Connected).library.playlists.map { it.title }

        val made = repository.createPlaylist("Road \"trip\"").getOrThrow()
        assertEquals(listOf("Liked Songs", "Road \"trip\"", "Mix", "Theirs"), titles())
        assertTrue(spotify.changes.any { "/user/me%20too/rootlist/changes" in it.first && made.id in it.second && "ADD" in it.second })

        repository.renamePlaylist(made.id, "Trip").getOrThrow()
        assertEquals("Trip", titles()[1])
        repository.deletePlaylist(made.id).getOrThrow()
        assertEquals(listOf("Liked Songs", "Mix", "Theirs"), titles())
        assertTrue(repository.deletePlaylist(SpotifyIds.LIKED_SONGS).isFailure)
    }

    @Test
    fun `the session only goes along with the token request`() = runBlocking {
        repository.connect("sp_dc=secret").getOrThrow()
        assertTrue(spotify.requests.any { it.getHeader("Cookie") == "sp_dc=secret" })
        assertTrue(spotify.requests.filter { it.getHeader("Cookie") != null }.all { it.path.orEmpty().startsWith("/api/token") })
    }

    @Test
    fun `disconnecting forgets the account`() = runBlocking {
        repository.connect("sp_dc=secret").getOrThrow()
        repository.disconnect()
        assertEquals(YouTubeMusicConnection.Disconnected, repository.connection.value)
        assertNull(store.session)
        assertNull(store.library)
        assertTrue(repository.currentPlaylistTracks(MIX).isFailure)
    }
}

internal const val MIX = "spotify:playlist:mix"

internal fun spotifySong(uri: String) = SpotifyParser.playlistSongs(
    Json.parseToJsonElement("""{"playlistV2":{"content":{"totalCount":1,"items":[${songJson("x", uri)}]}}}""") as JsonObject,
).items.single().track

private fun songJson(uid: String, uri: String) =
    """{"uid":"$uid","itemV2":{"data":{"__typename":"Track","uri":"$uri","name":"Song","trackDuration":{"totalMilliseconds":1000}}}}"""

/** Spotify keeps the order the moved songs have in the playlist, whatever order they are named in. */
private fun moved(order: List<String>, uids: List<String>, before: String?): List<String> {
    val moving = order.filter { it in uids }
    val rest = order - moving.toSet()
    val at = before?.let(rest::indexOf) ?: rest.size
    return rest.take(at) + moving + rest.drop(at)
}

private class MemoryStore : SpotifyAccountStore {
    override var session: String? = null
    override var username: String? = null
    override var library: SavedLibrary? = null
    override var webPlayer: SpotifyWebPlayer? = null
    override fun clearAccount() {
        session = null
        username = null
        library = null
    }
}

private class FakeSpotifyServer : Dispatcher() {
    val server = MockWebServer().also { it.dispatcher = this }
    val requests: MutableList<RecordedRequest> = Collections.synchronizedList(ArrayList())
    val changes: MutableList<Pair<String, String>> = Collections.synchronizedList(ArrayList())
    @Volatile var tokenCode = 200
    @Volatile var failingOffset = -1
    @Volatile var loseNextAddAnswer = false
    @Volatile var mixRevision = "r1"
    @Volatile var counted = 0
    private var next = 0
    private var songs = listOf<Pair<String, String>>()

    fun songs(count: Int) {
        songs = List(count) { "uid${next++}" to "spotify:track:$it" }
    }

    fun uris(): List<String> = songs.map { it.second }

    override fun dispatch(request: RecordedRequest): MockResponse = synchronized(this) {
        requests += request
        val path = request.path.orEmpty()
        val body = request.body.readUtf8()
        when {
            path == "/" -> MockResponse().setBody(webPlayerPage("https://cdn/"))
            path.endsWith(".js") -> MockResponse().setBody(WEB_PLAYER_SCRIPT)
            path == "/api/server-time" -> json("""{"serverTime":1766400000}""")
            path.startsWith("/api/token") -> when {
                tokenCode != 200 -> MockResponse().setResponseCode(tokenCode)
                "totp=$LOGIN_CODE" !in path -> MockResponse().setResponseCode(400)
                else -> json("""{"accessToken":"t","isAnonymous":false,"accessTokenExpirationTimestampMs":${System.currentTimeMillis() + 3_600_000}}""")
            }
            path == "/query" -> query(body)
            else -> {
                changes += path to body
                json("""{"uri":"spotify:playlist:new","revision":"r"}""")
            }
        }
    }

    private fun query(body: String): MockResponse {
        val root = Json.parseToJsonElement(body) as JsonObject
        if (root.child("extensions", "persistedQuery")?.text("sha256Hash")?.length != 64) {
            return MockResponse().setResponseCode(412).setBody("Invalid query hash")
        }
        val variables = root.child("variables")!!
        fun texts(key: String) = variables.list(key).map { it.toString().trim('"') }
        return when (root.text("operationName")) {
            SpotifyQueries.PROFILE -> json("""{"data":{"me":{"profile":{"username":"me too"}}}}""")
            SpotifyQueries.LIBRARY -> json(LIBRARY.replace("MIX_REVISION", mixRevision))
            SpotifyQueries.PLAYLIST_SONGS -> {
                val offset = variables.number("offset")!!.toInt()
                if (variables.number("limit") == 0L) counted++
                if (offset == failingOffset) return MockResponse().setResponseCode(404)
                val page = songs.drop(offset).take(variables.number("limit")!!.toInt()).joinToString(",") { (uid, uri) -> songJson(uid, uri) }
                json("""{"data":{"playlistV2":{"content":{"totalCount":${songs.size},"items":[$page]}}}}""")
            }
            SpotifyQueries.ADD -> {
                songs = songs + texts("playlistItemUris").map { "uid${next++}" to it }
                if (loseNextAddAnswer) {
                    loseNextAddAnswer = false
                    MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AFTER_REQUEST)
                } else {
                    json("""{"data":{}}""")
                }
            }
            SpotifyQueries.REMOVE -> json("""{"data":{}}""").also { songs = songs.filterNot { it.first in texts("uids") } }
            SpotifyQueries.MOVE -> {
                val order = moved(songs.map { it.first }, texts("uids"), variables.child("newPosition")?.text("fromUid"))
                songs = order.map { uid -> songs.first { it.first == uid } }
                json("""{"data":{}}""")
            }
            else -> MockResponse().setResponseCode(500)
        }
    }

    private fun json(text: String) = MockResponse().setBody(text)

    private companion object {
        fun entry(data: String) = """{"item":{"data":$data}}"""
        val LIBRARY = """{"data":{"me":{"libraryV3":{"totalCount":4,"items":[""" + listOf(
            entry("""{"__typename":"Playlist","uri":"$MIX","revisionId":"MIX_REVISION","name":"Mix","ownerV2":{"data":{"username":"me too"}},"currentUserCapabilities":{"canEditItems":true,"canView":true}}"""),
            entry("""{"__typename":"NotFound"}"""),
            entry("""{"__typename":"PseudoPlaylist","uri":"spotify:collection:tracks","name":"Liked Songs","count":3}"""),
            entry("""{"__typename":"Playlist","uri":"spotify:playlist:theirs","revisionId":"t1","name":"Theirs","ownerV2":{"data":{"username":"other"}},"currentUserCapabilities":{"canEditItems":false,"canView":true}}"""),
        ).joinToString(",") + "]}}}}"
    }
}
