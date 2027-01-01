package com.tanos.inami.diagnostics

import org.json.JSONObject
import java.io.BufferedOutputStream
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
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
    val filesDir: File? = null,
    val databasesDir: File? = null,
    /** Set in the testers build, whose archive also holds the app log, pictures and marked bugs. */
    val testers: TestersEvidence? = null,
)

/** [state] is what the app reports about itself right now; [earlierSessions] may still hold bugs marked before an update. */
class TestersEvidence(val state: Map<String, String>, val earlierSessions: List<File>)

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
        // Compare distinct sequence numbers, not file order: older builds could enqueue concurrent
        // records slightly out of order, and that is not data loss.
        val seenSeqs = HashSet<Long>()
        var minSeq = Long.MAX_VALUE
        var maxSeq = Long.MIN_VALUE
        var duplicates = 0
        val problems = ArrayDeque<String>()
        val story = environment.testers?.let { File(staging, "timeline.txt").bufferedWriter() }

        readEvents(snapshot).forEach { event ->
            if (story != null) {
                if (Timeline.tells(event)) story.appendLine(Timeline.line(event))
                if (Timeline.isProblem(event)) {
                    problems.addLast(Timeline.line(event))
                    if (problems.size > MAX_PROBLEMS) problems.removeFirst()
                }
            }
            eventCount++
            if (event.wallTimeMs < firstWall) firstWall = event.wallTimeMs
            if (event.wallTimeMs > lastWall) lastWall = event.wallTimeMs
            if (!seenSeqs.add(event.seq)) duplicates++
            if (event.seq < minSeq) minSeq = event.seq
            if (event.seq > maxSeq) maxSeq = event.seq
            aggregates.accept(event)
            for (spec in csvSpecs) {
                if (spec.accepts(event)) csvWriters.getValue(spec).row(spec.row(event))
            }
            for (spec in jsonSpecs) {
                if (spec.accepts(event)) jsonWriters.getValue(spec).line(DiagnosticJson.line(event))
            }
        }
        story?.close()
        csvWriters.values.forEach(CsvWriter::close)
        jsonWriters.values.forEach(JsonlWriter::close)
        val readCorruptLines = corruptLines
        val sequenceGaps = if (seenSeqs.isEmpty()) {
            0
        } else {
            ((maxSeq - minSeq + 1) - seenSeqs.size).coerceAtLeast(0).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
        }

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

        onStage("Collecting adaptive data")
        // The settings file can hold keys someone typed for their own sources; testers get the readable copy without them.
        AdaptiveEvidence.collect(staging, environment.filesDir, environment.databasesDir, withSettings = environment.testers == null)
        environment.testers?.let { testers ->
            onStage("Collecting marked bugs")
            writeTestersEvidence(sessionDir, snapshot, staging, testers, problems)
        }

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
        val networkBreakdown = DiagnosticAnalysis.networkBreakdown(aggregates)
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
        writeText(staging, "analysis/network-breakdown.json", networkBreakdown)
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

    /** Only the marked bugs, each folder explaining itself: seconds instead of the whole recording. */
    fun exportBugs(sessionDir: File, output: File) {
        val testers = environment.testers ?: throw IOException("Only the testers build keeps bugs")
        val staging = File(sessionDir, STAGING).apply { deleteRecursively(); mkdirs() }
        val snapshot = File(sessionDir, SNAPSHOT).apply { deleteRecursively(); mkdirs() }
        try {
            copyEvidence(sessionDir, snapshot)
            testers.earlierSessions.forEach { BugArchive.write(it, File(it, SCREENS), ::readEvents, staging) }
            BugArchive.write(snapshot, File(sessionDir, SCREENS), ::readEvents, staging)
            ZipOutputStream(BufferedOutputStream(FileOutputStream(output), 64 * 1024)).use { zip ->
                staging.walkTopDown().filter { it.isFile && it.length() > 0 }
                    .forEach { addEntry(zip, it.relativeTo(staging).invariantSeparatorsPath, it) }
                if (staging.listFiles().isNullOrEmpty()) {
                    zip.putNextEntry(ZipEntry("no-bugs-marked.txt"))
                    zip.closeEntry()
                }
            }
        } finally {
            staging.deleteRecursively()
            snapshot.deleteRecursively()
        }
    }

    private fun copyEvidence(sessionDir: File, target: File) {
        if (environment.testers != null) {
            File(sessionDir, BugMarks.DIRECTORY).takeIf(File::exists)?.copyRecursively(File(target, BugMarks.DIRECTORY), overwrite = true)
        }
        listOf("segments", "emergency", "crashes", "forensics", "logs").forEach { folder ->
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

    private fun writeTestersEvidence(
        sessionDir: File,
        snapshot: File,
        staging: File,
        testers: TestersEvidence,
        problems: Collection<String>,
    ) {
        val bugs = File(staging, BugMarks.DIRECTORY)
        val marks = testers.earlierSessions.flatMap { BugArchive.write(it, File(it, SCREENS), ::readEvents, bugs) } +
            BugArchive.write(snapshot, File(sessionDir, SCREENS), ::readEvents, bugs)
        File(snapshot, "logs").listFiles().orEmpty().forEach { it.copyTo(File(staging, "log/${it.name}"), overwrite = true) }
        var room = MAX_PICTURE_BYTES
        File(sessionDir, SCREENS).listFiles().orEmpty().sortedByDescending { it.name }
            .takeWhile { picture -> (room - picture.length()).also { room = it } >= 0 }
            .forEach { picture -> runCatching { picture.copyTo(File(staging, "pictures/${picture.name}"), overwrite = true) } }
        testers.state.forEach { (name, text) -> writeText(staging, "state/$name.txt", text) }
        writeText(staging, "START-HERE.md", startHere(marks, problems))
    }

    private fun startHere(marks: List<BugMark>, problems: Collection<String>): String = buildString {
        appendLine("# Inami testing log")
        appendLine()
        appendLine("Build ${environment.appVersion} (${environment.versionCode}, ${environment.buildType}, commit ${environment.gitCommit ?: "unknown"}) " +
            "on ${environment.manufacturer} ${environment.model}, Android ${environment.androidRelease}. All times are UTC.")
        appendLine()
        appendLine("## Marked bugs")
        appendLine()
        if (marks.isEmpty()) appendLine("No bug was marked.")
        marks.sortedByDescending { it.id }.forEach { mark ->
            appendLine("- `bugs/${BugArchive.folderName(mark)}/`: ${mark.kind.label}, ${mark.note.lineSequence().firstOrNull().orEmpty().ifBlank { "no note" }}")
        }
        appendLine()
        appendLine("## Problems Inami noticed by itself")
        appendLine()
        if (problems.isEmpty()) appendLine("None.") else problems.reversed().forEach { appendLine("    $it") }
        appendLine()
        appendLine("## Where to look")
        appendLine()
        appendLine("- `timeline.txt`: what was tapped, shown, played and fetched, and what failed, one line each.")
        appendLine("- `log/`: the whole app log with stack traces, oldest first; packed files open with `zcat`.")
        appendLine("- `pictures/`: the latest screenshots; the number in front is the time in milliseconds.")
        appendLine("- `state/`: settings, player, queue and connection at the time of saving.")
        appendLine("- `errors/crashes.txt`: crashes, freezes and why Android ended the app.")
        appendLine("- `playback/`, `network/`, `performance/`, `database/`: every event as a table. `analysis/file-schema.md` explains them.")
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
        appendLine("CSV files are always present, with a header row when empty. JSONL files and forensic windows " +
            "are included only when they contain at least one record.")
        appendLine()
        appendLine("## CSV files")
        appendLine()
        val csvNotes = mapOf(
            "performance/cpu-memory-samples.csv" to "collector samples only: memory every 10-20 s (verbosity; 3x slower in background) with total PSS, dalvik/native/other PSS, heap and native heap; CPU derived from process CPU ticks",
            "performance/activity-memory-samples.csv" to "lightweight PerfActivityMonitor samples: heap, threads and GC deltas, no PSS; separate from collector PSS samples",
            "performance/image-timings.csv" to "successful image loads outside the memory cache: total, fetch and decode time, source, size and loader",
            "performance/library-scans.csv" to "completed library scan durations and item counts",
            "performance/startup-and-navigation.csv" to "startup tasks, first frame (ms is activity-create latency when available; process age is in since_process_start_ms), first draw and screen changes",
            "performance/frame-timings.csv" to "one row per janky frame above the refresh-rate deadline",
            "performance/frame-summary.csv" to "janky frames aggregated per screen in 10 second windows",
            "database/slow-queries.csv" to "slow and main-thread Room queries plus slow transactions; sql is a normalized query shape",
            "network/request-timings.csv" to "every HTTP request or yt-dlp operation with caller origin, transport and timing phases; 206 responses are streaming range reads that stay open while media plays",
        )
        CsvSpecs.all().forEach { spec ->
            val note = csvNotes[spec.path]?.let { " — $it" } ?: ""
            appendLine("- `${spec.path}` — columns: `${spec.headers.joinToString(", ")}`$note")
        }
        appendLine()
        appendLine("## JSONL files")
        appendLine()
        val notes = mapOf(
            "performance/main-thread-stalls.jsonl" to "slow main-loop messages, stalls, recoveries and suspected ANRs",
            "errors/anr-and-stall-events.jsonl" to "the strongest stall and suspected-ANR records only",
            "errors/exceptions.jsonl" to "warnings, errors, failures and crash records",
            "playback/playback-events.jsonl" to "player state, load, buffering, underrun and error events",
            "playback/online-lookups.jsonl" to "every source and YouTube client asked for an online song: outcome, time taken, reason for a refusal",
            "network/failures.jsonl" to "failed `http` rows (error or status 400 and above) plus failed `http_ws` rows",
            "network/websockets.jsonl" to "WebSocket open, close and failure events without message bodies",
            "battery/background-work.jsonl" to "WorkManager states and foreground/background/trim transitions",
            "performance/home-events.jsonl" to "home screen section visibility, compose attach/dispose and scroll position events",
            "system/lifecycle-events.jsonl" to "activity lifecycle, configuration, process and previous-exit records",
        )
        JsonSpecs.all().forEach { spec ->
            appendLine("- `${spec.path}` — ${notes[spec.path] ?: "filtered events"}")
        }
        appendLine()
        appendLine("## JSON files")
        appendLine()
        appendLine("- `manifest.json` — session identity, per-process builds, counts, data-loss estimate, privacy and SHA-256 per file.")
        appendLine("- `session-summary.json` — aggregates per category, startup, performance, network, playback, memory.")
        appendLine("- `environment.json` — build, device, enabled capabilities, missing measurements and limitations.")
        appendLine("- `analysis/hotspots.json` — slowest operation names with counts, totals and example seq values.")
        appendLine("- `analysis/network-breakdown.json` — requests, failures, bytes and latency per origin and host, plus excess-load findings. " +
            "Every origin and host group is listed with complete nested host/origin lists; `totals.originGroups`, `totals.hostGroups`, " +
            "`excessLoad.circuitOpenGroupsTotal`, `excessLoad.repeatedCallsTotal` and `excessLoad.highRateOriginsTotal` give the group counts.")
        appendLine("- `analysis/suspected-memory-leaks.json` — per-process growth with reasons; hypotheses only.")
        appendLine("- `analysis/diagnostic-summary.md` — human-readable findings that cite seq values.")
        appendLine("- `analysis/forensic-windows/*.jsonl` — 60 s look-back and 30 s look-ahead around an anomaly.")
        appendLine("- `adaptive/adaptive_state.json` — persisted Adapt Inami to me state: changes, source health, tuning, suggestions, habits, rough hours and decline timers.")
        appendLine("- `adaptive/adaptive_summary.md` — readable breakdown of the same adaptive state.")
        appendLine("- `adaptive/inami_settings.preferences_pb` — raw settings DataStore file.")
        appendLine("- `database/inami.db` (+ `-wal`, `-shm`) — raw Room database with telemetry and library data.")
        appendLine()
        appendLine("## Schema version and limitations")
        appendLine()
        appendLine("Schema version: 2. Transport values: `okhttp` for OkHttp calls (including WebSocket upgrades), " +
            "`webview` for WebView resource requests and `ytdlp` for one row per yt-dlp operation.")
        appendLine()
        appendLine("- `ytdlp` rows cover one operation (`getInfo`, `getFlatPlaylist`, `download`) with host, duration, `operation` and `outcome`; " +
            "per-request HTTP inside the yt-dlp Python process is not visible without an external proxy.")
        appendLine("- `webview` rows come from `shouldInterceptRequest`: they show method, host, path and `main`, but not the final status code or bytes. " +
            "CSV rows use `code=0` and `bytes=0` for those unknown values; the breakdown labels their status class `unknown`, and they never count as failures.")
        appendLine("- Origin is best-effort from the caller stack or an explicit tag; framework-only, NewPipe-library or synthetic stacks fall back to `coil.image`, `media3.stream`, `newpipe.extractor` or `unknown`.")
        appendLine("- WebSocket lifecycle rows (`http_ws`) are exported to `network/websockets.jsonl`; intentional local disconnects are labelled `cancelled`, not failed. " +
            "Failed `http_ws` rows are also in `network/failures.jsonl`; `webSocketEvents` and `webSocketFailures` in the summary and breakdown report them separately from `http` request and failure counts.")
        appendLine("- Each process records `appVersion`, `versionCode` and `installedAtMs`. `manifest.json` (`session.builds`), `session-summary.json` and the process list show the builds in the session. " +
            "The runtime finalizes the session and starts a new one when the installed build changes.")
        appendLine()
        appendLine("## Privacy")
        appendLine()
        appendLine("Credential-like keys are replaced with `[redacted]`; URL queries and fragments are removed; " +
            "file and content URIs, titles, artists, albums, lyrics and filenames are not read from app data. " +
            "HTTP rows keep only the sanitized URL path without query or fragment (stored as `httpPath`): known content-bearing " +
            "segments (for example Last.fm artist/track/user slugs and IDs after track/album/artist/playlist/video keys) and long " +
            "opaque tokens are replaced with `:id`; method, host, caller origin and timings are kept; headers and bodies are never recorded.")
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
        var firstFrameProcessMs: Double? = null
        var firstFrameActivityMs: Double? = null
        var firstFrameAppMs: Double? = null
        var firstFrameSeq: Long? = null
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
            // Keep non-OkHttp rows and 206 streaming range reads out of the `http` latency stat.
            val skippedHttpStat = event.name == "http" && (
                event.fields["transport"]?.let { it.isNotBlank() && it != "okhttp" } == true ||
                    event.long("code") == 206L
                )
            val stat = if (skippedHttpStat) null else byName.getOrPut(event.name) { OpStat(event.name) }
            val duration = stat?.record(event)
            if (stat != null) {
                while (stat.examples.size > 3) stat.examples.removeAt(stat.examples.lastIndex)
            }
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

                "startup_task", "startup" -> {
                    val name = event.fields["name"] ?: event.fields["label"] ?: "unnamed"
                    val ms = event.number("ms") ?: event.number("totalMs") ?: 0.0
                    if (ms > (startupTasks[name] ?: 0.0)) startupTasks[name] = ms
                }

                "app_create", "activity_create" -> {
                    val ms = event.number("sinceProcessStartMs") ?: 0.0
                    if (ms > (startupTasks[event.name] ?: 0.0)) startupTasks[event.name] = ms
                }

                "first_frame" -> {
                    val processMs = event.number("sinceProcessStartMs") ?: event.number("ms") ?: 0.0
                    val activityMs = event.number("sinceActivityCreateMs")?.takeIf { it >= 0 }
                    val appMs = event.number("sinceAppCreateMs")?.takeIf { it >= 0 }
                    if (processMs > (firstFrameProcessMs ?: 0.0)) {
                        firstFrameProcessMs = processMs
                        firstFrameSeq = event.seq
                    }
                    if (activityMs != null && activityMs > (firstFrameActivityMs ?: 0.0)) firstFrameActivityMs = activityMs
                    if (appMs != null && appMs > (firstFrameAppMs ?: 0.0)) firstFrameAppMs = appMs
                    val launchMs = activityMs ?: processMs
                    if (launchMs > (startupTasks["first_frame"] ?: 0.0)) startupTasks["first_frame"] = launchMs
                }

                "first_draw" -> {
                    val screen = event.fields["screen"]?.takeIf { it.isNotBlank() } ?: "unknown"
                    val ms = event.number("totalMs") ?: 0.0
                    val key = "first_draw ($screen)"
                    if (ms > (startupTasks[key] ?: 0.0)) startupTasks[key] = ms
                }

                "http" -> network.accept(event)
                "http_ws" -> network.acceptWebSocket(event)
                "audio_underrun" -> playback.underruns++
                "audio_sink_error", "media_load_error" -> playback.failures++
                "player_error" -> playback.playerErrors++
                "playback_state" -> playback.transitions++
                "slow_query", "main_thread_query" -> databaseSlowQueries++
                "image" -> imagesDecoded++
                "image_error" -> imageFailures++
                "work" -> if (event.fields["state"] == "FAILED") workerFailures++
                "crash" -> if (event.fields["emergency"] == "true") crashedProcesses++
            }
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
        var maxSeq: Long = 0,
        val examples: MutableList<Long> = mutableListOf(),
    ) {
        fun record(event: DiagnosticEvent): Double? {
            count++
            if (firstSeq == 0L) firstSeq = event.seq
            lastSeq = event.seq
            if (examples.size < 3) examples += event.seq
            val ms = durationOf(event) ?: return null
            totalMs += ms
            if (ms > maxMs) {
                maxMs = ms
                maxSeq = event.seq
            }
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
        var firstPssDalvik: Int = -1
        var lastPssDalvik: Int = -1
        var firstPssNative: Int = -1
        var lastPssNative: Int = -1
        var peakPssNative: Int = -1
        var firstPssOther: Int = -1
        var lastPssOther: Int = -1
        var firstNative: Int = -1
        var lastNative: Int = -1
        var firstHeap: Int = -1
        var lastHeap: Int = -1
        var peakNative: Int = -1
        var peakPss: Int = -1
        var baselinePss: Int = -1
        var baselineWall: Long = 0
        var maxHeap: Int = 0
        var heapMax: Int = 0
        var maxThreads: Int = 0
        var samples: Int = 0
        private var hasGc: Boolean = false
        private var previousGcMs: Long = -1
        private var gcDeltaMs: Long = 0

        fun accept(event: DiagnosticEvent) {
            if ("pssMb" !in event.fields && "gcCount" !in event.fields) return
            samples++
            if (firstSeq == 0L) {
                firstSeq = event.seq
                firstWall = event.wallTimeMs
            }
            lastSeq = event.seq
            lastWall = event.wallTimeMs
            val pss = event.fields["pssMb"]?.toIntOrNull() ?: -1
            val heap = event.fields["heapUsedMb"]?.toIntOrNull() ?: -1
            val native = event.fields["nativeHeapMb"]?.toIntOrNull() ?: -1
            val pssDalvik = event.fields["pssDalvikMb"]?.toIntOrNull() ?: -1
            val pssNative = event.fields["pssNativeMb"]?.toIntOrNull() ?: -1
            val pssOther = event.fields["pssOtherMb"]?.toIntOrNull() ?: -1
            if (firstPss < 0 && pss >= 0) firstPss = pss
            if (pss >= 0) {
                lastPss = pss
                if (pss > peakPss) peakPss = pss
                if (baselinePss < 0 && firstWall > 0 && event.wallTimeMs - firstWall >= WARMUP_MS) {
                    baselinePss = pss
                    baselineWall = event.wallTimeMs
                }
            }
            if (firstPssDalvik < 0 && pssDalvik >= 0) firstPssDalvik = pssDalvik
            if (pssDalvik >= 0) lastPssDalvik = pssDalvik
            if (firstPssNative < 0 && pssNative >= 0) firstPssNative = pssNative
            if (pssNative >= 0) {
                lastPssNative = pssNative
                if (pssNative > peakPssNative) peakPssNative = pssNative
            }
            if (firstPssOther < 0 && pssOther >= 0) firstPssOther = pssOther
            if (pssOther >= 0) lastPssOther = pssOther
            if (firstNative < 0 && native >= 0) firstNative = native
            if (native >= 0) {
                lastNative = native
                if (native > peakNative) peakNative = native
            }
            if (firstHeap < 0 && heap >= 0) firstHeap = heap
            if (heap >= 0) {
                lastHeap = heap
                if (heap > maxHeap) maxHeap = heap
            }
            event.fields["heapMaxMb"]?.toIntOrNull()?.let { if (it > heapMax) heapMax = it }
            event.fields["threads"]?.toIntOrNull()?.let { if (it > maxThreads) maxThreads = it }
            val gc = event.fields["gcMs"]?.toLongOrNull() ?: -1
            if (gc >= 0) {
                if (hasGc && gc > previousGcMs) gcDeltaMs += gc - previousGcMs
                if (gc > previousGcMs) previousGcMs = gc
                hasGc = true
            }
        }

        val gcMsDelta: Long? get() = if (hasGc) gcDeltaMs else null
        val nativeGrowthMb: Int get() = if (firstNative >= 0 && lastNative >= 0) lastNative - firstNative else 0
        val pssNativeGrowthMb: Int get() = if (firstPssNative >= 0 && lastPssNative >= 0) lastPssNative - firstPssNative else 0
        val peakPssNativeMb: Int get() = if (peakPssNative >= 0) peakPssNative else lastPssNative
        val growthMb: Int get() = if (firstPss >= 0 && lastPss >= 0) lastPss - firstPss else 0
        val durationMinutes: Double get() = (lastWall - firstWall).coerceAtLeast(0) / 60_000.0
        val baselinePssMb: Int get() = if (baselinePss >= 0) baselinePss else firstPss
        val steadyGrowthMb: Int get() = if (baselineWall > 0 && lastPss >= 0) lastPss - baselinePss else 0
        val steadyMinutes: Double
            get() = if (baselineWall > 0) (lastWall - baselineWall).coerceAtLeast(0) / 60_000.0 else 0.0
        val peakPssMb: Int get() = peakPss
        val peakNativeMb: Int get() = if (peakNative >= 0) peakNative else lastNative

        private companion object {
            const val WARMUP_MS = 60_000L
        }
    }

    data class NetworkCall(
        val seq: Long,
        val wallTimeMs: Long,
        val origin: String,
        val module: String,
        val transport: String,
        val method: String,
        val host: String,
        val path: String,
        val code: Long,
        val ms: Double?,
        val bytes: Long,
        val error: String?,
        val circuitOpen: Boolean,
        val streaming: Boolean,
        val failed: Boolean,
    )

    class NetworkGroup(val name: String) {
        var requests = 0L
        var failures = 0L
        var bytes = 0L
        var nonStreamingRequests = 0L
        var nonStreamingTotalMs = 0.0
        var maxNonStreamingMs = 0.0
        var streamingRequests = 0L
        var circuitOpen = 0L
        val modules = LinkedHashSet<String>()
        val hosts = LinkedHashSet<String>()
        val origins = LinkedHashSet<String>()
        val statusCounts = HashMap<String, Long>()
        val errorClasses = HashMap<String, Long>()
        val examples = ArrayList<Long>()
        var firstSeq = Long.MAX_VALUE
            private set
        var lastSeq = 0L
            private set

        val averageNonStreamingMs: Double
            get() = if (nonStreamingRequests == 0L) 0.0 else nonStreamingTotalMs / nonStreamingRequests

        fun add(call: NetworkCall) {
            requests++
            if (call.failed) failures++
            bytes += call.bytes
            val callMs = call.ms
            if (call.streaming) {
                streamingRequests++
            } else if (call.transport == "okhttp" && callMs != null) {
                nonStreamingRequests++
                nonStreamingTotalMs += callMs
                if (callMs > maxNonStreamingMs) maxNonStreamingMs = callMs
            }
            if (call.circuitOpen) circuitOpen++
            if (call.module != "unknown") modules += call.module
            if (call.host != "unknown") hosts += call.host
            if (call.origin != "unknown") origins += call.origin
            statusCounts.merge(networkStatusClass(call.code, call.circuitOpen, call.transport), 1, Long::plus)
            call.error?.substringBefore(':')?.takeIf { it.isNotBlank() }?.let {
                errorClasses.merge(it.substringBefore('(').trim().take(80), 1, Long::plus)
            }
            if (examples.size < 3) examples += call.seq
            if (call.seq < firstSeq) firstSeq = call.seq
            if (call.seq > lastSeq) lastSeq = call.seq
        }
    }

    class NetworkTotals {
        var requests = 0L
        var failures = 0L
        var totalMs = 0.0
        var maxMs = 0.0
        var streamingRequests = 0L
        var streamingMs = 0.0
        var maxNonStreamingMs = 0.0
        var nonStreamingRequests = 0L
        var nonStreamingTotalMs = 0.0
        var totalBytes = 0L
        var okhttpRequests = 0L
        var webviewRequests = 0L
        var ytdlpOperations = 0L
        var circuitOpen = 0L
        var webSocketEvents = 0L
        var webSocketFailures = 0L
        val byOrigin = HashMap<String, NetworkGroup>()
        val byHost = HashMap<String, NetworkGroup>()
        val calls = ArrayList<NetworkCall>()

        fun accept(event: DiagnosticEvent) {
            requests++
            val transport = event.fields["transport"]?.takeIf { it.isNotBlank() } ?: "okhttp"
            when (transport) {
                "webview" -> webviewRequests++
                "ytdlp" -> ytdlpOperations++
                else -> okhttpRequests++
            }
            val ms = event.number("ms")
            val code = event.long("code") ?: 0
            val error = event.fields["error"]
            val failed = error != null || code >= 400
            if (failed) failures++
            val streaming = code == 206L
            if (transport == "okhttp" && ms != null) {
                if (streaming) {
                    streamingRequests++
                    streamingMs += ms
                } else {
                    nonStreamingRequests++
                    nonStreamingTotalMs += ms
                    if (ms > maxNonStreamingMs) maxNonStreamingMs = ms
                    totalMs += ms
                    if (ms > maxMs) maxMs = ms
                }
            }
            val byteCount = event.long("bytes") ?: 0
            totalBytes += byteCount
            val circuit = error?.startsWith("ProviderCircuitOpenException") == true || error?.contains("is cooling down") == true
            if (circuit) circuitOpen++
            val origin = event.fields["origin"]?.takeIf { it.isNotBlank() } ?: "unknown"
            val module = event.fields["module"]?.takeIf { it.isNotBlank() } ?: "unknown"
            val host = event.fields["host"]?.takeIf { it.isNotBlank() } ?: "unknown"
            val path = event.fields["httpPath"]?.takeIf { it.isNotBlank() && it != DiagnosticPrivacy.OMITTED }
                ?: event.fields["path"]?.takeIf { it.isNotBlank() && it != DiagnosticPrivacy.OMITTED }.orEmpty()
            val call = NetworkCall(
                seq = event.seq,
                wallTimeMs = event.wallTimeMs,
                origin = origin,
                module = module,
                transport = transport,
                method = event.fields["method"].orEmpty(),
                host = host,
                path = path,
                code = code,
                ms = ms,
                bytes = byteCount,
                error = error,
                circuitOpen = circuit,
                streaming = streaming,
                failed = failed,
            )
            calls += call
            byOrigin.getOrPut(origin) { NetworkGroup(origin) }.add(call)
            byHost.getOrPut(host) { NetworkGroup(host) }.add(call)
        }

        fun acceptWebSocket(event: DiagnosticEvent) {
            webSocketEvents++
            if (event.fields["state"] == "failed" || event.fields.containsKey("error")) webSocketFailures++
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
        const val SCREENS = "screens"
        const val MAX_PROBLEMS = 200
        const val MAX_PICTURE_BYTES = 60L * 1024 * 1024
        const val EXPORTS = "exports"
    }
}

private fun networkStatusClass(code: Long, circuitOpen: Boolean, transport: String): String = when {
    circuitOpen -> "circuit_open"
    transport == "webview" -> "unknown"
    code == 0L -> "0"
    code in 200..299 -> "2xx"
    code in 300..399 -> "3xx"
    code in 400..499 -> "4xx"
    code in 500..599 -> "5xx"
    else -> "other"
}

internal fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }
