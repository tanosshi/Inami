package com.tanos.inami.diagnostics

import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.util.Locale

internal object DiagnosticAnalysis {

    private const val TOOL = "Inami Profiled Diagnostics"
    private const val SCHEMA = 1

    private val missingMeasurements = listOf(
        "Per-composable recomposition counts: Compose exposes no stable runtime counter; use Perfetto/Compose tracing.",
        "Native allocation call sites: requires heapprofd or a native profiler attached to the device.",
        "Per-app energy in mAh: Android has no public per-app energy API; battery deltas are device context, not attribution.",
        "Screen-off processor scheduling detail: /proc scheduling traces are restricted for non-system apps.",
        "Full ANR traces while the process is dead: only ApplicationExitInfo evidence supplied by Android is available.",
        "DNS and TLS split timings: OkHttp reports connect and first byte, not resolver/TLS phases separately.",
        "Frame statistics while no Inami window is attached: only an attached window emits FrameMetrics.",
        "Search pipeline stages and provider timings: the existing search path does not emit PerfDiagnostics events yet.",
        "Crossfade and gapless handoff timing: Media3 analytics expose loads and states, not the app's handoff curve.",
        "Wake lock history: no public counters per app; only the app's own WorkManager and lifecycle transitions are recorded.",
        "Exact end cause when Android kills the process: the next launch can only classify what Android retained.",
    )

    private val limitations = listOf(
        "Sampling is periodic; a short spike between samples is invisible.",
        "Background collection continues only while the process is alive; Android may kill or freeze it at any time.",
        "No wake lock or foreground service is used, so collection never keeps the CPU awake.",
        "A process kill loses at most the write queue plus one flush window of records; the queue size and flush window are reported.",
        "Stalls are detected by a main-thread probe, so they are suspected ANRs rather than system-confirmed ANRs.",
        "Memory growth is correlated with the session timeline; it is not proof of a leak.",
        "CSV and JSONL rows carry seq, wall time and monotonic time so files can be joined without matching text.",
    )

