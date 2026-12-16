package com.tanos.inami.network.http

import com.tanos.inami.network.health.ProviderCircuitOpenException
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.IOException
import java.util.concurrent.CopyOnWriteArrayList

class PerfHttpEventsTest {

    private lateinit var server: MockWebServer
    private val events = CopyOnWriteArrayList<Pair<String, String>>()
    private val emitter: (String, () -> String) -> Unit = { kind, fields -> events += kind to fields() }

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private fun client(): OkHttpClient = OkHttpClient.Builder()
        .eventListenerFactory { PerfHttpEvents(emitter, enabled = { true }) }
        .build()

    private fun fields(kind: String): Map<String, String> {
        val line = events.last { it.first == kind }.second
        val out = LinkedHashMap<String, String>()
        var i = 0
        while (i < line.length) {
            while (i < line.length && line[i] == ' ') i++
            val keyStart = i
            while (i < line.length && line[i] != '=' && line[i] != ' ') i++
            val key = line.substring(keyStart, i)
            if (i >= line.length || line[i] != '=') {
                while (i < line.length && line[i] != ' ') i++
                continue
            }
            i++
            val value = if (i < line.length && line[i] == '"') {
                i++
                val valueStart = i
                while (i < line.length && line[i] != '"') i++
                val text = line.substring(valueStart, i)
                if (i < line.length) i++
                text
            } else {
                val valueStart = i
                while (i < line.length && line[i] != ' ') i++
                line.substring(valueStart, i)
            }
            out[key] = value
        }
        return out
    }

    @Test
    fun `records origin timing phases response fields and hides the query`() {
        server.enqueue(MockResponse().setBody("hello"))
        val request = Request.Builder().url(server.url("/v1/track?secret=1")).build()

        client().newCall(request).execute().use { response -> response.body?.string() }

        val fields = fields("http")
        val raw = events.last { it.first == "http" }.second
        assertEquals("okhttp", fields["transport"])
        assertEquals("200", fields["code"])
        assertTrue((fields["bytes"] ?: "0").toLong() >= 5)
        assertEquals("1", fields["exchanges"])
        assertEquals("0", fields["cache"])
        assertEquals("http/1.1", fields["protocol"])
        assertEquals("GET", fields["method"])
        assertEquals("/v1/track", fields["httpPath"])
        assertFalse(raw.contains("secret"))
        listOf("dnsMs", "tlsMs", "requestMs", "ttfbMs", "connectMs", "sentBytes", "protocol", "origin", "module", "screenStart")
            .forEach { key -> assertTrue("missing $key in $raw", fields.containsKey(key)) }
        assertTrue(fields["origin"].orEmpty().isNotBlank())
    }

    @Test
    fun `request tag overrides the stack origin`() {
        server.enqueue(MockResponse().setBody("ok"))
        val request = Request.Builder()
            .url(server.url("/image"))
            .tag(HttpOriginTag::class.java, HttpOriginTag("image:app"))
            .build()

        client().newCall(request).execute().use { response -> response.body?.string() }

        val fields = fields("http")
        assertEquals("image:app", fields["origin"])
        assertEquals("image", fields["module"])
    }

    @Test
    fun `newBuilder copies the listener`() {
        server.enqueue(MockResponse().setBody("copy"))
        val copy = client().newBuilder().build()

        copy.newCall(Request.Builder().url(server.url("/copy")).build()).execute().use { response -> response.body?.string() }

        assertEquals(1, events.count { it.first == "http" })
    }

    @Test
    fun `stack origin skips transport helpers and uses the caller`() {
        val frames = arrayOf(
            StackTraceElement("okhttp3.RealCall", "execute", null, -1),
            StackTraceElement("com.tanos.inami.data.metadata.fetchers.MetadataHttp", "get", null, 42),
            StackTraceElement("com.tanos.inami.data.metadata.fetchers.LyricsFetcher", "fetch", null, 77),
        )

        val origin = resolveHttpOrigin(frames, null)

        assertEquals("LyricsFetcher.fetch:77", origin.label)
        assertEquals("data.metadata", origin.module)
    }

    @Test
    fun `module label stays clean for root and data package classes`() {
        val dataLambda = arrayOf(
            StackTraceElement("com.tanos.inami.data.GenreCurator\$tag\$2", "invokeSuspend", null, 776),
        )
        val rootLambda = arrayOf(
            StackTraceElement("com.tanos.inami.MainActivity\$\$ExternalSyntheticLambda19", "invoke", null, 264),
        )

        assertEquals("data", resolveHttpOrigin(dataLambda, null).module)
        assertEquals("app", resolveHttpOrigin(rootLambda, null).module)
    }

    @Test
    fun `framework stacks fall back to known labels`() {
        val coil = arrayOf(StackTraceElement("coil3.network.okhttp.OkHttpNetworkFetcher", "fetch", null, 1))
        val media = arrayOf(StackTraceElement("androidx.media3.datasource.okhttp.OkHttpDataSource", "open", null, 1))

        assertEquals("coil.image", resolveHttpOrigin(coil, null).label)
        assertEquals("media3.stream", resolveHttpOrigin(media, null).label)
    }

