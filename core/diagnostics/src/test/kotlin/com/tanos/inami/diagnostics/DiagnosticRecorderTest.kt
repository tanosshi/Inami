package com.tanos.inami.diagnostics

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.nio.charset.StandardCharsets

class DiagnosticRecorderTest {

    @get:Rule
    val folder = TemporaryFolder()

    @Test
    fun `screen events update the screen of later records`() {
        val events = record(
            DiagnosticSettings(verbosity = DiagnosticVerbosity.DETAILED),
            initialScreen = "Settings",
            pairs = listOf(
                "home_scroll" to "homeTag=home#1 idx=2 off=10 scrolling=true",
                "screen" to "name=Home from=Settings",
                "home_scroll" to "homeTag=home#1 idx=2 off=20 scrolling=true",
            ),
        )

        assertEquals(3, events.size)
        assertEquals("Settings", events[0].getJSONObject("f").getString("screen"))
        assertEquals("Home", events[1].getJSONObject("f").getString("screen"))
        assertEquals("Home", events[1].getJSONObject("f").getString("name"))
        assertEquals("Home", events[2].getJSONObject("f").getString("screen"))
        assertEquals("home#1", events[2].getJSONObject("f").getString("homeTag"))
    }

    @Test
    fun `screen events update later records even when performance category is off`() {
        val settings = DiagnosticSettings(
            verbosity = DiagnosticVerbosity.DETAILED,
            categories = DiagnosticCategory.ALL - DiagnosticCategory.PERFORMANCE,
        )
        val events = record(
            settings,
            initialScreen = "Settings",
            pairs = listOf(
                "screen" to "name=Home from=Settings",
                "home_scroll" to "homeTag=home#1 idx=2 off=10 scrolling=true",
            ),
        )

        assertEquals(1, events.size)
        assertEquals("home_scroll", events[0].getString("name"))
        assertEquals("Home", events[0].getJSONObject("f").getString("screen"))
    }

    @Test
    fun `http rows keep the path and transport fields through privacy filtering`() {
        val events = record(
            DiagnosticSettings(verbosity = DiagnosticVerbosity.DETAILED),
            initialScreen = "Library",
            pairs = listOf(
                "http" to "ms=10 code=200 method=GET host=api.example.test httpPath=/v1/track " +
                    "origin=LyricsFetcher.fetch:77 module=data.metadata transport=webview main=1",
                "http_ws" to "state=closed code=1000 method=GET host=192.168.1.5 httpPath=/api/v1/events " +
                    "transport=okhttp origin=OkHttpRemoteTransport.openEvents",
            ),
        )

        assertEquals(2, events.size)
        val http = events[0].getJSONObject("f")
        assertEquals("/v1/track", http.getString("httpPath"))
        assertEquals("webview", http.getString("transport"))
        assertEquals("LyricsFetcher.fetch:77", http.getString("origin"))
        assertEquals("Library", http.getString("screen"))
        assertTrue(!http.has("path"))
        assertEquals("NETWORK", events[1].getString("cat").uppercase())
        assertEquals("/api/v1/events", events[1].getJSONObject("f").getString("httpPath"))
    }

    private fun record(
        settings: DiagnosticSettings,
        initialScreen: String,
        pairs: List<Pair<String, String>>,
    ): List<JSONObject> {
        val root = folder.newFolder()
        val store = DiagnosticStore(root, compressClosedSegments = false)
        store.start()
        val recorder = DiagnosticRecorder(processId = 1, uptimeMillis = { 0L })
        recorder.bind(store, "session", "process", startSequence = 1, settings = settings)
        recorder.updateScreen(initialScreen)
        pairs.forEach { (kind, fields) -> recorder.sinkEvent(kind, fields) }
        assertTrue(store.flushNow(60_000))
        store.close(60_000)
        return File(root, "segments").listFiles().orEmpty()
            .filter { it.isFile }
            .sortedBy { it.name }
            .flatMap { file ->
                file.readLines(StandardCharsets.UTF_8).filter { it.isNotBlank() }.map { JSONObject(it) }
            }
    }
}