    fun sessionSummary(
        session: SessionMeta,
        environment: ExportEnvironment,
        stats: CollectionStats,
        aggregates: DiagnosticExporter.Aggregates,
        eventCount: Long,
        firstWall: Long,
        lastWall: Long,
        corruptLines: Int,
        sequenceGaps: Int,
        duplicates: Int,
        crashFiles: Int,
    ): String = JSONObject().apply {
        put("schemaVersion", SCHEMA)
        put("sessionId", session.id)
        put("phase", session.phase.name)
        put("startedAt", Instant.ofEpochMilli(session.startedWallMs).toString())
        put("stoppedAt", if (session.stoppedWallMs > 0) Instant.ofEpochMilli(session.stoppedWallMs).toString() else JSONObject.NULL)
        put("durationMs", (if (session.stoppedWallMs > 0) session.stoppedWallMs else lastWall) - session.startedWallMs)
        put("firstRecordAt", Instant.ofEpochMilli(firstWall).toString())
        put("lastRecordAt", if (lastWall > 0) Instant.ofEpochMilli(lastWall).toString() else JSONObject.NULL)
        put("collector", JSONObject().apply {
            put("version", environment.collectorVersion)
            put("sampling", environment.sampling)
            put("budgetBytes", environment.budgetBytes)
            put("segmentBytes", environment.segmentBytes)
        })
        put("processes", JSONArray().apply {
            session.processes.forEach { process ->
                put(JSONObject().apply {
                    put("id", process.id)
                    put("pid", process.pid)
                    put("startedAt", Instant.ofEpochMilli(process.startedWallMs).toString())
                    put("endedAt", if (process.endedWallMs > 0) Instant.ofEpochMilli(process.endedWallMs).toString() else JSONObject.NULL)
                    put("end", process.end.name)
                })
            }
        })
        put("counts", JSONObject().apply {
            put("events", eventCount)
            put("processes", session.processCount)
            put("restarts", (session.processCount - 1).coerceAtLeast(0))
            put("crashes", session.crashes)
            put("interruptions", session.interruptions)
            put("crashSnapshots", crashFiles)
            put("emergencyRecords", stats.emergencyRecords)
            put("droppedEvents", stats.droppedQueue)
            put("repairedSegments", stats.repairedSegments)
            put("trimmedSegments", stats.trimmedSegments)
            put("corruptLines", corruptLines)
            put("sequenceGaps", sequenceGaps)
            put("duplicateRecords", duplicates)
            put("byCategory", JSONObject().apply {
                aggregates.categoryCounts.entries.sortedByDescending { it.value }.forEach { (category, count) ->
                    put(category.id, count)
                }
            })
        })
        put("screens", JSONArray().apply {
            aggregates.screenCounts.entries.sortedByDescending { it.value }.take(20).forEach { (screen, count) ->
                put(JSONObject().put("screen", screen).put("events", count))
            }
        })
        put("startup", JSONObject().apply {
            put("slowestTasks", JSONArray().apply {
                aggregates.startupTasks.entries.sortedByDescending { it.value }.take(10).forEach { (name, ms) ->
                    put(JSONObject().put("name", name).put("ms", ms))
                }
            })
        })
        put("performance", JSONObject().apply {
            put("jankFrames", aggregates.jankFrames)
            put("worstFrameMs", aggregates.worstFrameMs)
            put("suspectedAnrs", aggregates.anrSuspects)
            put("databaseSlowQueries", aggregates.databaseSlowQueries)
            put("imagesDecoded", aggregates.imagesDecoded)
            put("imageFailures", aggregates.imageFailures)
        })
        put("network", JSONObject().apply {
            put("requests", aggregates.network.requests)
            put("failures", aggregates.network.failures)
            put("totalMs", aggregates.network.totalMs.round())
            put("maxMs", aggregates.network.maxMs.round())
            put("bytes", aggregates.network.totalBytes)
        })
        put("playback", JSONObject().apply {
            put("underruns", aggregates.playback.underruns)
            put("loadFailures", aggregates.playback.failures)
            put("playerErrors", aggregates.playback.playerErrors)
            put("transitions", aggregates.playback.transitions)
        })
        put("work", JSONObject().apply { put("failedWorkerStates", aggregates.workerFailures) })
        put("memory", JSONObject().apply {
            put("processes", JSONArray().apply {
                aggregates.memoryByProcess.values.forEach { trend ->
                    put(JSONObject().apply {
                        put("process", trend.process)
                        put("samples", trend.samples)
                        put("firstPssMb", trend.firstPss)
                        put("lastPssMb", trend.lastPss)
                        put("growthMb", trend.growthMb)
                        put("heapPeakMb", trend.maxHeap)
                        put("heapMaxMb", trend.heapMax)
                        put("durationMinutes", trend.durationMinutes.round())
                        put("gcMsDelta", if (trend.firstGcMs >= 0 && trend.lastGcMs >= 0) trend.lastGcMs - trend.firstGcMs else JSONObject.NULL)
                        put("firstSeq", trend.firstSeq)
                        put("lastSeq", trend.lastSeq)
                    })
                }
            })
        })
        put("failureClasses", JSONArray().apply {
            aggregates.failureClasses.entries.sortedByDescending { it.value }.take(20).forEach { (name, count) ->
                put(JSONObject().put("name", name).put("count", count))
            }
        })
    }.toString(2)

    fun environmentJson(environment: ExportEnvironment, session: SessionMeta): String = JSONObject().apply {
        put("schemaVersion", SCHEMA)
        put("exportedAt", Instant.now().toString())
        put("applicationId", environment.applicationId)
        put("appVersion", environment.appVersion)
        put("versionCode", environment.versionCode)
        put("buildType", environment.buildType)
        put("gitCommit", environment.gitCommit ?: "unknown")
        put("device", JSONObject().apply {
            put("manufacturer", environment.manufacturer)
            put("model", environment.model)
            put("name", environment.device)
            put("android", environment.androidRelease)
            put("sdk", environment.sdk)
            put("abi", environment.abi)
            put("ramMb", environment.totalRamMb)
            put("cpuCores", Runtime.getRuntime().availableProcessors())
        })
        put("collector", JSONObject().apply {
            put("version", environment.collectorVersion)
            put("verbosity", environment.verbosity.id)
            put("categories", JSONArray(environment.categories.map { it.id }))
            put("sampling", environment.sampling)
            put("budgetBytes", environment.budgetBytes)
            put("segmentBytes", environment.segmentBytes)
        })
        put("capabilities", JSONObject().apply {
            put("processPss", true)
            put("javaHeap", true)
            put("nativeHeapAllocated", true)
            put("gcStats", true)
            put("processCpuTime", true)
            put("frameMetrics", true)
            put("thermalStatus", environment.sdk >= 29)
            put("thermalHeadroom", environment.sdk >= 30)
            put("processExitReasons", environment.sdk >= 30)
            put("perAppEnergy", false)
        })
        put("missingMeasurements", JSONArray(missingMeasurements))
        put("limitations", JSONArray(limitations))
        put("privacy", privacyJson())
        put("sessionId", session.id)
    }.toString(2)

