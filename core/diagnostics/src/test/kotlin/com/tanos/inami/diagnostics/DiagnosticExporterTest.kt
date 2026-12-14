package com.tanos.inami.diagnostics

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.zip.ZipFile

class DiagnosticExporterTest {

    @get:Rule
    val folder = TemporaryFolder()

    @Test
    fun `exports a verified archive with every implemented file`() {
        val sessionFiles = DiagnosticSessionFiles(folder.root)
        val meta = SessionMeta.new(1_700_000_000_000, 0).copy(
            processCount = 2,
            crashes = 1,
            interruptions = 1,
            lastInterruption = "Process ended without a clean stop",
        ).apply {
            processes += ProcessInstance("proc-a", 100, 1_700_000_000_000, 0, 1_700_000_100_000, 1_700_000_100_000, ProcessEnd.UNKNOWN)
            processes += ProcessInstance("proc-b", 200, 1_700_000_200_000, 0, 1_700_000_300_000)
            nextSeq = 20
        }
        val sessionDir = sessionFiles.sessionDir(meta.id)
        sessionFiles.writeMeta(meta.id, meta)
        File(sessionDir, "crashes").mkdirs()
        File(sessionDir, "crashes/crash-1700000300000.json").writeText(
            "{\"kind\":\"crash\",\"exceptionChain\":[{\"class\":\"java.lang.IllegalStateException\"}]}",
            StandardCharsets.UTF_8,
        )

        val store = DiagnosticStore(
            directory = sessionDir,
            compressClosedSegments = false,
        )
        store.start()
        store.enqueue(jank(seq = 1, totalMs = 48.0))
        store.enqueue(memory(seq = 2, pssMb = 180))
        store.enqueue(http(seq = 3, code = 200, ms = 120.0))
        store.enqueue(http(seq = 4, code = 500, ms = 900.0, error = "ServerError"))
        store.enqueue(battery(seq = 5, level = 72))
        store.enqueue(thermal(seq = 6))
        store.enqueue(underrun(seq = 7))
        store.enqueue(playbackState(seq = 8))
        store.enqueue(startupTask(seq = 9, name = "Settings warm-up", ms = 88.0))
        store.enqueue(anr(seq = 10, blockedMs = 5_400.0))
        store.enqueue(memory(seq = 11, pssMb = 240))
        store.enqueue(work(seq = 12))
        assertTrue(store.flushNow(3_000))
        store.close()

        val broken = File(sessionDir, "segments/seg-00999-1700000400000.jsonl")
        broken.writeText(DiagnosticJson.line(jank(seq = 13, totalMs = 55.0)) + "{\"seq\":14,broken", StandardCharsets.UTF_8)

        val exporter = DiagnosticExporter(environment())
        val report = exporter.export(sessionDir, sessionFiles.readMeta(meta.id)!!, collectionStats())

        assertTrue("archive failed verification", report.verified)
        assertTrue(report.bytes > 0)
        assertTrue(report.entries >= 15)

        ZipFile(File(report.file)).use { zip ->
            listOf(
                "manifest.json",
                "session-summary.json",
                "environment.json",
                "performance/frame-timings.csv",
                "performance/cpu-memory-samples.csv",
                "performance/startup-and-navigation.csv",
                "performance/main-thread-stalls.jsonl",
                "battery/battery-timeline.csv",
                "battery/thermal-timeline.csv",
                "battery/background-work.jsonl",
                "playback/playback-events.jsonl",
                "playback/buffering-and-underruns.csv",
                "playback/transitions.csv",
                "network/request-timings.csv",
                "network/failures.jsonl",
                "errors/exceptions.jsonl",
                "errors/anr-and-stall-events.jsonl",
                "errors/crashes.txt",
                "analysis/hotspots.json",
                "analysis/suspected-memory-leaks.json",
                "analysis/diagnostic-summary.md",
            ).forEach { path -> assertNotNull("missing $path", zip.getEntry(path)) }

            val manifest = zip.getInputStream(zip.getEntry("manifest.json")).reader(StandardCharsets.UTF_8)
                .use { JSONObject(it.readText()) }
            assertEquals(1, manifest.getJSONObject("counts").getInt("corruptLines"))
            assertTrue(manifest.getJSONObject("session").getBoolean("endedCleanly").not())
            assertEquals(meta.id, manifest.getJSONObject("session").getString("id"))

            val checksum = manifest.getJSONArray("files").let { files ->
                (0 until files.length()).map { files.getJSONObject(it) }
            }.first { it.getString("path") == "performance/frame-timings.csv" }
            val digest = MessageDigest.getInstance("SHA-256")
            zip.getInputStream(zip.getEntry("performance/frame-timings.csv")).use { input ->
                val buffer = ByteArray(8 * 1024)
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    digest.update(buffer, 0, read)
                }
            }
            assertEquals(checksum.getString("sha256"), digest.digest().toHex())

            val frameCsv = zip.getInputStream(zip.getEntry("performance/frame-timings.csv")).reader(StandardCharsets.UTF_8)
                .use { it.readText() }
            assertTrue(frameCsv.startsWith("seq,time,up_ms"))
            assertEquals(3, frameCsv.trim().lines().size)

            val crashText = zip.getInputStream(zip.getEntry("errors/crashes.txt")).reader(StandardCharsets.UTF_8)
                .use { it.readText() }
            assertTrue(crashText.contains("IllegalStateException"))

            val summary = zip.getInputStream(zip.getEntry("analysis/diagnostic-summary.md")).reader(StandardCharsets.UTF_8)
                .use { it.readText() }
            assertTrue(summary.contains("Suspected ANRs: 1"))
            assertTrue(summary.contains("Underruns: 1"))
        }
    }

    @Test
    fun `includes emergency records written outside the queue`() {
        val sessionFiles = DiagnosticSessionFiles(folder.root)
        val meta = SessionMeta.new(1_700_000_000_000, 0)
        val sessionDir = sessionFiles.sessionDir(meta.id)
        sessionFiles.writeMeta(meta.id, meta)

        val store = DiagnosticStore(directory = sessionDir, compressClosedSegments = false)
        store.start()
        store.writeEmergency(
            DiagnosticEvent(
                seq = 5,
                sessionId = meta.id,
                processInstance = "proc",
                pid = 9,
                wallTimeMs = 1_700_000_010_000,
                uptimeMs = 1,
                monotonicNs = 1,
                category = DiagnosticCategory.ERRORS,
                name = "crash",
                severity = Severity.CRITICAL,
                fields = mapOf("exception" to "java.lang.OutOfMemoryError"),
            ),
        )
        store.close()

        val report = DiagnosticExporter(environment()).export(sessionDir, meta, collectionStats())
        assertTrue(report.verified)
        ZipFile(File(report.file)).use { zip ->
            val exceptions = zip.getInputStream(zip.getEntry("errors/exceptions.jsonl")).reader(StandardCharsets.UTF_8)
                .use { it.readText() }
            assertTrue(exceptions.contains("OutOfMemoryError"))
        }
    }

    private fun environment() = ExportEnvironment(
        appVersion = "0.1.0",
        versionCode = 1,
        applicationId = "com.tanos.inami.full.profiled",
        buildType = "profiled",
        gitCommit = null,
        device = "test",
        manufacturer = "JUnit",
        model = "Test",
        androidRelease = "14",
        sdk = 34,
        abi = "arm64-v8a",
        totalRamMb = 8_000,
        verbosity = DiagnosticVerbosity.STANDARD,
        categories = DiagnosticCategory.ALL,
        sampling = "memory 20s, CPU 15s, battery/thermal 30s",
        budgetBytes = 256L * 1024 * 1024,
        segmentBytes = 6L * 1024 * 1024,
    )

    private fun collectionStats() = CollectionStats(
        droppedQueue = 2,
        emergencyRecords = 1,
        repairedSegments = 1,
        trimmedSegments = 0,
        queueCapacity = 4096,
        flushWindowMs = 1_500,
    )

    private fun event(
        seq: Long,
        name: String,
        category: DiagnosticCategory,
        fields: Map<String, String>,
        severity: Severity = Severity.INFO,
    ) = DiagnosticEvent(
        seq = seq,
        sessionId = "session",
        processInstance = "proc-b",
        pid = 200,
        wallTimeMs = 1_700_000_000_000 + seq * 1_000,
        uptimeMs = seq * 1_000,
        monotonicNs = seq * 1_000_000,
        category = category,
        name = name,
        severity = severity,
        fields = fields,
    )

    private fun jank(seq: Long, totalMs: Double) = event(
        seq, "jank", DiagnosticCategory.PERFORMANCE,
        mapOf("totalMs" to totalMs.toString(), "deadlineMs" to "8.33", "screen" to "Library"),
        if (totalMs > 32) Severity.WARN else Severity.INFO,
    )

    private fun memory(seq: Long, pssMb: Int) = event(
        seq, "memory", DiagnosticCategory.MEMORY,
        mapOf("heapUsedMb" to "120", "heapMaxMb" to "512", "pssMb" to pssMb.toString(), "gcMs" to (seq * 10).toString()),
    )

    private fun http(seq: Long, code: Int, ms: Double, error: String? = null) = event(
        seq, "http", DiagnosticCategory.NETWORK,
        buildMap {
            put("ms", ms.toString())
            put("code", code.toString())
            put("bytes", "2048")
            put("host", "api.example.test")
            put("path", "/v1/track")
            if (error != null) put("error", error)
        },
        if (code >= 400) Severity.WARN else Severity.INFO,
    )

    private fun battery(seq: Long, level: Int) = event(
        seq, "battery", DiagnosticCategory.BATTERY,
        mapOf("levelPct" to level.toString(), "status" to "discharging", "plugged" to "none", "temperatureC" to "31.5"),
    )

    private fun thermal(seq: Long) = event(
        seq, "thermal", DiagnosticCategory.BATTERY,
        mapOf("thermalStatus" to "light", "thermalLevel" to "1"),
    )

    private fun underrun(seq: Long) = event(
        seq, "audio_underrun", DiagnosticCategory.PLAYBACK,
        mapOf("player" to "main", "bufferMs" to "120", "sinceLastFeedMs" to "40"),
        Severity.WARN,
    )

    private fun playbackState(seq: Long) = event(
        seq, "playback_state", DiagnosticCategory.PLAYBACK,
        mapOf("player" to "main", "state" to "ready"),
    )

    private fun startupTask(seq: Long, name: String, ms: Double) = event(
        seq, "startup_task", DiagnosticCategory.PERFORMANCE,
        mapOf("name" to name, "ms" to ms.toString(), "outcome" to "ok"),
    )

    private fun anr(seq: Long, blockedMs: Double) = event(
        seq, "suspected_anr", DiagnosticCategory.ERRORS,
        mapOf("blockedMs" to blockedMs.toString(), "frame" to "Main.run:1"),
        Severity.ERROR,
    )

    private fun work(seq: Long) = event(
        seq, "work", DiagnosticCategory.WORK,
        mapOf("worker" to "LyricsIndexWorker", "state" to "FAILED"),
        Severity.WARN,
    )
}
