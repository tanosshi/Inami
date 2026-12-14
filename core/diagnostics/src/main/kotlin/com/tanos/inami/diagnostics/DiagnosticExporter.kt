package com.tanos.inami.diagnostics

import org.json.JSONObject
import java.io.BufferedOutputStream
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.GZIPInputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

data class ExportEnvironment(
    val appVersion: String,
    val versionCode: Long,
    val applicationId: String,
    val buildType: String,
    val gitCommit: String?,
    val device: String,
    val manufacturer: String,
    val model: String,
    val androidRelease: String,
    val sdk: Int,
    val abi: String,
    val totalRamMb: Long,
    val verbosity: DiagnosticVerbosity,
    val categories: Set<DiagnosticCategory>,
    val sampling: String,
    val budgetBytes: Long,
    val segmentBytes: Long,
    val collectorVersion: String = "1.0",
)

data class CollectionStats(
    val droppedQueue: Long,
    val emergencyRecords: Long,
    val repairedSegments: Int,
    val trimmedSegments: Int,
    val queueCapacity: Int,
    val flushWindowMs: Long,
    val collectorBytes: Long = 0,
)

internal data class ExportedFile(val bytes: Long, val sha256: String, val rows: Long)

class DiagnosticExporter(private val environment: ExportEnvironment) {

    private var corruptLines = 0

    fun export(
        sessionDir: File,
        session: SessionMeta,
        stats: CollectionStats,
        onStage: (String) -> Unit = {},
    ): ExportReport {
        val startedNs = System.nanoTime()
        val staging = File(sessionDir, STAGING).apply { deleteRecursively(); mkdirs() }
        // Segments can rotate or compress while an hours-long session keeps writing. Copy the current
        // bytes first so the archive is a consistent point-in-time view, never a half-written record.
        val snapshot = File(sessionDir, SNAPSHOT).apply { deleteRecursively(); mkdirs() }
        copyEvidence(sessionDir, snapshot)
        val aggregates = Aggregates()
        val csvSpecs = CsvSpecs.all()
        val jsonSpecs = JsonSpecs.all()
        val csvWriters = csvSpecs.associateWith { CsvWriter(File(staging, it.path), it.headers) }
        val jsonWriters = jsonSpecs.associateWith { JsonlWriter(File(staging, it.path)) }

        onStage("Reading segments")
        corruptLines = 0
        var eventCount = 0L
        var firstWall = Long.MAX_VALUE
        var lastWall = 0L
        var lastSeq = -1L
        var sequenceGaps = 0
        var duplicates = 0

        readEvents(snapshot).forEach { event ->
            eventCount++
            if (event.wallTimeMs < firstWall) firstWall = event.wallTimeMs
            if (event.wallTimeMs > lastWall) lastWall = event.wallTimeMs
            if (lastSeq >= 0) {
                if (event.seq == lastSeq) duplicates++
                if (event.seq > lastSeq + 1) sequenceGaps += (event.seq - lastSeq - 1).toInt().coerceAtMost(1_000_000)
            }
            lastSeq = event.seq
            aggregates.accept(event)
            for (spec in csvSpecs) {
                if (spec.accepts(event)) csvWriters.getValue(spec).row(spec.row(event))
            }
            for (spec in jsonSpecs) {
                if (spec.accepts(event)) jsonWriters.getValue(spec).line(DiagnosticJson.line(event))
            }
        }
        csvWriters.values.forEach(CsvWriter::close)
        jsonWriters.values.forEach(JsonlWriter::close)
        val readCorruptLines = corruptLines

        onStage("Copying forensic windows")
        File(snapshot, "forensics").listFiles().orEmpty().filter { it.isFile && it.length() > 0 }.forEach { file ->
            val target = File(staging, "analysis/forensic-windows/${file.name}")
            target.parentFile?.mkdirs()
            runCatching { file.copyTo(target, overwrite = true) }
        }

        onStage("Writing crash evidence")
        val crashText = File(staging, "errors/crashes.txt").apply { parentFile?.mkdirs() }
        val crashFiles = File(snapshot, "crashes").listFiles().orEmpty()
            .filter { it.isFile && it.name.endsWith(".json") || it.isFile && it.name.endsWith(".txt") }
            .sortedBy { it.name }
        crashText.writeText(buildCrashText(crashFiles), StandardCharsets.UTF_8)

        onStage("Building analysis")
        val sessionSummary = DiagnosticAnalysis.sessionSummary(
            session = session,
            environment = environment,
            stats = stats,
            aggregates = aggregates,
            eventCount = eventCount,
            firstWall = if (firstWall == Long.MAX_VALUE) session.startedWallMs else firstWall,
            lastWall = lastWall,
            corruptLines = readCorruptLines,
            sequenceGaps = sequenceGaps,
            duplicates = duplicates,
            crashFiles = crashFiles.size,
        )
        val environmentJson = DiagnosticAnalysis.environmentJson(environment, session)
        val hotspots = DiagnosticAnalysis.hotspots(aggregates)
        val leaks = DiagnosticAnalysis.suspectedLeaks(aggregates)
        val summaryMd = DiagnosticAnalysis.summaryMarkdown(
            session = session,
            environment = environment,
            stats = stats,
            aggregates = aggregates,
            eventCount = eventCount,
            corruptLines = readCorruptLines,
            sequenceGaps = sequenceGaps,
            dropped = stats.droppedQueue,
        )
        writeText(staging, "session-summary.json", sessionSummary)
        writeText(staging, "environment.json", environmentJson)
        writeText(staging, "analysis/hotspots.json", hotspots)
        writeText(staging, "analysis/suspected-memory-leaks.json", leaks)
        writeText(staging, "analysis/diagnostic-summary.md", summaryMd)
        writeText(staging, "analysis/file-schema.md", fileSchema())

        onStage("Writing archive")
        val exportDir = File(sessionDir, EXPORTS).apply { mkdirs() }
        val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
        val output = File(exportDir, "Inami-Diagnostics-$stamp.zip")
        val files = LinkedHashMap<String, ExportedFile>()

        ZipOutputStream(BufferedOutputStream(FileOutputStream(output), 64 * 1024)).use { zip ->
            val ordered = staging.walkTopDown()
                .filter { it.isFile && it.length() > 0 }
                .sortedBy { it.relativeTo(staging).invariantSeparatorsPath }
                .toList()
            for (file in ordered) {
                val path = file.relativeTo(staging).invariantSeparatorsPath
                files[path] = addEntry(zip, path, file)
            }
            val manifest = DiagnosticAnalysis.manifest(
                session = session,
                environment = environment,
                stats = stats,
                eventCount = eventCount,
                corruptLines = readCorruptLines,
                sequenceGaps = sequenceGaps,
                duplicates = duplicates,
                files = files,
                crashFiles = crashFiles.size,
                firstWall = if (firstWall == Long.MAX_VALUE) session.startedWallMs else firstWall,
                lastWall = lastWall,
            )
            addEntry(zip, MANIFEST, manifest)
        }

        onStage("Verifying archive")
        val verified = verify(output, files)
        exportDir.listFiles().orEmpty()
            .filter { it.isFile && it.name.endsWith(".zip") }
            .sortedBy { it.name }
            .dropLast(KEEP_EXPORTS)
            .forEach { it.delete() }
        staging.deleteRecursively()
        snapshot.deleteRecursively()
        val rows = files.values.sumOf { it.rows }
        return ExportReport(
            file = output.absolutePath,
            bytes = output.length(),
            entries = files.size + 1,
            tookMs = (System.nanoTime() - startedNs) / 1_000_000,
            verified = verified,
            rows = rows,
        )
    }

    private fun copyEvidence(sessionDir: File, target: File) {
        listOf("segments", "emergency", "crashes", "forensics").forEach { folder ->
            val source = File(sessionDir, folder)
            val destination = File(target, folder).apply { mkdirs() }
            source.listFiles().orEmpty().filter { it.isFile }.forEach { file ->
                val length = runCatching { file.length() }.getOrDefault(0)
                if (length <= 0) return@forEach
                runCatching {
                    file.inputStream().use { input ->
                        FileOutputStream(File(destination, file.name)).use { output ->
                            val buffer = ByteArray(64 * 1024)
                            var remaining = length
                            while (remaining > 0) {
                                val read = input.read(buffer, 0, minOf(buffer.size.toLong(), remaining).toInt())
                                if (read < 0) break
                                output.write(buffer, 0, read)
                                remaining -= read
                            }
                        }
                    }
                }
            }
        }
    }

