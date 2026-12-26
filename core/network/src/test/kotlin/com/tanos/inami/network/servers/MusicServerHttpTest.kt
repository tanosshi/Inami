package com.tanos.inami.network.servers

import com.tanos.inami.common.MusicServerUris
import com.tanos.inami.common.causeChain
import com.tanos.inami.data.MusicServerException
import com.tanos.inami.data.MusicServerFailure
import com.tanos.inami.data.MusicServerLogin
import com.tanos.inami.model.MusicServerKind
import com.tanos.inami.model.ServerAlbumOrder
import com.tanos.inami.network.http.NetworkAccessPolicy
import com.tanos.inami.network.http.OfflineModeInterceptor
import java.io.IOException
import java.net.InetAddress
import kotlinx.coroutines.runBlocking
import okhttp3.Request
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class MusicServerHttpTest {
    private val server = MockWebServer()
    private val asked = java.util.Collections.synchronizedList(mutableListOf<RecordedRequest>())
    private var answer: (RecordedRequest) -> MockResponse = { MockResponse().setResponseCode(404) }

    private class Connections : MusicServerConnections {
        var saved: MusicServerConnection? = null
        var rejected: MusicServerConnection? = null

        override fun find(serverId: String) = saved?.takeIf { it.id == serverId }

        override fun onRejected(connection: MusicServerConnection) {
            rejected = connection
        }
    }

    private val connections = Connections()
    private val policy = NetworkAccessPolicy().apply { setOffline(false) }
    private val http = MusicServerHttp(OfflineModeInterceptor(policy), policy, connections)
    private val address get() = "http://127.0.0.1:${server.port}"

    @Before
    fun start() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                asked += request
                return answer(request)
            }
        }
        server.start(InetAddress.getByName("127.0.0.1"), 0)
    }

    @After
    fun stop() = server.shutdown()

    private fun json(body: String) = MockResponse().setHeader("Content-Type", "application/json").setBody(body)

    private fun subsonic(content: String) = json("""{"subsonic-response":{"version":"1.16.1","type":"navidrome",$content}}""")

    private val ok = """"status":"ok""""
    private fun error(code: Int) = """"status":"failed","error":{"code":$code,"message":"no"}"""

    private fun connect(credential: MusicServerCredential = MusicServerCredential.SubsonicToken("salt", "SECRET")) {
        val kind = if (credential is MusicServerCredential.JellyfinToken) MusicServerKind.JELLYFIN else MusicServerKind.SUBSONIC
        connections.saved = MusicServerConnection("srv", kind, "Home", "$address/", "me", credential)
    }

    private fun signIn(allowUnencrypted: Boolean = true) = runBlocking {
        MusicServerSignIn(http).signIn(MusicServerLogin(address, "me", "hunter2", allowUnencrypted))
    }

    private fun failureOf(block: () -> Unit): MusicServerFailure =
        assertThrows(MusicServerException::class.java) { block() }.failure

    private fun open(url: String?, range: String? = null) =
        http.client.newCall(Request.Builder().url(url!!).apply { range?.let { header("Range", it) } }.build()).execute()

    @Test
    fun `a Subsonic sign-in sends a token and never the password`() {
        answer = { if (it.path!!.startsWith("/rest/ping")) subsonic(ok) else MockResponse().setResponseCode(404) }
        val connection = signIn()
        assertEquals(MusicServerKind.SUBSONIC, connection.kind)
        assertEquals("Navidrome", connection.name)
        val token = connection.credential as MusicServerCredential.SubsonicToken
        assertEquals(subsonicToken("hunter2", token.salt), token.token)
        assertTrue(asked.none { "hunter2" in it.path!! || "hunter2".toByteArray().toHex() in it.path!! })
        assertEquals("the same account keeps its id", connection.id, signIn().id)
    }

    @Test
    fun `nothing about the account is sent before an unencrypted connection is allowed`() {
        answer = { if (it.path!!.startsWith("/rest/ping")) subsonic(error(10)) else MockResponse().setResponseCode(404) }
        assertEquals(MusicServerFailure.NOT_ENCRYPTED, failureOf { signIn(allowUnencrypted = false) })
        assertTrue(asked.none { it.requestUrl!!.queryParameter("u") != null })
    }

    @Test
    fun `a wrong Subsonic password is told apart from a broken server`() {
        answer = { if (it.path!!.startsWith("/rest/ping")) subsonic(error(40)) else MockResponse().setResponseCode(404) }
        assertEquals(MusicServerFailure.WRONG_PASSWORD, failureOf { signIn() })
        answer = { MockResponse().setBody("<html>router</html>") }
        assertEquals(MusicServerFailure.NOT_A_MUSIC_SERVER, failureOf { signIn() })
    }

    @Test
    fun `a server without token sign-in gets the password instead`() {
        answer = { request ->
            val url = request.requestUrl!!
            when {
                url.queryParameter("p") != null -> subsonic(ok)
                url.queryParameter("t") != null -> subsonic(error(41))
                url.encodedPath.startsWith("/rest/") -> subsonic(error(10))
                else -> MockResponse().setResponseCode(404)
            }
        }
        assertEquals(MusicServerCredential.SubsonicPassword("hunter2"), signIn().credential)
    }

    @Test
    fun `Jellyfin is recognised and signs in with its token`() {
        answer = {
            when (it.requestUrl!!.encodedPath) {
                "/System/Info/Public" -> json("""{"ProductName":"Jellyfin Server","ServerName":"Den"}""")
                "/Users/AuthenticateByName" -> json("""{"AccessToken":"T","User":{"Id":"U"}}""")
                else -> MockResponse().setResponseCode(404)
            }
        }
        val connection = signIn()
        assertEquals("Den", connection.name)
        val credential = connection.credential as MusicServerCredential.JellyfinToken
        assertEquals("T" to "U", credential.token to credential.userId)
        assertFalse("SECRET is kept out of logs", "\"T\"" in connection.toString())
    }

    @Test
    fun `a song streams with ranges and its answer shows no sign-in`() {
        connect()
        answer = {
            MockResponse().setResponseCode(206).setHeader("Content-Type", "audio/flac").setHeader("Content-Range", "bytes 5-9/10").setBody("56789")
        }
        val uri = MusicServerUris.song("srv", "id/1 x")
        open(MusicServerHttp.mediaUrl(uri), "bytes=5-").use { response ->
            assertEquals("56789", response.body!!.string())
            assertFalse("SECRET" in response.request.url.toString())
            assertNull(response.request.header("Authorization"))
        }
        val request = asked.single()
        assertEquals("bytes=5-", request.getHeader("Range"))
        assertEquals("127.0.0.1:${server.port}", request.getHeader("Host"))
        assertEquals("id/1 x", request.requestUrl!!.queryParameter("id"))
        assertEquals("SECRET", request.requestUrl!!.queryParameter("t"))
    }

    @Test
    fun `an error inside a successful answer is not played`() {
        connect()
        answer = { subsonic(error(40)) }
        val refused = assertThrows(IOException::class.java) { open(MusicServerHttp.mediaUrl(MusicServerUris.song("srv", "1"))).close() }
        assertEquals(MusicServerFailure.SIGN_IN_AGAIN, refused.toServerException().failure)
        assertEquals(connections.saved, connections.rejected)
        answer = { subsonic(error(70)) }
        val gone = assertThrows(IOException::class.java) { open(MusicServerHttp.mediaUrl(MusicServerUris.song("srv", "1"))).close() }
        assertEquals(MusicServerFailure.NOT_FOUND, gone.causeChain().firstNotNullOf { it as? MusicServerException }.failure)
        assertFalse("no address or token in the message", gone.causeChain().any { "SECRET" in it.message.orEmpty() })
    }

    @Test
    fun `a removed server and offline mode say so without a request`() {
        val uri = MusicServerUris.song("srv", "1")
        val removed = assertThrows(IOException::class.java) { open(MusicServerHttp.mediaUrl(uri)).close() }
        assertEquals(MusicServerFailure.REMOVED, removed.toServerException().failure)
        connect()
        policy.setOffline(true)
        val offline = assertThrows(IOException::class.java) { open(MusicServerHttp.mediaUrl(uri)).close() }
        assertEquals(MusicServerFailure.OFFLINE_MODE, offline.toServerException().failure)
        assertEquals(MusicServerFailure.OFFLINE_MODE, failureOf { signIn() })
        assertTrue(asked.isEmpty())
    }

    @Test
    fun `Jellyfin media carries the token in a header only`() {
        connect(MusicServerCredential.JellyfinToken("SECRET", "U", "D"))
        answer = { MockResponse().setHeader("Content-Type", "image/webp").setBody("x") }
        open(MusicServerHttp.coverUrl(MusicServerUris.cover("srv", "77"), 320)).close()
        val request = asked.single()
        assertEquals("/Items/77/Images/Primary?maxWidth=320&quality=90", request.path)
        assertTrue("SECRET" in request.getHeader("Authorization")!!)
    }

    @Test
    fun `album pages end when the server has no more`() = runBlocking {
        connect()
        answer = { request ->
            val from = request.requestUrl!!.queryParameter("offset")!!.toInt()
            val albums = (from until minOf(from + 2, 3)).joinToString { """{"id":"$it","name":"Album $it"}""" }
            subsonic("""$ok,"albumList2":{"album":[$albums]}""")
        }
        val api = MusicServerApi.of(http, connections.saved!!)
        val first = api.albums(ServerAlbumOrder.NAME, 0, 2)
        assertEquals(2, first.nextOffset)
        val second = api.albums(ServerAlbumOrder.NAME, 2, 2)
        assertEquals(listOf("Album 2"), second.items.map { it.name })
        assertNull(second.nextOffset)
    }
}
