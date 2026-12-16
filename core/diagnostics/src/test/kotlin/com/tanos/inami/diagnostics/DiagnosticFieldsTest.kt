package com.tanos.inami.diagnostics

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DiagnosticFieldsTest {

    @Test
    fun `parses quoted and unquoted fields`() {
        val fields = DiagnosticFields.parse(
            "ms=12.50 screen=\"Settings page\" error=\"Socket closed: reason x\" path=/api/v1 code=200",
        )
        assertEquals("12.50", fields["ms"])
        assertEquals("Settings page", fields["screen"])
        assertEquals("Socket closed: reason x", fields["error"])
        assertEquals("/api/v1", fields["path"])
        assertEquals("200", fields["code"])
    }

    @Test
    fun `keeps values that contain an equals sign`() {
        val fields = DiagnosticFields.parse("error=a=b=c flag")
        assertEquals("a=b=c", fields["error"])
        assertEquals("", fields["flag"])
    }

    @Test
    fun `caps the field count`() {
        val raw = (0 until 200).joinToString(" ") { "k$it=$it" }
        assertEquals(DiagnosticFields.MAX_FIELDS, DiagnosticFields.parse(raw).size)
    }

    @Test
    fun `redacts credentials and drops user content`() {
        val filtered = DiagnosticPrivacy.filter(
            mapOf(
                "authorization" to "Bearer abc",
                "api_key" to "secret",
                "title" to "My private song",
                "uri" to "https://example.test/audio?id=42&token=abc",
                "data" to "/storage/music/name.flac",
                "host" to "example.test",
                "httpPath" to "/api/v1/track",
                "path" to "/storage/music/name.flac",
                "ms" to "12",
            ),
        )
        assertEquals(DiagnosticPrivacy.REDACTED, filtered["authorization"])
        assertEquals(DiagnosticPrivacy.REDACTED, filtered["api_key"])
        assertEquals(DiagnosticPrivacy.OMITTED, filtered["title"])
        assertEquals(DiagnosticPrivacy.OMITTED, filtered["data"])
        assertEquals("https://example.test/audio", filtered["uri"])
        assertEquals("example.test", filtered["host"])
        assertEquals("/api/v1/track", filtered["httpPath"])
        assertEquals(DiagnosticPrivacy.OMITTED, filtered["path"])
        assertEquals("12", filtered["ms"])
    }

    @Test
    fun `omits local file uris but keeps their scheme hidden`() {
        val filtered = DiagnosticPrivacy.filter(mapOf("uri" to "content://media/external/audio/1"))
        assertEquals(DiagnosticPrivacy.OMITTED, filtered["uri"])
    }

    @Test
    fun `writes numbers as json numbers and text as strings`() {
        val event = DiagnosticEvent(
            seq = 7,
            sessionId = "s",
            processInstance = "p",
            pid = 1,
            wallTimeMs = 1_700_000_000_000,
            uptimeMs = 1234,
            monotonicNs = 99,
            category = DiagnosticCategory.PERFORMANCE,
            name = "jank",
            severity = Severity.WARN,
            fields = mapOf("totalMs" to "42.50", "screen" to "Library", "flag" to "true"),
        )
        val json = JSONObject(DiagnosticJson.line(event))
        assertEquals(7, json.getLong("seq"))
        assertEquals("PERFORMANCE", json.getString("cat").uppercase())
        val fields = json.getJSONObject("f")
        assertEquals(42.5, fields.getDouble("totalMs"), 0.0001)
        assertEquals("Library", fields.getString("screen"))
        assertTrue(fields.getBoolean("flag"))
    }

    @Test
    fun `escapes control characters and quotes`() {
        val text = DiagnosticJson.quote("a\"b\nc\u0001")
        val parsed = JSONObject("{\"v\":$text}")
        assertEquals("a\"b\nc\u0001", parsed.getString("v"))
    }

    @Test
    fun `groups events into diagnostic files by kind`() {
        val jank = event("jank")
        val http = event("http", mapOf("code" to "503"))
        val memory = event("memory", mapOf("pssMb" to "120", "gcMs" to "10"))
        val monitorMemory = event("activity_memory", mapOf("gcs" to "1", "gcMs" to "4"))
        val collectorWithoutPss = event("memory", mapOf("gcCount" to "5", "gcMs" to "12", "threads" to "60"))
        val slowQuery = event("slow_query", mapOf("ms" to "40"))
        val image = event("image", mapOf("ms" to "30"))
        val homeScroll = event("home_scroll", mapOf("idx" to "1"))
        val crash = event("crash")
        val csv = CsvSpecs.all()
        val jsonl = JsonSpecs.all()
        assertTrue(csv.any { it.path == "performance/frame-timings.csv" && it.accepts(jank) })
        assertTrue(csv.any { it.path == "network/request-timings.csv" && it.accepts(http) })
        assertTrue(csv.any { it.path == "performance/cpu-memory-samples.csv" && it.accepts(memory) })
        assertTrue(csv.any { it.path == "performance/cpu-memory-samples.csv" && it.accepts(collectorWithoutPss) })
        assertTrue(csv.any { it.path == "performance/activity-memory-samples.csv" && it.accepts(monitorMemory) })
        assertFalse(csv.any { it.path == "performance/cpu-memory-samples.csv" && it.accepts(monitorMemory) })
        assertTrue(csv.any { it.path == "database/slow-queries.csv" && it.accepts(slowQuery) })
        assertTrue(csv.any { it.path == "performance/image-timings.csv" && it.accepts(image) })
        assertTrue(jsonl.any { it.path == "performance/home-events.jsonl" && it.accepts(homeScroll) })
        assertTrue(jsonl.any { it.path == "network/failures.jsonl" && it.accepts(http) })
        assertTrue(jsonl.any { it.path == "errors/exceptions.jsonl" && it.accepts(crash) })
        assertFalse(jsonl.any { it.path == "network/failures.jsonl" && it.accepts(memory) })
    }

    private fun event(name: String, fields: Map<String, String> = emptyMap()) = DiagnosticEvent(
        seq = 1,
        sessionId = "s",
        processInstance = "p",
        pid = 1,
        wallTimeMs = 1_700_000_000_000,
        uptimeMs = 1,
        monotonicNs = 1,
        category = DiagnosticCategory.SYSTEM,
        name = name,
        severity = Severity.INFO,
        fields = fields,
    )
}