    fun hotspots(aggregates: DiagnosticExporter.Aggregates): String = JSONObject().apply {
        put("schemaVersion", SCHEMA)
        put("generatedFromRecords", aggregates.totalEvents)
        put("note", "Aggregated from every record in this archive; examples list the seq values to open in the JSONL files.")
        put("operations", JSONArray().apply {
            aggregates.byName.values
                .filter { it.totalMs > 0 || it.count > 0 }
                .sortedByDescending { it.totalMs }
                .take(30)
                .forEach { stat ->
                    put(JSONObject().apply {
                        put("name", stat.name)
                        put("count", stat.count)
                        put("totalMs", stat.totalMs.round())
                        put("maxMs", stat.maxMs.round())
                        put("averageMs", stat.averageMs.round())
                        put("failures", stat.failures)
                        put("bytes", stat.totalBytes)
                        put("firstSeq", stat.firstSeq)
                        put("lastSeq", stat.lastSeq)
                        put("examples", JSONArray(stat.examples))
                    })
                }
        })
        put("slowestRecords", JSONArray().apply {
            aggregates.byName.values
                .filter { it.maxMs > 0 }
                .sortedByDescending { it.maxMs }
                .take(15)
                .forEach { stat ->
                    put(JSONObject().put("name", stat.name).put("maxMs", stat.maxMs.round()).put("seq", stat.examples.firstOrNull() ?: 0))
                }
        })
    }.toString(2)

    fun suspectedLeaks(aggregates: DiagnosticExporter.Aggregates): String = JSONObject().apply {
        put("schemaVersion", SCHEMA)
        put(
            "note",
            "Hypotheses only. Growth is measured between the first and last memory sample of each process " +
                "and is not attributed to any feature without matching records.",
        )
        put("processes", JSONArray().apply {
            aggregates.memoryByProcess.values.forEach { trend ->
                val minutes = trend.durationMinutes
                val perHour = if (minutes > 0) trend.growthMb / (minutes / 60.0) else 0.0
                val reasons = JSONArray()
                if (perHour > 20.0) reasons.put("PSS grew ${perHour.round()} MB/h across ${minutes.round()} minutes")
                if (trend.heapMax > 0 && trend.maxHeap > trend.heapMax * 0.85) reasons.put("heap peak reached 85% of heap limit")
                if (trend.lastHeap > 0 && trend.firstHeap > 0 && trend.lastHeap - trend.firstHeap > 40) {
                    reasons.put("used heap rose ${trend.lastHeap - trend.firstHeap} MB")
                }
                val gcMs = if (trend.firstGcMs >= 0 && trend.lastGcMs >= 0) trend.lastGcMs - trend.firstGcMs else 0
                if (minutes > 5 && gcMs > minutes * 60_000 * 0.02) reasons.put("GC time exceeded 2% of session time")
                put(JSONObject().apply {
                    put("process", trend.process)
                    put("samples", trend.samples)
                    put("firstPssMb", trend.firstPss)
                    put("lastPssMb", trend.lastPss)
                    put("growthMb", trend.growthMb)
                    put("growthMbPerHour", perHour.round())
                    put("minutesObserved", minutes.round())
                    put("heapPeakMb", trend.maxHeap)
                    put("heapMaxMb", trend.heapMax)
                    put("gcMsDelta", gcMs)
                    put("confidence", if (reasons.length() >= 2) "low" else "insufficient")
                    put("reasons", reasons)
                    put("evidence", JSONObject().put("firstSeq", trend.firstSeq).put("lastSeq", trend.lastSeq))
                })
            }
        })
    }.toString(2)

    fun summaryMarkdown(
        session: SessionMeta,
        environment: ExportEnvironment,
        stats: CollectionStats,
        aggregates: DiagnosticExporter.Aggregates,
        eventCount: Long,
        corruptLines: Int,
        sequenceGaps: Int,
        dropped: Long,
    ): String = buildString {
        val endWall = if (session.stoppedWallMs > 0) session.stoppedWallMs else System.currentTimeMillis()
        val durationMinutes = (endWall - session.startedWallMs).coerceAtLeast(0) / 60_000.0
        appendLine("# Inami profiled diagnostics")
        appendLine()
        appendLine("Session `${session.id}` on ${environment.manufacturer} ${environment.model}, " +
            "Android ${environment.androidRelease} (API ${environment.sdk}), build ${environment.appVersion} " +
            "(${environment.buildType}).")
        appendLine()
        appendLine("- Duration: ${durationMinutes.round()} minutes")
        appendLine("- Records: $eventCount across ${session.processCount} process instance(s)")
        appendLine("- Restarts: ${(session.processCount - 1).coerceAtLeast(0)}, crashes: ${session.crashes}, interruptions: ${session.interruptions}")
        appendLine("- Sampling: ${environment.sampling}")
        appendLine("- Session end: ${session.phase.name.lowercase()}")
        appendLine()
        appendLine("## Slowest operations")
        appendLine()
        appendLine("| Operation | Count | Total ms | Max ms | Average ms | Failures |")
        appendLine("| --- | ---: | ---: | ---: | ---: | ---: |")
        aggregates.byName.values.sortedByDescending { it.totalMs }.take(12).forEach { stat ->
            appendLine("| ${stat.name} | ${stat.count} | ${stat.totalMs.round()} | ${stat.maxMs.round()} | ${stat.averageMs.round()} | ${stat.failures} |")
        }
        appendLine()
        appendLine("## UI")
        appendLine()
        appendLine("- Janky frames: ${aggregates.jankFrames}, worst ${aggregates.worstFrameMs.round()} ms")
        appendLine("- Suspected ANRs: ${aggregates.anrSuspects}")
        if (aggregates.slowestStalls.isNotEmpty()) {
            appendLine()
            appendLine("| seq | kind | blocked ms | time |")
            appendLine("| ---: | --- | ---: | --- |")
            aggregates.slowestStalls.sortedByDescending { it.blockedMs }.take(10).forEach { stall ->
                appendLine("| ${stall.seq} | ${stall.kind} | ${stall.blockedMs.round()} | ${Instant.ofEpochMilli(stall.wallMs)} |")
            }
        }
        appendLine()
        appendLine("## Playback")
        appendLine()
        appendLine("- Underruns: ${aggregates.playback.underruns}, load failures: ${aggregates.playback.failures}, " +
            "player errors: ${aggregates.playback.playerErrors}, state transitions: ${aggregates.playback.transitions}")
        appendLine()
        appendLine("## Network")
        appendLine()
        appendLine("- Requests: ${aggregates.network.requests}, failures: ${aggregates.network.failures}, " +
            "max ${aggregates.network.maxMs.round()} ms, ${aggregates.network.totalBytes} bytes")
        appendLine()
        appendLine("## Memory")
        appendLine()
        if (aggregates.memoryByProcess.isEmpty()) {
            appendLine("No memory samples were collected.")
        } else {
            aggregates.memoryByProcess.values.forEach { trend ->
                appendLine("- `${trend.process}`: PSS ${trend.firstPss} -> ${trend.lastPss} MB over " +
                    "${trend.durationMinutes.round()} min (${trend.samples} samples), heap peak ${trend.maxHeap} MB")
            }
        }
        appendLine()
        appendLine("## Errors")
        appendLine()
        if (aggregates.failureClasses.isEmpty()) {
            appendLine("No warning, error or crash records.")
        } else {
            aggregates.failureClasses.entries.sortedByDescending { it.value }.take(12).forEach { (name, count) ->
                appendLine("- $name: $count")
            }
        }
        appendLine()
        appendLine("## Data quality")
        appendLine()
        appendLine("- Dropped queue records: $dropped (bounded queue ${stats.queueCapacity}, flush window ${stats.flushWindowMs} ms)")
        appendLine("- Emergency records: ${stats.emergencyRecords}")
        appendLine("- Repaired segments: ${stats.repairedSegments}, trimmed segments: ${stats.trimmedSegments}")
        appendLine("- Corrupt lines skipped: $corruptLines, sequence gaps: $sequenceGaps")
        appendLine()
        appendLine("## How to read this")
        appendLine()
        appendLine("Every file carries `seq`, ISO wall time, uptime and monotonic nanoseconds. Join a summary row to " +
            "its raw record by `seq` in the JSONL files. Findings are observations; suspected leaks are labelled " +
            "as hypotheses with their evidence seq values.")
        appendLine()
        appendLine("## Known limitations")
        appendLine()
        limitations.forEach { appendLine("- $it") }
    }

    fun manifest(
        session: SessionMeta,
        environment: ExportEnvironment,
        stats: CollectionStats,
        eventCount: Long,
        corruptLines: Int,
        sequenceGaps: Int,
        duplicates: Int,
        files: Map<String, ExportedFile>,
        crashFiles: Int,
        firstWall: Long,
        lastWall: Long,
    ): String = JSONObject().apply {
        put("schemaVersion", SCHEMA)
        put("tool", TOOL)
        put("exportedAt", Instant.now().toString())
        put("checksumAlgorithm", "SHA-256")
        put("session", JSONObject().apply {
            put("id", session.id)
            put("phase", session.phase.name)
            put("startedAt", Instant.ofEpochMilli(session.startedWallMs).toString())
            put("stoppedAt", if (session.stoppedWallMs > 0) Instant.ofEpochMilli(session.stoppedWallMs).toString() else JSONObject.NULL)
            put("firstRecordAt", Instant.ofEpochMilli(firstWall).toString())
            put("lastRecordAt", if (lastWall > 0) Instant.ofEpochMilli(lastWall).toString() else JSONObject.NULL)
            put("endedCleanly", session.phase == SessionPhase.STOPPED)
            put("processes", session.processCount)
            put("restarts", (session.processCount - 1).coerceAtLeast(0))
            put("crashes", session.crashes)
            put("interruptions", session.interruptions)
            put("lastInterruption", session.lastInterruption ?: JSONObject.NULL)
        })
        put("build", JSONObject().apply {
            put("applicationId", environment.applicationId)
            put("version", environment.appVersion)
            put("versionCode", environment.versionCode)
            put("buildType", environment.buildType)
            put("gitCommit", environment.gitCommit ?: "unknown")
        })
        put("device", JSONObject().apply {
            put("manufacturer", environment.manufacturer)
            put("model", environment.model)
            put("name", environment.device)
            put("android", environment.androidRelease)
            put("sdk", environment.sdk)
            put("abi", environment.abi)
            put("ramMb", environment.totalRamMb)
        })
        put("collection", JSONObject().apply {
            put("collectorVersion", environment.collectorVersion)
            put("verbosity", environment.verbosity.id)
            put("categories", JSONArray(environment.categories.map { it.id }))
            put("samplingIntervals", environment.sampling)
            put("storageBudgetBytes", environment.budgetBytes)
            put("segmentBytes", environment.segmentBytes)
            put("queueCapacity", stats.queueCapacity)
            put("flushWindowMs", stats.flushWindowMs)
        })
        put("counts", JSONObject().apply {
            put("events", eventCount)
            put("crashes", session.crashes)
            put("crashSnapshots", crashFiles)
            put("emergencyRecords", stats.emergencyRecords)
            put("droppedEvents", stats.droppedQueue)
            put("repairedSegments", stats.repairedSegments)
            put("trimmedSegments", stats.trimmedSegments)
            put("corruptLines", corruptLines)
            put("sequenceGaps", sequenceGaps)
            put("duplicateRecords", duplicates)
        })
        put("dataLossEstimate", JSONObject().apply {
            put("maxQueueLoss", stats.queueCapacity)
            put("maxFlushWindowMs", stats.flushWindowMs)
            put("droppedEvents", stats.droppedQueue)
            put("note", "A process kill loses at most the pending queue plus one flush window. Gaps are also visible as missing seq values.")
        })
        put("overhead", JSONObject().apply {
            put("collectorWriteBytes", stats.collectorBytes)
            put(
                "note",
                "The collector writes on one low-priority thread, samples periodically and takes no wake lock. " +
                    "A/B overhead against an uninstrumented release build is not measured inside the app.",
            )
        })
        put("missingMeasurements", JSONArray(missingMeasurements))
        put("limitations", JSONArray(limitations))
        put("privacy", privacyJson())
        put("files", JSONArray().apply {
            files.entries.sortedBy { it.key }.forEach { (path, file) ->
                put(JSONObject().apply {
                    put("path", path)
                    put("bytes", file.bytes)
                    put("rows", file.rows)
                    put("sha256", file.sha256)
                })
            }
        })
    }.toString(2)

    private fun privacyJson(): JSONObject = JSONObject().apply {
        put("redactedKeys", "tokens, secrets, passwords, cookies, authorization, API keys, credentials, signatures")
        put("uris", "query string and fragment removed; file and content URIs omitted")
        put("userContent", "titles, artists, albums, lyrics, filenames and media URIs are not recorded")
        put("location", "local only; nothing is uploaded")
        put("inspection", "the archive is a plain ZIP and can be opened before sharing")
    }

    private fun Double.round(): Double =
        if (!isFinite()) 0.0 else String.format(Locale.US, "%.2f", this).toDoubleOrNull() ?: 0.0
}
