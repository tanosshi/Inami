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
            processes += ProcessInstance(
                "proc-b", 200, 1_700_000_200_000, 0, 1_700_000_300_000,
                appVersion = "0.1.0", versionCode = 1, installedAtMs = 1_700_000_000_000,
            )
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
                "performance/activity-memory-samples.csv",
                "performance/image-timings.csv",
                "performance/library-scans.csv",
                "performance/startup-and-navigation.csv",
                "performance/main-thread-stalls.jsonl",
                "database/slow-queries.csv",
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
                "analysis/network-breakdown.json",
                "analysis/suspected-memory-leaks.json",
                "analysis/diagnostic-summary.md",
                "analysis/file-schema.md",
            ).forEach { path -> assertNotNull("missing $path", zip.getEntry(path)) }

            val manifest = zip.getInputStream(zip.getEntry("manifest.json")).reader(StandardCharsets.UTF_8)
                .use { JSONObject(it.readText()) }
            assertEquals(1, manifest.getJSONObject("counts").getInt("corruptLines"))
            assertTrue(manifest.getJSONObject("session").getBoolean("endedCleanly").not())
            assertEquals(meta.id, manifest.getJSONObject("session").getString("id"))
            val sessionBuilds = manifest.getJSONObject("session").getJSONArray("builds")
            assertEquals(1, sessionBuilds.length())
            assertEquals("0.1.0", sessionBuilds.getJSONObject(0).getString("appVersion"))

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
    fun `short post-warm-up window does not claim a steady leak rate`() {
        val sessionFiles = DiagnosticSessionFiles(folder.root)
        val meta = SessionMeta.new(1_700_000_000_000, 0)
        val sessionDir = sessionFiles.sessionDir(meta.id)
        sessionFiles.writeMeta(meta.id, meta)
        val store = DiagnosticStore(directory = sessionDir, compressClosedSegments = false)
        store.start()
        val base = 1_700_000_000_000
        fun sample(seq: Long, process: String, wall: Long, pss: Int) = event(
            seq, "memory", DiagnosticCategory.MEMORY,
            mapOf("pssMb" to pss.toString(), "heapUsedMb" to "80", "heapMaxMb" to "256", "nativeHeapMb" to "50", "gcMs" to (seq * 10).toString()),
        ).copy(processInstance = process, wallTimeMs = base + wall)
        store.enqueue(sample(1, "short", 0, 400))
        store.enqueue(sample(2, "short", 60_000, 300))
        store.enqueue(sample(3, "short", 251_000, 600))
        store.enqueue(sample(4, "long", 0, 400))
        store.enqueue(sample(5, "long", 60_000, 300))
        store.enqueue(sample(6, "long", 420_000, 620))
        store.close()

        val report = DiagnosticExporter(environment()).export(sessionDir, sessionFiles.readMeta(meta.id)!!, collectionStats())
        assertTrue(report.verified)
        ZipFile(File(report.file)).use { zip ->
            val leaks = JSONObject(
                zip.getInputStream(zip.getEntry("analysis/suspected-memory-leaks.json")).reader(StandardCharsets.UTF_8).use { it.readText() },
            ).getJSONArray("processes").let { array ->
                (0 until array.length()).associate { array.getJSONObject(it).getString("process") to array.getJSONObject(it) }
            }
            val short = leaks.getValue("short")
            val long = leaks.getValue("long")
            assertEquals(300, short.getInt("steadyGrowthMb"))
            assertTrue(!short.getJSONArray("reasons").toString().contains("PSS grew"))
            assertTrue(short.getString("confidence") == "insufficient")
            assertTrue(long.getJSONArray("reasons").toString().contains("PSS grew"))
            assertTrue(long.getString("confidence") == "low")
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

    @Test
    fun `analysis separates monitor memory, counts failures once and ignores out-of-order records`() {
        val sessionFiles = DiagnosticSessionFiles(folder.root)
        val meta = SessionMeta.new(1_700_000_000_000, 0)
        val sessionDir = sessionFiles.sessionDir(meta.id)
        sessionFiles.writeMeta(meta.id, meta)
        val store = DiagnosticStore(directory = sessionDir, compressClosedSegments = false)
        store.start()
        fun sample(seq: Long, pss: Int, heap: Int, native: Int, threads: Int, gc: Long) = event(
            seq, "memory", DiagnosticCategory.MEMORY,
            mapOf(
                "heapUsedMb" to heap.toString(), "heapMaxMb" to "256", "pssMb" to pss.toString(),
                "nativeHeapMb" to native.toString(), "threads" to threads.toString(),
                "gcMs" to gc.toString(), "gcCount" to (seq * 10).toString(),
            ),
        )
        store.enqueue(sample(seq = 1, pss = 100, heap = 50, native = 40, threads = 80, gc = 1_000))
        store.enqueue(event(2, "first_draw", DiagnosticCategory.PERFORMANCE, mapOf("totalMs" to "55.0", "screen" to "Player")))
        store.enqueue(
            event(3, "media_load_error", DiagnosticCategory.PLAYBACK, mapOf("ms" to "200", "error" to "UnrecognizedInputFormatException"), Severity.ERROR),
        )
        store.enqueue(
            event(5, "memory", DiagnosticCategory.MEMORY, mapOf("heapUsedMb" to "70", "gcMs" to "5", "gcs" to "1", "threads" to "99")),
        )
        store.enqueue(sample(seq = 4, pss = 200, heap = 60, native = 120, threads = 150, gc = 1_600))
        store.enqueue(http(seq = 6, code = 206, ms = 60_000.0))
        store.enqueue(
            event(7, "image", DiagnosticCategory.PERFORMANCE, mapOf("ms" to "45.5", "fetchMs" to "30", "decodeMs" to "10", "source" to "NETWORK", "size" to "512x512", "bytes" to "40000", "loader" to "app")),
        )
        store.enqueue(
            event(8, "slow_query", DiagnosticCategory.DATABASE, mapOf("ms" to "32.5", "rows" to "4", "thread" to "DefaultDispatcher-worker-1", "sql" to "SELECT * FROM songs WHERE id = ?"), Severity.WARN),
        )
        store.enqueue(event(9, "home_scroll", DiagnosticCategory.SYSTEM, mapOf("homeTag" to "home#1", "idx" to "2", "off" to "40", "scrolling" to "true")))
        store.enqueue(event(10, "first_frame", DiagnosticCategory.PERFORMANCE, mapOf("sinceProcessStartMs" to "900")))
        store.close()

        val report = DiagnosticExporter(environment()).export(sessionDir, sessionFiles.readMeta(meta.id)!!, collectionStats())
        assertTrue(report.verified)
        ZipFile(File(report.file)).use { zip ->
            fun text(path: String) = zip.getInputStream(zip.getEntry(path)).reader(StandardCharsets.UTF_8).use { it.readText() }
            val summary = JSONObject(text("session-summary.json"))
            val counts = summary.getJSONObject("counts")
            assertEquals(0, counts.getInt("sequenceGaps"))
            assertEquals(0, counts.getInt("duplicateRecords"))
            assertEquals(1, summary.getJSONObject("playback").getInt("loadFailures"))
            val startup = summary.getJSONObject("startup").getJSONArray("slowestTasks").toString()
            assertTrue(startup.contains("first_draw (Player)"))
            assertTrue(startup.contains("first_frame"))
            val memory = summary.getJSONObject("memory").getJSONArray("processes").getJSONObject(0)
            assertEquals(2, memory.getInt("samples"))
            assertEquals(100, memory.getInt("growthMb"))
            assertEquals(200, memory.getInt("peakPssMb"))
            assertEquals(80, memory.getInt("nativeGrowthMb"))
            assertEquals(120, memory.getInt("peakNativeMb"))
            assertEquals(150, memory.getInt("peakThreads"))
            assertEquals(600, memory.getInt("gcMsDelta"))
            assertTrue(text("performance/image-timings.csv").contains("512x512"))
            assertTrue(text("database/slow-queries.csv").contains("SELECT * FROM songs WHERE id = ?"))
            assertTrue(text("performance/home-events.jsonl").contains("home_scroll"))
            assertTrue(text("performance/activity-memory-samples.csv").contains("99"))
            assertEquals(2, text("performance/cpu-memory-samples.csv").trim().lines().size - 1)
            val network = summary.getJSONObject("network")
            assertEquals(1, network.getInt("streamingResponses"))
            assertEquals(0.0, network.getDouble("maxNonStreamingMs"), 0.001)
            assertEquals(0.0, network.getDouble("totalMs"), 0.001)
            assertEquals(0.0, network.getDouble("maxMs"), 0.001)
            val manifest = JSONObject(text("manifest.json"))
            assertEquals(0, manifest.getJSONObject("counts").getInt("sequenceGaps"))
            val leaks = JSONObject(text("analysis/suspected-memory-leaks.json")).getJSONArray("processes").getJSONObject(0)
            assertEquals(600, leaks.getInt("gcMsDelta"))
            assertEquals(200, leaks.getInt("peakPssMb"))
            assertEquals(120, leaks.getInt("peakNativeMb"))
            assertEquals(0, leaks.getInt("steadyGrowthMb"))
            assertEquals(0.0, leaks.getDouble("steadyGrowthMbPerHour"), 0.001)
            assertTrue(!leaks.getJSONArray("reasons").toString().contains("PSS grew"))
            assertTrue(text("analysis/diagnostic-summary.md").contains("Streaming range reads"))
        }
    }

    @Test
    fun `network breakdown reports origins hosts external transports and excess load`() {
        val sessionFiles = DiagnosticSessionFiles(folder.root)
        val meta = SessionMeta.new(1_700_000_000_000, 0)
        val sessionDir = sessionFiles.sessionDir(meta.id)
        sessionFiles.writeMeta(meta.id, meta)
        val store = DiagnosticStore(directory = sessionDir, compressClosedSegments = false)
        store.start()
        fun httpEvent(seq: Long, fields: Map<String, String>, severity: Severity = Severity.INFO) =
            event(seq, "http", DiagnosticCategory.NETWORK, fields, severity)
        store.enqueue(
            httpEvent(
                1,
                mapOf(
                    "ms" to "120.0", "ttfbMs" to "80.0", "connectMs" to "20.0", "dnsMs" to "5.0", "tlsMs" to "10.0",
                    "requestMs" to "2.0", "code" to "200", "bytes" to "2048", "sentBytes" to "0", "exchanges" to "1",
                    "protocol" to "h2", "cache" to "0", "method" to "GET", "host" to "api.example.test",
                    "httpPath" to "/v1/track", "origin" to "LyricsFetcher.fetch:77", "module" to "data.metadata",
                    "transport" to "okhttp", "screenStart" to "Library", "screen" to "Library",
                ),
            ),
        )
        store.enqueue(
            httpEvent(
                2,
                mapOf(
                    "ms" to "0.0", "code" to "0", "bytes" to "0", "exchanges" to "1", "method" to "GET",
                    "host" to "ws.audioscrobbler.com", "httpPath" to "/2.0/", "origin" to "LastFmRepositoryImpl.load:50",
                    "module" to "data.impl", "transport" to "okhttp", "screenStart" to "Home", "screen" to "Home",
                    "error" to "ProviderCircuitOpenException: ws.audioscrobbler.com is cooling down",
                ),
                Severity.WARN,
            ),
        )
        store.enqueue(
            httpEvent(
                3,
                mapOf(
                    "ms" to "-", "code" to "0", "bytes" to "0", "exchanges" to "1", "method" to "GET",
                    "host" to "www.last.fm", "httpPath" to "/user/test/shoutbox", "origin" to "shoutbox_webview",
                    "module" to "provider.scrapers", "transport" to "webview", "main" to "1", "screenStart" to "Artist",
                ),
            ),
        )
        store.enqueue(
            httpEvent(
                4,
                mapOf(
                    "ms" to "850", "code" to "0", "bytes" to "0", "exchanges" to "0", "method" to "GET",
                    "host" to "music.youtube.com", "httpPath" to "", "origin" to "RealYtDlpEngine.getInfo",
                    "module" to "provider.youtube", "transport" to "ytdlp", "operation" to "getInfo", "outcome" to "ok",
                    "screenStart" to "Library",
                ),
            ),
        )
        (5L..14L).forEach { seq ->
            store.enqueue(
                httpEvent(
                    seq,
                    mapOf(
                        "ms" to "50.0", "code" to "200", "bytes" to "1024", "exchanges" to "1", "method" to "GET",
                        "host" to "api.example.test", "httpPath" to "/v1/home", "origin" to "HomeRepository.load:88",
                        "module" to "data.impl", "transport" to "okhttp", "screenStart" to "Home",
                    ),
                ),
            )
        }
        store.enqueue(
            event(
                15, "http_ws", DiagnosticCategory.NETWORK,
                mapOf(
                    "state" to "failed", "code" to "0", "method" to "GET", "host" to "192.168.1.5",
                    "httpPath" to "/api/v1/events", "transport" to "okhttp",
                    "origin" to "OkHttpRemoteTransport.openEvents", "module" to "remote.okhttp", "error" to "IOException",
                ),
                Severity.WARN,
            ),
        )
        assertTrue(store.flushNow(3_000))
        store.close()

        val report = DiagnosticExporter(environment()).export(sessionDir, sessionFiles.readMeta(meta.id)!!, collectionStats())
        assertTrue(report.verified)
        ZipFile(File(report.file)).use { zip ->
            fun text(path: String) = zip.getInputStream(zip.getEntry(path)).reader(StandardCharsets.UTF_8).use { it.readText() }
            val csv = text("network/request-timings.csv")
            assertTrue(
                csv.startsWith(
                    "seq,time,ms,ttfb_ms,connect_ms,code,bytes,method,host,path,error,origin,module,transport," +
                        "screen_start,protocol,dns_ms,tls_ms,request_ms,sent_bytes,exchanges,cache,main,operation,outcome",
                ),
            )
            assertTrue(csv.contains("LyricsFetcher.fetch:77"))
            assertTrue(csv.contains("/v1/track"))
            assertTrue(csv.contains("shoutbox_webview"))
            assertTrue(csv.contains("RealYtDlpEngine.getInfo"))
            assertTrue(csv.contains(",getInfo,ok"))

            val summary = JSONObject(text("session-summary.json"))
            val network = summary.getJSONObject("network")
            assertEquals(14, network.getInt("requests"))
            assertEquals(1, network.getInt("failures"))
            assertEquals(1, network.getInt("circuitOpenRejections"))
            assertEquals(1, network.getInt("webSocketEvents"))
            assertEquals(1, network.getInt("webSocketFailures"))
            val byTransport = network.getJSONObject("byTransport")
            assertEquals(12, byTransport.getInt("okhttp"))
            assertEquals(1, byTransport.getInt("webview"))
            assertEquals(1, byTransport.getInt("ytdlp"))

            val breakdown = JSONObject(text("analysis/network-breakdown.json"))
            assertEquals(2, breakdown.getInt("schemaVersion"))
            assertEquals(5, breakdown.getJSONObject("totals").getInt("originGroups"))
            assertEquals(4, breakdown.getJSONObject("totals").getInt("hostGroups"))
            assertEquals(1, breakdown.getJSONObject("totals").getInt("webSocketEvents"))
            assertEquals(1, breakdown.getJSONObject("totals").getInt("webSocketFailures"))
            val origins = breakdown.getJSONArray("origins").let { array ->
                (0 until array.length()).map { array.getJSONObject(it) }.associateBy { it.getString("origin") }
            }
            val home = origins.getValue("HomeRepository.load:88")
            assertEquals(10, home.getInt("requests"))
            assertEquals(10, home.getInt("nonStreamingRequests"))
            assertEquals(50.0, home.getDouble("averageMs"), 0.001)
            assertEquals(50.0, home.getDouble("maxMs"), 0.001)
            assertEquals(120.0, origins.getValue("LyricsFetcher.fetch:77").getDouble("averageMs"), 0.001)
            assertEquals("provider.youtube", origins.getValue("RealYtDlpEngine.getInfo").getString("module"))
            val hosts = breakdown.getJSONArray("hosts").let { array ->
                (0 until array.length()).map { array.getJSONObject(it) }.associateBy { it.getString("host") }
            }
            val lastFm = hosts.getValue("ws.audioscrobbler.com")
            assertEquals(1, lastFm.getInt("circuitOpen"))
            assertEquals(1, lastFm.getJSONObject("statusCounts").getInt("circuit_open"))
            assertEquals(1, hosts.getValue("www.last.fm").getJSONObject("statusCounts").getInt("unknown"))
            val excess = breakdown.getJSONObject("excessLoad")
            assertEquals(1, excess.getInt("circuitOpenGroupsTotal"))
            assertEquals(1, excess.getInt("repeatedCallsTotal"))
            assertEquals(1, excess.getInt("highRateOriginsTotal"))
            assertEquals(1, excess.getJSONArray("circuitOpen").length())
            assertEquals("LastFmRepositoryImpl.load:50", excess.getJSONArray("circuitOpen").getJSONObject(0).getString("origin"))
            val repeated = excess.getJSONArray("repeatedCalls")
            assertEquals(1, repeated.length())
            assertEquals("/v1/home", repeated.getJSONObject(0).getString("path"))
            assertEquals(10, repeated.getJSONObject(0).getInt("maxInWindow"))
            val highRate = excess.getJSONArray("highRateOrigins")
            assertEquals(1, highRate.length())
            assertEquals("HomeRepository.load:88", highRate.getJSONObject(0).getString("origin"))
            assertEquals(10, highRate.getJSONObject(0).getInt("maxPerMinute"))

            val failures = text("network/failures.jsonl")
            assertTrue(failures.contains("ProviderCircuitOpenException"))
            assertTrue(failures.contains("LastFmRepositoryImpl.load:50"))
            assertTrue(failures.contains("http_ws"))
            assertTrue(!failures.contains("HomeRepository.load:88"))
            val websockets = text("network/websockets.jsonl")
            assertTrue(websockets.contains("OkHttpRemoteTransport.openEvents"))
            assertTrue(websockets.contains("/api/v1/events"))

            val httpHotspot = JSONObject(text("analysis/hotspots.json")).getJSONArray("operations").let { array ->
                (0 until array.length()).map { array.getJSONObject(it) }.first { it.getString("name") == "http" }
            }
            assertEquals(12, httpHotspot.getInt("count"))
            assertEquals(620.0, httpHotspot.getDouble("totalMs"), 0.01)

            val summaryMd = text("analysis/diagnostic-summary.md")
            assertTrue(summaryMd.contains("### Network by origin"))
            assertTrue(summaryMd.contains("LyricsFetcher.fetch:77"))
            assertTrue(summaryMd.contains("### Network by host"))
            assertTrue(summaryMd.contains("### Possible excess load"))
            assertTrue(summaryMd.contains("rejected by an open circuit"))
            assertTrue(summaryMd.contains("repeated 10 times in 60 s"))
            assertTrue(summaryMd.contains("WebSocket events: 1, failures: 1"))
        }
    }

    @Test
    fun `network breakdown keeps every origin and host and states table limits`() {
        val sessionFiles = DiagnosticSessionFiles(folder.root)
        val meta = SessionMeta.new(1_700_000_000_000, 0)
        val sessionDir = sessionFiles.sessionDir(meta.id)
        sessionFiles.writeMeta(meta.id, meta)
        val store = DiagnosticStore(directory = sessionDir, compressClosedSegments = false)
        store.start()
        (1L..55L).forEach { seq ->
            store.enqueue(
                event(
                    seq, "http", DiagnosticCategory.NETWORK,
                    mapOf(
                        "ms" to "10.0", "code" to "200", "bytes" to "100", "method" to "GET",
                        "host" to "host$seq.example.test", "httpPath" to "/p$seq",
                        "origin" to "Origin$seq.load:1", "module" to "data.test",
                        "transport" to "okhttp", "screenStart" to "Home",
                    ),
                ),
            )
        }
        assertTrue(store.flushNow(3_000))
        store.close()

        val report = DiagnosticExporter(environment()).export(sessionDir, sessionFiles.readMeta(meta.id)!!, collectionStats())
        assertTrue(report.verified)
        ZipFile(File(report.file)).use { zip ->
            fun text(path: String) = zip.getInputStream(zip.getEntry(path)).reader(StandardCharsets.UTF_8).use { it.readText() }
            val breakdown = JSONObject(text("analysis/network-breakdown.json"))
            val origins = breakdown.getJSONArray("origins").let { array ->
                (0 until array.length()).map { array.getJSONObject(it) }
            }
            val hosts = breakdown.getJSONArray("hosts").let { array ->
                (0 until array.length()).map { array.getJSONObject(it) }
            }
            assertEquals(55, origins.size)
            assertEquals(55, hosts.size)
            assertEquals(55, origins.sumOf { it.getInt("requests") })
            assertEquals(55, hosts.sumOf { it.getInt("requests") })
            assertEquals(55, breakdown.getJSONObject("totals").getInt("originGroups"))
            assertEquals(55, breakdown.getJSONObject("totals").getInt("hostGroups"))
            val summaryMd = text("analysis/diagnostic-summary.md")
            assertTrue(summaryMd.contains("Showing top 8 of 55 origins"))
            assertTrue(summaryMd.contains("Showing top 8 of 55 hosts"))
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