    private fun readEvents(sessionDir: File): Sequence<DiagnosticEvent> = sequence {
        val segments = File(sessionDir, "segments").listFiles().orEmpty()
            .filter { it.isFile && (it.name.endsWith(".jsonl") || it.name.endsWith(".jsonl.gz")) }
            .sortedBy { it.name }
        for (file in segments) {
            val stream = openSegment(file) ?: continue
            stream.use { input ->
                val reader = BufferedReader(InputStreamReader(input, StandardCharsets.UTF_8), 64 * 1024)
                var line = reader.readLine()
                while (line != null) {
                    val event = parseLine(line)
                    if (event == null) {
                        if (line.isNotBlank()) corruptLines++
                    } else {
                        yield(event)
                    }
                    line = reader.readLine()
                }
            }
        }
        val emergency = File(sessionDir, "emergency").listFiles().orEmpty()
            .filter { it.isFile && it.name.endsWith(".jsonl") }
            .sortedBy { it.name }
        for (file in emergency) {
            runCatching {
                file.bufferedReader(StandardCharsets.UTF_8).use { reader ->
                    reader.lineSequence().filter { it.isNotBlank() }.toList()
                }
            }.getOrDefault(emptyList()).forEach { line ->
                parseLine(line)?.let { emergencyEvent ->
                    yield(emergencyEvent.copy(fields = emergencyEvent.fields + ("emergency" to "true")))
                } ?: run { corruptLines++ }
            }
        }
    }

    private fun openSegment(file: File): InputStream? = runCatching {
        if (file.name.endsWith(".gz")) GZIPInputStream(file.inputStream(), 32 * 1024) else file.inputStream()
    }.getOrNull()