    @Test
    fun `newpipe library stacks fall back to newpipe extractor`() {
        val frames = arrayOf(
            StackTraceElement("okhttp3.RealCall", "execute", null, -1),
            StackTraceElement("com.tanos.inami.provider.newpipe.OkHttpDownloader", "execute", null, 40),
            StackTraceElement("org.schabi.newpipe.extractor.services.youtube.YoutubeStreamExtractor", "onFetchPage", null, 120),
        )

        val origin = resolveHttpOrigin(frames, null)

        assertEquals("newpipe.extractor", origin.label)
        assertEquals("provider.newpipe", origin.module)
    }

    @Test
    fun `path sanitizer replaces content slugs ids and opaque tokens`() {
        assertEquals("/music/:id/_/:id/+shoutbox", sanitizeHttpPath("/music/C418/_/Taswell/+shoutbox", "www.last.fm"))
        assertEquals("/user/:id/shoutbox", sanitizeHttpPath("/user/alice/shoutbox", "www.last.fm"))
        assertEquals("/embed/track/:id", sanitizeHttpPath("/embed/track/4uLU6hMCjMI75M1A2tKUQC", "open.spotify.com"))
        assertEquals("/album/:id/tracks", sanitizeHttpPath("/album/506971561/tracks", "api.deezer.com"))
        assertEquals("/api/songs/:id", sanitizeHttpPath("/api/songs/212471", "vocadb.net"))
        assertEquals("/tracks/:id/comments", sanitizeHttpPath("/tracks/253612778/comments", "api-v2.soundcloud.com"))
        assertEquals("/vi/:id/hq720.jpg", sanitizeHttpPath("/vi/vJzIhiYJfl4/hq720.jpg", "i.ytimg.com"))
        assertEquals(
            "/image/thumb/Music126/v4/99/6c/59/:id/:id",
            sanitizeHttpPath("/image/thumb/Music126/v4/99/6c/59/996c5996-2c19-4bb3-8f3e-6a6b2c1d5d1e/143992.jpg", "is1-ssl.mzstatic.com"),
        )
        assertEquals("/:id", sanitizeHttpPath("/3JjySwfkRG8eCeWrfqx75Y53Yj_dAx2UyPldDnaP9ahgkH5k7", "yt3.googleusercontent.com"))
        assertEquals(
            "/image/thumb/Music/f5/dd/1b/:id/:id",
            sanitizeHttpPath("/image/thumb/Music/f5/dd/1b/mzi.typpqkfs.jpg/600x600bb.jpg", "is1-ssl.mzstatic.com"),
        )
        assertEquals("/:id", sanitizeHttpPath("/artworks-000123456789-abc123-t500x500.jpg", "i1.sndcdn.com"))
        assertEquals("/v1/track", sanitizeHttpPath("/v1/track", "api.example.test"))
        assertEquals("/api/v1/events", sanitizeHttpPath("/api/v1/events", "192.168.1.5"))
    }

    @Test
    fun `recorded path hides content ids`() {
        server.enqueue(MockResponse().setBody("ok"))
        val request = Request.Builder().url(server.url("/embed/track/4uLU6hMCjMI75M1A2tKUQC?secret=1")).build()

        client().newCall(request).execute().use { response -> response.body?.string() }

        val fields = fields("http")
        val raw = events.last { it.first == "http" }.second
        assertEquals("/embed/track/:id", fields["httpPath"])
        assertFalse(raw.contains("4uLU6hMCjMI75M1A2tKUQC"))
        assertFalse(raw.contains("secret"))
    }

    @Test
    fun `records request body bytes for a POST`() {
        server.enqueue(MockResponse().setBody("ok"))
        val request = Request.Builder().url(server.url("/upload")).post("hello".toRequestBody()).build()

        client().newCall(request).execute().use { response -> response.body?.string() }

        val fields = fields("http")
        assertEquals("POST", fields["method"])
        assertEquals("5", fields["sentBytes"])
        assertTrue(fields.containsKey("requestMs"))
    }

    @Test
    fun `records a failed call with an error label`() {
        val failing = OkHttpClient.Builder()
            .addInterceptor { throw IOException("boom") }
            .eventListenerFactory { PerfHttpEvents(emitter, enabled = { true }) }
            .build()

        val outcome = runCatching { failing.newCall(Request.Builder().url("http://localhost/fail").build()).execute() }

        assertTrue(outcome.isFailure)
        val fields = fields("http")
        assertEquals("IOException: boom", fields["error"])
        assertEquals("0", fields["code"])
    }

    @Test
    fun `error label keeps provider circuit open name`() {
        assertEquals(
            "ProviderCircuitOpenException: ws.audioscrobbler.com is cooling down",
            httpErrorLabel(ProviderCircuitOpenException("ws.audioscrobbler.com", null)),
        )
        assertEquals("IOException: boom", httpErrorLabel(IOException("boom")))
    }
}
