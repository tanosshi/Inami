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
    fun `framework stacks fall back to known labels`() {
        val coil = arrayOf(StackTraceElement("coil3.network.okhttp.OkHttpNetworkFetcher", "fetch", null, 1))
        val media = arrayOf(StackTraceElement("androidx.media3.datasource.okhttp.OkHttpDataSource", "open", null, 1))

        assertEquals("coil.image", resolveHttpOrigin(coil, null).label)
        assertEquals("media3.stream", resolveHttpOrigin(media, null).label)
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