    private fun parseLine(line: String): DiagnosticEvent? = runCatching {
        val json = JSONObject(line)
        val fieldsJson = json.optJSONObject("f") ?: JSONObject()
        val fields = LinkedHashMap<String, String>(fieldsJson.length())
        val keys = fieldsJson.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            val value = fieldsJson.opt(key)
            fields[key] = when (value) {
                null, JSONObject.NULL -> ""
                is Double -> if (value % 1.0 == 0.0) value.toLong().toString() else value.toString()
                else -> value.toString()
            }
        }
        DiagnosticEvent(
            seq = json.getLong("seq"),
            sessionId = json.optString("sid"),
            processInstance = json.optString("proc"),
            pid = json.optInt("pid"),
            wallTimeMs = json.getLong("wall"),
            uptimeMs = json.optLong("up"),
            monotonicNs = json.optLong("mono"),
            category = DiagnosticCategory.fromId(json.optString("cat")) ?: DiagnosticCategory.SYSTEM,
            name = json.getString("name"),
            severity = enumValueOfSeverity(json.optString("sev")),
            fields = fields,
        )
    }.getOrNull()

    private fun enumValueOfSeverity(value: String): Severity =
        Severity.entries.firstOrNull { it.json == value } ?: Severity.INFO

    private fun addEntry(zip: ZipOutputStream, path: String, file: File): ExportedFile {
        zip.putNextEntry(ZipEntry(path))
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(64 * 1024)
        var bytes = 0L
        file.inputStream().use { input ->
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                zip.write(buffer, 0, read)
                digest.update(buffer, 0, read)
                bytes += read
            }
        }
        zip.closeEntry()
        return ExportedFile(bytes, digest.digest().toHex(), countRows(file))
    }

    private fun addEntry(zip: ZipOutputStream, path: String, text: String): ExportedFile {
        zip.putNextEntry(ZipEntry(path))
        val bytes = text.toByteArray(StandardCharsets.UTF_8)
        zip.write(bytes)
        zip.closeEntry()
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes).toHex()
        return ExportedFile(bytes.size.toLong(), digest, 1)
    }

    private fun countRows(file: File): Long = runCatching {
        if (file.name.endsWith(".csv")) {
            file.bufferedReader(StandardCharsets.UTF_8).use { reader ->
                var lines = 0L
                while (reader.readLine() != null) lines++
                (lines - 1).coerceAtLeast(0)
            }
        } else if (file.name.endsWith(".jsonl") || file.name.endsWith(".md") || file.name.endsWith(".txt")) {
            file.bufferedReader(StandardCharsets.UTF_8).use { reader ->
                var lines = 0L
                while (reader.readLine() != null) lines++
                lines
            }
        } else {
            1
        }
    }.getOrDefault(0)

    private fun verify(zipFile: File, files: Map<String, ExportedFile>): Boolean = runCatching {
        ZipFile(zipFile).use { zip ->
            val manifestEntry = zip.getEntry(MANIFEST) ?: return false
            val manifest = JSONObject(zip.getInputStream(manifestEntry).reader(StandardCharsets.UTF_8).readText())
            val listed = manifest.getJSONArray("files")
            if (listed.length() != files.size) return false
            for (index in 0 until listed.length()) {
                val item = listed.getJSONObject(index)
                val path = item.getString("path")
                val expected = files[path] ?: return false
                val entry = zip.getEntry(path) ?: return false
                val digest = MessageDigest.getInstance("SHA-256")
                zip.getInputStream(entry).use { input ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        digest.update(buffer, 0, read)
                    }
                }
                if (digest.digest().toHex() != expected.sha256) return false
                if (path.endsWith(".json")) {
                    zip.getInputStream(entry).bufferedReader(StandardCharsets.UTF_8).use { reader ->
                        JSONObject(reader.readText())
                    }
                }
                if (path.endsWith(".csv")) {
                    zip.getInputStream(entry).bufferedReader(StandardCharsets.UTF_8).use { reader ->
                        val header = reader.readLine() ?: return false
                        if (header.isBlank()) return false
                    }
                }
            }
            true
        }
    }.getOrDefault(false)

    private fun buildCrashText(crashFiles: List<File>): String = buildString {
        appendLine("Inami profiled diagnostics — crash and exit evidence")
        appendLine("Session: ${crashFiles.size} evidence file(s)")
        appendLine()
        if (crashFiles.isEmpty()) {
            appendLine("No uncaught-exception snapshots were written in this session.")
        }
        crashFiles.sortedBy { it.name }.forEach { file ->
            appendLine("===== ${file.name} =====")
            appendLine(runCatching { file.readText(StandardCharsets.UTF_8) }.getOrDefault("[unreadable]"))
            appendLine()
        }
    }

    private fun fileSchema(): String = buildString {
        appendLine("# Inami diagnostic archive schema")
        appendLine()
        appendLine("Every record carries `seq` (monotonic within the session), `time` (ISO-8601 UTC), " +
            "`up` (elapsedRealtime ms) and `mono` (nanoTime). Join derived rows to raw JSONL rows by `seq`.")
        appendLine()
        appendLine("## CSV files")
        appendLine()
        CsvSpecs.all().forEach { spec ->
            appendLine("- `${spec.path}` — columns: `${spec.headers.joinToString(", ")}`")
        }
        appendLine()
        appendLine("## JSONL files")
        appendLine()
        val notes = mapOf(
            "performance/main-thread-stalls.jsonl" to "slow main-loop messages, stalls, recoveries and suspected ANRs",
            "errors/anr-and-stall-events.jsonl" to "the strongest stall and suspected-ANR records only",
            "errors/exceptions.jsonl" to "warnings, errors, failures and crash records",
            "playback/playback-events.jsonl" to "player state, load, buffering, underrun and error events",
            "network/failures.jsonl" to "HTTP calls with an error or status 400 and above",
            "battery/background-work.jsonl" to "WorkManager states and foreground/background/trim transitions",
            "system/lifecycle-events.jsonl" to "activity lifecycle, configuration, process and previous-exit records",
        )
        JsonSpecs.all().forEach { spec ->
            appendLine("- `${spec.path}` — ${notes[spec.path] ?: "filtered events"}")
        }
        appendLine()
        appendLine("## JSON files")
        appendLine()
        appendLine("- `manifest.json` — session identity, counts, data-loss estimate, privacy and SHA-256 per file.")
        appendLine("- `session-summary.json` — aggregates per category, startup, performance, network, playback, memory.")
        appendLine("- `environment.json` — build, device, enabled capabilities, missing measurements and limitations.")
        appendLine("- `analysis/hotspots.json` — slowest operation names with counts, totals and example seq values.")
        appendLine("- `analysis/suspected-memory-leaks.json` — per-process growth with reasons; hypotheses only.")
        appendLine("- `analysis/diagnostic-summary.md` — human-readable findings that cite seq values.")
        appendLine("- `analysis/forensic-windows/*.jsonl` — 60 s look-back and 30 s look-ahead around an anomaly.")
        appendLine()
        appendLine("## Privacy")
        appendLine()
        appendLine("Credential-like keys are replaced with `[redacted]`; URL queries and fragments are removed; " +
            "file and content URIs, titles, artists, albums, lyrics and filenames are not recorded.")
    }

    private fun writeText(root: File, path: String, text: String) {
        val file = File(root, path)
        file.parentFile?.mkdirs()
        file.writeText(text, StandardCharsets.UTF_8)
    }


    private class CsvWriter(file: File, headers: List<String>) {
        private val writer: BufferedWriter
        var rows = 0L
            private set

        init {
            file.parentFile?.mkdirs()
            writer = BufferedWriter(OutputStreamWriter(FileOutputStream(file), StandardCharsets.UTF_8), 32 * 1024)
            writer.write(headers.joinToString(","))
            writer.newLine()
        }

        fun row(values: List<String?>) {
            writer.write(values.joinToString(",") { escape(it.orEmpty()) })
            writer.newLine()
            rows++
        }

        fun close() {
            runCatching { writer.flush() }
            runCatching { writer.close() }
        }

        private fun escape(value: String): String {
            val text = value.take(2_000)
            if (text.none { it == ',' || it == '"' || it == '\n' || it == '\r' }) return text
            return "\"" + text.replace("\"", "\"\"") + "\""
        }
    }

    private class JsonlWriter(file: File) {
        private val writer: BufferedWriter

        init {
            file.parentFile?.mkdirs()
            writer = BufferedWriter(OutputStreamWriter(FileOutputStream(file), StandardCharsets.UTF_8), 32 * 1024)
        }

        fun line(line: String) {
            writer.write(line.trimEnd('\n'))
            writer.newLine()
        }

        fun close() {
            runCatching { writer.flush() }
            runCatching { writer.close() }
        }
    }

    class Aggregates {
        val byName = HashMap<String, OpStat>()
        val categoryCounts = HashMap<DiagnosticCategory, Long>()
        val screenCounts = HashMap<String, Long>()
        val failureClasses = HashMap<String, Long>()
        val startupTasks = HashMap<String, Double>()
        val slowestStalls = ArrayList<StallRecord>()
        val memoryByProcess = HashMap<String, MemoryTrend>()
        val network = NetworkTotals()
        val playback = PlaybackTotals()
        var worstFrameMs = 0.0
        var jankFrames = 0L
        var crashedProcesses = 0
        var anrSuspects = 0L
        var workerFailures = 0L
        var databaseSlowQueries = 0L
        var imagesDecoded = 0L
        var imageFailures = 0L
        var totalEvents = 0L

        fun accept(event: DiagnosticEvent) {
            totalEvents++
            categoryCounts.merge(event.category, 1, Long::plus)
            event.fields["screen"]?.takeIf { it.isNotBlank() && it != "unknown" }?.let { screenCounts.merge(it, 1, Long::plus) }
            val stat = byName.getOrPut(event.name) { OpStat(event.name) }
            val duration = stat.record(event)
            while (stat.examples.size > 3) stat.examples.removeLast()
            when (event.name) {
                "jank" -> {
                    jankFrames++
                    val total = duration ?: 0.0
                    if (total > worstFrameMs) worstFrameMs = total
                }

                "slow_msg", "stall", "suspected_anr" -> {
                    val blocked = event.number("blockedMs") ?: duration ?: 0.0
                    slowestStalls += StallRecord(event.seq, event.name, blocked, event.wallTimeMs, event.fields["frame"].orEmpty().take(400))
                    if (event.name == "suspected_anr") anrSuspects++
                }

                "startup_task" -> {
                    val name = event.fields["name"] ?: "unnamed"
                    val ms = event.number("ms") ?: 0.0
                    if (ms > (startupTasks[name] ?: 0.0)) startupTasks[name] = ms
                }

                "http" -> network.accept(event)
                "audio_underrun" -> playback.underruns++
                "audio_sink_error", "media_load_error" -> playback.failures++
                "player_error" -> playback.playerErrors++
                "playback_state" -> playback.transitions++
                "slow_query", "main_thread_query", "slow_tx" -> databaseSlowQueries++
                "image" -> imagesDecoded++
                "image_error" -> imageFailures++
                "work" -> if (event.fields["state"] == "FAILED") workerFailures++
                "crash" -> if (event.fields["emergency"] == "true") crashedProcesses++
            }
            if (event.category == DiagnosticCategory.PLAYBACK && event.name.endsWith("_error")) playback.failures++
            if (event.severity.rank >= Severity.WARN.rank) {
                val key = event.fields["error"]?.substringBefore(':')?.takeIf { it.isNotBlank() } ?: event.name
                failureClasses.merge(key.substringBefore('(').trim().take(80), 1, Long::plus)
            }
            if (event.name == "memory") {
                val trend = memoryByProcess.getOrPut(event.processInstance) { MemoryTrend(event.processInstance) }
                trend.accept(event)
            }

        }
    }

    data class OpStat(
        val name: String,
        var count: Long = 0,
        var totalMs: Double = 0.0,
        var maxMs: Double = 0.0,
        var totalBytes: Long = 0,
        var failures: Long = 0,
        var firstSeq: Long = 0,
        var lastSeq: Long = 0,
        val examples: MutableList<Long> = mutableListOf(),
    ) {
        fun record(event: DiagnosticEvent): Double? {
            count++
            if (firstSeq == 0L) firstSeq = event.seq
            lastSeq = event.seq
            if (examples.size < 3) examples += event.seq
            val ms = durationOf(event) ?: return null
            totalMs += ms
            if (ms > maxMs) maxMs = ms
            event.fields["bytes"]?.toLongOrNull()?.let { totalBytes += it }
            if (event.severity.rank >= Severity.WARN.rank) failures++
            return ms
        }

        val averageMs: Double get() = if (count == 0L) 0.0 else totalMs / count

        private fun durationOf(event: DiagnosticEvent): Double? {
            for (key in DURATION_KEYS) {
                event.fields[key]?.toDoubleOrNull()?.let { if (it.isFinite()) return it }
            }
            return null
        }

        companion object {
            val DURATION_KEYS = listOf("ms", "totalMs", "blockedMs", "loadMs", "durationMs", "decodeMs")
        }
    }

    data class StallRecord(val seq: Long, val kind: String, val blockedMs: Double, val wallMs: Long, val frame: String)

    class MemoryTrend(val process: String) {
        var firstSeq: Long = 0
        var lastSeq: Long = 0
        var firstWall: Long = 0
        var lastWall: Long = 0
        var firstPss: Int = -1
        var lastPss: Int = -1
        var firstHeap: Int = -1
        var lastHeap: Int = -1
        var maxHeap: Int = 0
        var heapMax: Int = 0
        var samples: Int = 0
        var firstGcMs: Long = -1
        var lastGcMs: Long = -1

        fun accept(event: DiagnosticEvent) {
            samples++
            if (firstSeq == 0L) {
                firstSeq = event.seq
                firstWall = event.wallTimeMs
            }
            lastSeq = event.seq
            lastWall = event.wallTimeMs
            val pss = event.fields["pssMb"]?.toIntOrNull() ?: -1
            val heap = event.fields["heapUsedMb"]?.toIntOrNull() ?: -1
            if (firstPss < 0 && pss >= 0) firstPss = pss
            if (pss >= 0) lastPss = pss
            if (firstHeap < 0 && heap >= 0) firstHeap = heap
            if (heap >= 0) {
                lastHeap = heap
                if (heap > maxHeap) maxHeap = heap
            }
            event.fields["heapMaxMb"]?.toIntOrNull()?.let { if (it > heapMax) heapMax = it }
            val gc = event.fields["gcMs"]?.toLongOrNull() ?: -1
            if (firstGcMs < 0) firstGcMs = gc
            if (gc >= 0) lastGcMs = gc
        }

        val growthMb: Int get() = if (firstPss >= 0 && lastPss >= 0) lastPss - firstPss else 0
        val durationMinutes: Double get() = (lastWall - firstWall).coerceAtLeast(0) / 60_000.0
    }

    class NetworkTotals {
        var requests = 0L
        var failures = 0L
        var totalMs = 0.0
        var maxMs = 0.0
        var bytes = 0L
        var totalBytes = 0L

        fun accept(event: DiagnosticEvent) {
            requests++
            val ms = event.number("ms") ?: 0.0
            totalMs += ms
            if (ms > maxMs) maxMs = ms
            val code = event.long("code") ?: 0
            if ("error" in event.fields || code >= 400) failures++
            event.long("bytes")?.let {
                bytes += it
                totalBytes += it
            }
        }
    }

    class PlaybackTotals {
        var underruns = 0L
        var failures = 0L
        var playerErrors = 0L
        var transitions = 0L
    }

    private companion object {
        const val MANIFEST = "manifest.json"
        const val STAGING = "export-staging"
        const val SNAPSHOT = "export-snapshot"
        const val KEEP_EXPORTS = 3
        const val EXPORTS = "exports"
    }
}

internal fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }
