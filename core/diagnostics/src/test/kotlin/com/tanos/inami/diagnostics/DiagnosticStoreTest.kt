package com.tanos.inami.diagnostics

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.nio.charset.StandardCharsets

class DiagnosticStoreTest {

    @get:Rule
    val folder = TemporaryFolder()

    @Test
    fun `writes every queued record and flushes before close`() {
        val root = folder.newFolder("session")
        val store = DiagnosticStore(root, compressClosedSegments = false)
        store.start()
        repeat(200) { index -> store.enqueue(line(index.toLong())) }
        assertTrue(store.flushNow(60_000))
        store.close(60_000)

        val lines = readAllLines(root)
        assertEquals(200, lines.size)
        lines.forEach { JSONObject(it) }
    }

    @Test
    fun `rotates segments and keeps every record complete`() {
        val root = folder.newFolder("rotate")
        val store = DiagnosticStore(root, maxSegmentBytes = 400, compressClosedSegments = false)
        store.start()
        repeat(60) { index -> store.enqueue(line(index.toLong(), padding = "x".repeat(40))) }
        store.close(60_000)

        val files = File(root, "segments").listFiles().orEmpty().filter { it.isFile }
        assertTrue("expected several segments, got ${files.size}", files.size >= 2)
        assertEquals(60, readAllLines(root).size)
    }

    @Test
    fun `repairs a truncated tail and keeps complete records`() {
        val root = folder.newFolder("truncated")
        val segments = File(root, "segments").apply { mkdirs() }
        val file = File(segments, "seg-00001-1700000000000.jsonl")
        file.writeText(
            line(1).trimEnd('\n') + "\n" + line(2).trimEnd('\n') + "\n" + "{\"seq\":3,\"truncated\":",
            StandardCharsets.UTF_8,
        )

        val store = DiagnosticStore(root, compressClosedSegments = false)
        store.start()
        store.close(60_000)

        assertEquals(1, store.repairedSegments)
        val repaired = file.readText(StandardCharsets.UTF_8)
        assertTrue(repaired.endsWith("\n"))
        assertEquals(2, repaired.trim().lines().size)
        repaired.trim().lines().forEach { JSONObject(it) }
    }

    @Test
    fun `compresses closed segments and keeps them readable`() {
        val root = folder.newFolder("compressed")
        val store = DiagnosticStore(root, maxSegmentBytes = 300, compressClosedSegments = true)
        store.start()
        repeat(40) { index -> store.enqueue(line(index.toLong(), padding = "y".repeat(30))) }
        store.close(60_000)

        val files = File(root, "segments").listFiles().orEmpty().filter { it.isFile }
        assertTrue(files.any { it.name.endsWith(".gz") })
        assertEquals(40, readAllLines(root).size)
    }

    @Test
    fun `enqueue after close is refused instead of lost silently`() {
        val root = folder.newFolder("closed")
        val store = DiagnosticStore(root, compressClosedSegments = false)
        store.start()
        store.close(60_000)
        assertTrue(!store.enqueue(line(1)))
    }

    @Test
    fun `reads the last sequence and wall time left on disk`() {
        val root = folder.newFolder("tail")
        val store = DiagnosticStore(root, compressClosedSegments = false)
        store.start()
        store.enqueue(line(1))
        store.enqueue(line(2))
        store.close(60_000)

        assertEquals(2, store.lastSequenceOnDisk())
        assertEquals(1_700_000_000_002, store.lastWallOnDisk())
    }

    @Test
    fun `skips an empty newest segment when reading the tail`() {
        val root = folder.newFolder("empty-tail")
        val segments = File(root, "segments").apply { mkdirs() }
        File(segments, "seg-00001-1700000000000.jsonl").writeText(line(1), StandardCharsets.UTF_8)
        File(segments, "seg-00002-1700000005000.jsonl").writeText("", StandardCharsets.UTF_8)
        val store = DiagnosticStore(root, compressClosedSegments = false)
        store.start()

        assertEquals(1, store.lastSequenceOnDisk())
        assertEquals(1_700_000_000_001, store.lastWallOnDisk())
        store.close(60_000)
    }

    @Test
    fun `reads the tail of compressed segments`() {
        val root = folder.newFolder("gz-tail")
        val store = DiagnosticStore(root, maxSegmentBytes = 300, compressClosedSegments = true)
        store.start()
        repeat(40) { index -> store.enqueue(line(index.toLong() + 1, padding = "z".repeat(30))) }
        store.close(60_000)
        val files = File(root, "segments").listFiles().orEmpty().filter { it.isFile }
        assertTrue(files.isNotEmpty() && files.all { it.name.endsWith(".gz") })

        val reopened = DiagnosticStore(root, compressClosedSegments = true)
        reopened.start()
        assertEquals(40, reopened.lastSequenceOnDisk())
        assertEquals(1_700_000_000_040, reopened.lastWallOnDisk())
        reopened.close()
    }

    private fun line(seq: Long, padding: String = ""): String = DiagnosticEvent(
        seq = seq,
        sessionId = "session",
        processInstance = "process",
        pid = 1,
        wallTimeMs = 1_700_000_000_000 + seq,
        uptimeMs = seq,
        monotonicNs = seq,
        category = DiagnosticCategory.PERFORMANCE,
        name = "frames",
        severity = Severity.INFO,
        fields = mapOf("n" to "60", "padding" to padding),
    ).let(DiagnosticJson::line)

    private fun readAllLines(root: File): List<String> = File(root, "segments").listFiles().orEmpty()
        .filter { it.isFile }
        .sortedBy { it.name }
        .flatMap { file ->
            val stream = if (file.name.endsWith(".gz")) {
                java.util.zip.GZIPInputStream(file.inputStream())
            } else {
                file.inputStream()
            }
            stream.bufferedReader(StandardCharsets.UTF_8).use { reader ->
                reader.lineSequence().filter { it.isNotBlank() }.toList()
            }
        }
}
