package com.tanos.inami.diagnostics

import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.util.Locale

internal object DiagnosticAnalysis {

    private const val TOOL = "Inami Profiled Diagnostics"
    private const val SCHEMA = 2
    private const val MIN_STEADY_MINUTES = 5.0
    private const val NETWORK_WINDOW_MS = 60_000L
    private const val NETWORK_BURST_MIN_CALLS = 5
    private const val NETWORK_HIGH_RATE_MIN_CALLS = 10

    private val missingMeasurements = listOf(
        "Per-composable recomposition counts: Compose exposes no stable runtime counter; use Perfetto/Compose tracing.",
        "Native allocation call sites: requires heapprofd or a native profiler attached to the device.",
        "Per-app energy in mAh: Android has no public per-app energy API; battery deltas are device context, not attribution.",
        "Screen-off processor scheduling detail: /proc scheduling traces are restricted for non-system apps.",
        "Full ANR traces while the process is dead: only ApplicationExitInfo evidence supplied by Android is available.",
        "Per-request HTTP inside the yt-dlp Python process: the archive records one row per yt-dlp operation; per-request detail needs an external proxy.",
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
        "Memory growth is correlated with the session timeline; it is not proof of a leak. PSS growth can follow cache warm-up, foreground use or a one-time WebView/native runtime load.",
        "`first_frame` records both process age and activity-create latency; a process started earlier by background work makes process age larger than launch latency.",
        "HTTP latency totals in `analysis/network-breakdown.json` exclude long-lived 206 range reads used for streaming media; the overall network maximum and the slowest-operations table still include them.",
        "WebView request rows show host, sanitized path without query, method and main-frame flag; CSV rows use `code=0` and `bytes=0` because WebView does not report status or size, and the breakdown labels their status class `unknown`.",
        "yt-dlp runs its own HTTP stack; one row is recorded per operation (`getInfo`, `getFlatPlaylist`, `download`), not each request inside it.",
        "URL paths are recorded without query or fragment; known content-bearing segments (for example Last.fm artist/track/user slugs and IDs after track/album/artist/playlist/video keys) and long opaque tokens are replaced with `:id`; headers, bodies and query values are never recorded.",
        "Origin is taken from the caller stack or an explicit tag; framework-only, NewPipe-library or synthetic stacks fall back to `coil.image`, `media3.stream`, `newpipe.extractor` or `unknown`.",
        "Inbound requests to Inami's Ktor remote server are not outbound HTTP and are not recorded here.",
        "Failed WebSocket lifecycle rows (`http_ws`) are in `network/failures.jsonl`; `webSocketEvents` and `webSocketFailures` report them separately from `http` request and failure counts.",
        "The runtime starts a new diagnostics session when the installed app build changes, so one session never mixes records from two builds.",
        "Sampling intervals describe foreground cadence; in the background memory and CPU intervals triple and battery/thermal double. Verbosity or category changes apply from the collection record that reports them; the manifest shows settings at export time.",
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
        val endWall = if (session.stoppedWallMs > 0) session.stoppedWallMs else lastWall
        val durationMs = (endWall - session.startedWallMs).coerceAtLeast(0)
        val activeMs = session.processes.sumOf { process ->
            val end = if (process.endedWallMs > 0) process.endedWallMs else endWall
            (end - process.startedWallMs).coerceAtLeast(0)
        }
        put("durationMs", durationMs)
        put("activeDurationMs", activeMs)
        put("inactiveDurationMs", (durationMs - activeMs).coerceAtLeast(0))
        put("firstRecordAt", Instant.ofEpochMilli(firstWall).toString())
        put("lastRecordAt", if (lastWall > 0) Instant.ofEpochMilli(lastWall).toString() else JSONObject.NULL)
        put("builds", buildsJson(session))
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
                    if (process.appVersion.isNotBlank()) {
                        put("build", process.appVersion)
                        put("versionCode", process.versionCode)
                        put("installedAt", if (process.installedAtMs > 0) Instant.ofEpochMilli(process.installedAtMs).toString() else JSONObject.NULL)
                    }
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
            put("firstFrame", JSONObject().apply {
                put("sinceProcessStartMs", aggregates.firstFrameProcessMs ?: JSONObject.NULL)
                put("sinceActivityCreateMs", aggregates.firstFrameActivityMs ?: JSONObject.NULL)
                put("sinceAppCreateMs", aggregates.firstFrameAppMs ?: JSONObject.NULL)
                put("seq", aggregates.firstFrameSeq ?: JSONObject.NULL)
            })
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
            put("streamingResponses", aggregates.network.streamingRequests)
            put("streamingMs", aggregates.network.streamingMs.round())
            put("maxNonStreamingMs", aggregates.network.maxNonStreamingMs.round())
            put("nonStreamingRequests", aggregates.network.nonStreamingRequests)
            put("nonStreamingTotalMs", aggregates.network.nonStreamingTotalMs.round())
            put("circuitOpenRejections", aggregates.network.circuitOpen)
            put("webSocketEvents", aggregates.network.webSocketEvents)
            put("webSocketFailures", aggregates.network.webSocketFailures)
            put("byTransport", JSONObject().apply {
                put("okhttp", aggregates.network.okhttpRequests)
                put("webview", aggregates.network.webviewRequests)
                put("ytdlp", aggregates.network.ytdlpOperations)
            })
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
                        put("peakPssMb", trend.peakPssMb)
                        put("baselinePssMb", trend.baselinePssMb)
                        put("steadyGrowthMb", trend.steadyGrowthMb)
                        put("steadyGrowthMbPerHour", if (trend.steadyMinutes > 0) (trend.steadyGrowthMb / (trend.steadyMinutes / 60.0)).round() else 0.0)
                        put("heapPeakMb", trend.maxHeap)
                        put("heapMaxMb", trend.heapMax)
                        put("durationMinutes", trend.durationMinutes.round())
                        put("nativeFirstMb", trend.firstNative)
                        put("nativeLastMb", trend.lastNative)
                        put("nativeGrowthMb", trend.nativeGrowthMb)
                        put("peakNativeMb", trend.peakNativeMb)
                        put("pssDalvikFirstMb", trend.firstPssDalvik)
                        put("pssDalvikLastMb", trend.lastPssDalvik)
                        put("pssNativeFirstMb", trend.firstPssNative)
                        put("pssNativeLastMb", trend.lastPssNative)
                        put("pssNativeGrowthMb", trend.pssNativeGrowthMb)
                        put("peakPssNativeMb", trend.peakPssNativeMb)
                        put("pssOtherFirstMb", trend.firstPssOther)
                        put("pssOtherLastMb", trend.lastPssOther)
                        put("peakThreads", trend.maxThreads)
                        put("gcMsDelta", trend.gcMsDelta ?: JSONObject.NULL)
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
        put("privacy", if (environment.testers != null) testersPrivacyJson() else privacyJson())
        put("sessionId", session.id)
    }.toString(2)

    fun networkBreakdown(aggregates: DiagnosticExporter.Aggregates): String {
        val network = aggregates.network
        return JSONObject().apply {
            put("schemaVersion", SCHEMA)
            put("generatedFromRecords", aggregates.totalEvents)
            put("note", "Origin is the app caller captured at call start; transport separates OkHttp, WebView and yt-dlp operations. " +
                "Latency totals exclude 206 streaming range reads. Every origin and host group is listed; excess-load totals count every matching group.")
            put("totals", JSONObject().apply {
                put("requests", network.requests)
                put("failures", network.failures)
                put("bytes", network.totalBytes)
                put("okhttpRequests", network.okhttpRequests)
                put("webviewRequests", network.webviewRequests)
                put("ytdlpOperations", network.ytdlpOperations)
                put("streamingRequests", network.streamingRequests)
                put("streamingMs", network.streamingMs.round())
                put("nonStreamingRequests", network.nonStreamingRequests)
                put("nonStreamingTotalMs", network.nonStreamingTotalMs.round())
                put("maxNonStreamingMs", network.maxNonStreamingMs.round())
                put("circuitOpenRejections", network.circuitOpen)
                put("webSocketEvents", network.webSocketEvents)
                put("webSocketFailures", network.webSocketFailures)
                put("originGroups", network.byOrigin.size)
                put("hostGroups", network.byHost.size)
            })
            put("origins", JSONArray().apply {
                network.byOrigin.values.sortedWith(
                    compareByDescending<DiagnosticExporter.NetworkGroup> { it.requests }.thenBy { it.name },
                ).forEach { group ->
                    put(JSONObject().apply {
                        put("origin", group.name)
                        put("module", group.modules.firstOrNull() ?: "unknown")
                        put("requests", group.requests)
                        put("failures", group.failures)
                        put("bytes", group.bytes)
                        put("nonStreamingRequests", group.nonStreamingRequests)
                        put("nonStreamingTotalMs", group.nonStreamingTotalMs.round())
                        put("averageMs", group.averageNonStreamingMs.round())
                        put("maxMs", group.maxNonStreamingMs.round())
                        put("streamingRequests", group.streamingRequests)
                        put("circuitOpen", group.circuitOpen)
                        put("hosts", JSONArray(group.hosts))
                        put("statusCounts", statusCountsJson(group.statusCounts))
                        put("errorClasses", countsJson(group.errorClasses))
                        put("examples", JSONArray(group.examples))
                        put("firstSeq", group.firstSeq)
                        put("lastSeq", group.lastSeq)
                    })
                }
            })
            put("hosts", JSONArray().apply {
                network.byHost.values.sortedWith(
                    compareByDescending<DiagnosticExporter.NetworkGroup> { it.requests }.thenBy { it.name },
                ).forEach { group ->
                    put(JSONObject().apply {
                        put("host", group.name)
                        put("requests", group.requests)
                        put("failures", group.failures)
                        put("bytes", group.bytes)
                        put("nonStreamingRequests", group.nonStreamingRequests)
                        put("nonStreamingTotalMs", group.nonStreamingTotalMs.round())
                        put("averageMs", group.averageNonStreamingMs.round())
                        put("maxMs", group.maxNonStreamingMs.round())
                        put("streamingRequests", group.streamingRequests)
                        put("circuitOpen", group.circuitOpen)
                        put("origins", JSONArray(group.origins))
                        put("statusCounts", statusCountsJson(group.statusCounts))
                        put("errorClasses", countsJson(group.errorClasses))
                        put("examples", JSONArray(group.examples))
                        put("firstSeq", group.firstSeq)
                        put("lastSeq", group.lastSeq)
                    })
                }
            })
            put("excessLoad", JSONObject().apply {
                val circuitOpenGroups = network.calls.filter { it.circuitOpen }.groupBy { it.origin to it.host }
                    .entries.sortedByDescending { it.value.size }
                val bursts = networkBursts(network.calls)
                val highRate = networkHighRateOrigins(network.calls)
                put("thresholds", JSONObject().apply {
                    put("windowSeconds", NETWORK_WINDOW_MS / 1000)
                    put("repeatedMinCalls", NETWORK_BURST_MIN_CALLS)
                    put("highRateMinPerMinute", NETWORK_HIGH_RATE_MIN_CALLS)
                })
                put("circuitOpenGroupsTotal", circuitOpenGroups.size)
                put("circuitOpen", JSONArray().apply {
                    circuitOpenGroups.forEach { (key, calls) ->
                        put(JSONObject().apply {
                            put("origin", key.first)
                            put("host", key.second)
                            put("requests", calls.size)
                            put("examples", JSONArray(calls.take(5).map { it.seq }))
                        })
                    }
                })
                put("repeatedCallsTotal", bursts.size)
                put("repeatedCalls", JSONArray().apply {
                    bursts.forEach { burst ->
                        put(JSONObject().apply {
                            put("method", burst.method)
                            put("host", burst.host)
                            put("path", burst.path)
                            put("total", burst.total)
                            put("maxInWindow", burst.maxInWindow)
                            put("windowSeconds", NETWORK_WINDOW_MS / 1000)
                            put("origins", JSONArray(burst.origins))
                            put("examples", JSONArray(burst.examples))
                        })
                    }
                })
                put("highRateOriginsTotal", highRate.size)
                put("highRateOrigins", JSONArray().apply {
                    highRate.forEach { rate ->
                        put(JSONObject().apply {
                            put("origin", rate.origin)
                            put("maxPerMinute", rate.maxInWindow)
                            put("total", rate.total)
                            put("examples", JSONArray(rate.examples))
                        })
                    }
                })
            })
        }.toString(2)
    }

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
                    put(JSONObject().put("name", stat.name).put("maxMs", stat.maxMs.round()).put("seq", stat.maxSeq))
                }
        })
    }.toString(2)

    fun suspectedLeaks(aggregates: DiagnosticExporter.Aggregates): String = JSONObject().apply {
        put("schemaVersion", SCHEMA)
        put(
            "note",
            "Hypotheses only. Growth is measured between the first and last memory sample of each process " +
                "and is not attributed to any feature without matching records. PSS is split into dalvik, native and other; " +
                "a one-time WebView or native runtime load can raise native memory without a leak.",
        )
        put("processes", JSONArray().apply {
            aggregates.memoryByProcess.values.forEach { trend ->
                val minutes = trend.durationMinutes
                val perHour = if (minutes > 0) trend.growthMb / (minutes / 60.0) else 0.0
                val steadyMinutes = trend.steadyMinutes
                val steadyPerHour = if (steadyMinutes > 0) trend.steadyGrowthMb / (steadyMinutes / 60.0) else 0.0
                val reasons = JSONArray()
                if (trend.baselineWall > 0 && steadyMinutes >= MIN_STEADY_MINUTES && steadyPerHour > 20.0) {
                    reasons.put("PSS grew ${steadyPerHour.round()} MB/h after a 1 min warm-up across ${steadyMinutes.round()} minutes; cache warm-up or foreground use can produce this without a leak")
                }
                if (trend.heapMax > 0 && trend.maxHeap > trend.heapMax * 0.85) reasons.put("heap peak reached 85% of heap limit")
                if (trend.lastHeap > 0 && trend.firstHeap > 0 && trend.lastHeap - trend.firstHeap > 40) {
                    reasons.put("used heap rose ${trend.lastHeap - trend.firstHeap} MB")
                }
                if (trend.pssNativeGrowthMb >= 64) {
                    reasons.put("native PSS rose ${trend.pssNativeGrowthMb} MB from first to last sample (peak ${trend.peakPssNativeMb} MB)")
                } else if (trend.nativeGrowthMb >= 64) {
                    reasons.put("native heap rose ${trend.nativeGrowthMb} MB from first to last sample (peak ${trend.peakNativeMb} MB); a one-time WebView or native runtime load can cause this")
                }
                if (trend.baselinePssMb > 0 && trend.peakPssMb >= trend.baselinePssMb * 1.5) {
                    val ratio = String.format(Locale.US, "%.1f", trend.peakPssMb.toDouble() / trend.baselinePssMb)
                    reasons.put("peak PSS ${trend.peakPssMb} MB is ${ratio}x the post-warm-up baseline ${trend.baselinePssMb} MB")
                }
                val gcMs = trend.gcMsDelta
                if (gcMs != null && minutes > 5 && gcMs > minutes * 60_000 * 0.02) {
                    reasons.put("GC time exceeded 2% of session time")
                }
                put(JSONObject().apply {
                    put("process", trend.process)
                    put("samples", trend.samples)
                    put("firstPssMb", trend.firstPss)
                    put("lastPssMb", trend.lastPss)
                    put("growthMb", trend.growthMb)
                    put("growthMbPerHour", perHour.round())
                    put("peakPssMb", trend.peakPssMb)
                    put("baselinePssMb", trend.baselinePssMb)
                    put("steadyGrowthMb", trend.steadyGrowthMb)
                    put("steadyGrowthMbPerHour", steadyPerHour.round())
                    put("minutesObserved", minutes.round())
                    put("nativeFirstMb", trend.firstNative)
                    put("nativeLastMb", trend.lastNative)
                    put("nativeGrowthMb", trend.nativeGrowthMb)
                    put("peakNativeMb", trend.peakNativeMb)
                    put("pssDalvikFirstMb", trend.firstPssDalvik)
                    put("pssDalvikLastMb", trend.lastPssDalvik)
                    put("pssNativeFirstMb", trend.firstPssNative)
                    put("pssNativeLastMb", trend.lastPssNative)
                    put("pssNativeGrowthMb", trend.pssNativeGrowthMb)
                    put("peakPssNativeMb", trend.peakPssNativeMb)
                    put("pssOtherFirstMb", trend.firstPssOther)
                    put("pssOtherLastMb", trend.lastPssOther)
                    put("peakThreads", trend.maxThreads)
                    put("heapPeakMb", trend.maxHeap)
                    put("heapMaxMb", trend.heapMax)
                    put("gcMsDelta", gcMs ?: JSONObject.NULL)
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
        val activeMinutes = session.processes.sumOf { process ->
            val end = if (process.endedWallMs > 0) process.endedWallMs else endWall
            (end - process.startedWallMs).coerceAtLeast(0)
        } / 60_000.0
        val inactiveMinutes = (durationMinutes - activeMinutes).coerceAtLeast(0.0)
        appendLine("# Inami profiled diagnostics")
        appendLine()
        appendLine("Session `${session.id}` on ${environment.manufacturer} ${environment.model}, " +
            "Android ${environment.androidRelease} (API ${environment.sdk}), build ${environment.appVersion} " +
            "(${environment.buildType}).")
        appendLine()
        appendLine("- Wall span: ${durationMinutes.round()} minutes (process time ${activeMinutes.round()} min, without a running process ${inactiveMinutes.round()} min)")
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
        if (aggregates.network.streamingRequests > 0) {
            appendLine()
            appendLine("The `http` row excludes ${aggregates.network.streamingRequests} partial-content (206) range reads that " +
                "stayed open while media streamed; their transfer time is listed under Network and in the network breakdown.")
        }
        appendLine()
        appendLine("## Startup")
        appendLine()
        if (aggregates.startupTasks.isEmpty()) {
            appendLine("No startup or first-draw records in this session.")
        } else {
            aggregates.startupTasks.entries.sortedByDescending { it.value }.take(10).forEach { (name, ms) ->
                appendLine("- $name: ${ms.round()} ms")
            }
        }
        val firstFrameProcess = aggregates.firstFrameProcessMs
        val firstFrameActivity = aggregates.firstFrameActivityMs
        if (firstFrameProcess != null || firstFrameActivity != null) {
            appendLine()
            if (firstFrameActivity != null) {
                appendLine("- First frame after activity create: ${firstFrameActivity.round()} ms")
            }
            if (firstFrameProcess != null) {
                appendLine("- First frame after process start: ${firstFrameProcess.round()} ms (process age; includes any background pre-start)")
            }
            if (firstFrameActivity != null && firstFrameProcess != null && firstFrameProcess - firstFrameActivity > 1_000) {
                appendLine("- The process was already alive before the activity was created; process age is not launch latency.")
            }
        }
        appendLine()
        appendLine("## Process instances")
        appendLine()
        if (session.processes.isEmpty()) {
            appendLine("No process instance was recorded.")
        } else {
            session.processes.forEach { process ->
                val ended = if (process.endedWallMs > 0) Instant.ofEpochMilli(process.endedWallMs).toString() else "active"
                val build = if (process.appVersion.isNotBlank()) " [${process.appVersion} (${process.versionCode})]" else ""
                appendLine("- `${process.id}` (pid ${process.pid})$build: ${Instant.ofEpochMilli(process.startedWallMs)} to $ended (${process.end.name.lowercase()})")
            }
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
            "max ${aggregates.network.maxMs.round()} ms (without 206 range reads), ${aggregates.network.totalBytes} bytes")
        if (aggregates.network.streamingRequests > 0) {
            appendLine("- Streaming range reads (206): ${aggregates.network.streamingRequests}, " +
                "${aggregates.network.streamingMs.round()} ms in total; largest other response " +
                "${aggregates.network.maxNonStreamingMs.round()} ms")
        }
        appendLine("- By transport: OkHttp ${aggregates.network.okhttpRequests}, WebView ${aggregates.network.webviewRequests}, " +
            "yt-dlp operations ${aggregates.network.ytdlpOperations}")
        if (aggregates.network.webSocketEvents > 0) {
            appendLine("- WebSocket events: ${aggregates.network.webSocketEvents}, failures: ${aggregates.network.webSocketFailures}; " +
                "failed rows are in `network/failures.jsonl` and are not part of the HTTP request counts")
        }
        appendLine("- Non-streaming OkHttp calls: ${aggregates.network.nonStreamingRequests}, total " +
            "${aggregates.network.nonStreamingTotalMs.round()} ms, max ${aggregates.network.maxNonStreamingMs.round()} ms; " +
            "circuit-open rejections: ${aggregates.network.circuitOpen}")
        if (aggregates.network.byOrigin.isNotEmpty()) {
            appendLine()
            appendLine("### Network by origin")
            appendLine()
            appendLine("| Origin | Module | Requests | Failures | Bytes | Average ms | Max ms |")
            appendLine("| --- | --- | ---: | ---: | ---: | ---: | ---: |")
            val origins = aggregates.network.byOrigin.values.sortedWith(
                compareByDescending<DiagnosticExporter.NetworkGroup> { it.requests }.thenByDescending { it.failures },
            )
            origins.take(8).forEach { group ->
                appendLine("| ${group.name} | ${group.modules.firstOrNull() ?: "unknown"} | ${group.requests} | " +
                    "${group.failures} | ${group.bytes} | ${group.averageNonStreamingMs.round()} | ${group.maxNonStreamingMs.round()} |")
            }
            if (origins.size > 8) {
                appendLine()
                appendLine("_Showing top 8 of ${origins.size} origins by request count; all origins are in `analysis/network-breakdown.json`._")
            }
        }
        if (aggregates.network.byHost.isNotEmpty()) {
            appendLine()
            appendLine("### Network by host")
            appendLine()
            appendLine("| Host | Requests | Failures | Bytes | Max ms | Origins |")
            appendLine("| --- | ---: | ---: | ---: | ---: | --- |")
            val hosts = aggregates.network.byHost.values.sortedWith(
                compareByDescending<DiagnosticExporter.NetworkGroup> { it.requests }.thenByDescending { it.failures },
            )
            hosts.take(8).forEach { group ->
                appendLine("| ${group.name} | ${group.requests} | ${group.failures} | ${group.bytes} | " +
                    "${group.maxNonStreamingMs.round()} | ${group.origins.take(3).joinToString(", ").ifBlank { "unknown" }} |")
            }
            if (hosts.size > 8) {
                appendLine()
                appendLine("_Showing top 8 of ${hosts.size} hosts by request count; all hosts are in `analysis/network-breakdown.json`._")
            }
        }
        val excessLoad = networkExcessSummary(aggregates.network)
        if (excessLoad.lines.isNotEmpty()) {
            appendLine()
            appendLine("### Possible excess load")
            appendLine()
            excessLoad.lines.forEach { appendLine("- $it") }
            appendLine()
            appendLine(
                "_Full lists are in `analysis/network-breakdown.json`: ${excessLoad.circuitOpenGroups} circuit-open groups, " +
                    "${excessLoad.repeatedGroups} repeated-call groups and ${excessLoad.highRateOrigins} high-rate origins. " +
                    "At most 5 circuit-open entries, 5 repeated-call entries and 5 high-rate origins are shown above._",
            )
        }
        appendLine()
        appendLine("## Memory")
        appendLine()
        if (aggregates.memoryByProcess.isEmpty()) {
            appendLine("No memory samples were collected.")
        } else {
            aggregates.memoryByProcess.values.forEach { trend ->
                appendLine("- `${trend.process}`: PSS ${trend.firstPss} -> ${trend.lastPss} MB over " +
                    "${trend.durationMinutes.round()} min (${trend.samples} samples), peak PSS ${trend.peakPssMb} MB, heap peak ${trend.maxHeap} MB")
                appendLine("- Native heap ${trend.firstNative} -> ${trend.lastNative} MB (peak ${trend.peakNativeMb} MB), peak threads ${trend.maxThreads}, " +
                    "GC time during session ${trend.gcMsDelta?.let { "$it ms" } ?: "unavailable"}")
                if (trend.firstPssNative >= 0) {
                    appendLine("- PSS split: dalvik ${trend.firstPssDalvik} -> ${trend.lastPssDalvik} MB, " +
                        "native ${trend.firstPssNative} -> ${trend.lastPssNative} MB (peak ${trend.peakPssNativeMb} MB), " +
                        "other ${trend.firstPssOther} -> ${trend.lastPssOther} MB")
                }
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
            put("builds", buildsJson(session))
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
        put("privacy", if (environment.testers != null) testersPrivacyJson() else privacyJson())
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

    private fun testersPrivacyJson(): JSONObject = JSONObject().apply {
        put("included", "song names, the library database, screenshots of Inami, taps, the app log, settings and account names")
        put("leftOut", "passwords, tokens, cookies, API keys, full links and e-mail addresses in the log; screenshots of sign-in pages and password fields")
        put("location", "local only; nothing is uploaded")
    }

    private fun privacyJson(): JSONObject = JSONObject().apply {
        put("redactedKeys", "tokens, secrets, passwords, cookies, authorization, API keys, credentials, signatures")
        put("uris", "query string and fragment removed; content-bearing path segments and long opaque tokens replaced with `:id`; file and content URIs omitted")
        put("userContent", "titles, artists, albums, lyrics, filenames and media URIs are not read from app data; URL content segments and long opaque tokens are replaced with `:id`")
        put("network", "HTTP rows record host, sanitized URL path without query or fragment (`:id` replaces content slugs/IDs and long opaque tokens), method, caller origin and timings; headers and bodies are never recorded")
        put("location", "local only; nothing is uploaded")
        put("inspection", "the archive is a plain ZIP and can be opened before sharing")
    }

    private data class RepeatedGroup(
        val method: String,
        val host: String,
        val path: String,
        val total: Int,
        val maxInWindow: Int,
        val origins: List<String>,
        val examples: List<Long>,
    )

    private data class RateGroup(
        val origin: String,
        val total: Int,
        val maxInWindow: Int,
        val examples: List<Long>,
    )

    private class WindowPeak<T>(val count: Int, val calls: List<T>)

    private fun <T> peakWindow(sorted: List<T>, time: (T) -> Long): WindowPeak<T> {
        if (sorted.isEmpty()) return WindowPeak(0, emptyList())
        var left = 0
        var bestCount = 0
        var bestStart = 0
        for (right in sorted.indices) {
            while (time(sorted[right]) - time(sorted[left]) > NETWORK_WINDOW_MS) left++
            val count = right - left + 1
            if (count > bestCount) {
                bestCount = count
                bestStart = left
            }
        }
        return WindowPeak(bestCount, sorted.subList(bestStart, (bestStart + bestCount).coerceAtMost(sorted.size)))
    }

    private fun networkBursts(calls: List<DiagnosticExporter.NetworkCall>): List<RepeatedGroup> {
        if (calls.isEmpty()) return emptyList()
        val out = ArrayList<RepeatedGroup>()
        calls.groupBy { Triple(it.method, it.host, it.path) }.forEach { (key, group) ->
            if (key.first.isBlank() || key.third.isBlank()) return@forEach
            val sorted = group.sortedBy { it.wallTimeMs }
            val peak = peakWindow(sorted) { it.wallTimeMs }
            if (peak.count >= NETWORK_BURST_MIN_CALLS) {
                out += RepeatedGroup(
                    method = key.first,
                    host = key.second,
                    path = key.third,
                    total = sorted.size,
                    maxInWindow = peak.count,
                    origins = sorted.map { it.origin }.distinct(),
                    examples = peak.calls.take(5).map { it.seq },
                )
            }
        }
        return out.sortedWith(compareByDescending<RepeatedGroup> { it.maxInWindow }.thenByDescending { it.total })
    }

    private fun networkHighRateOrigins(calls: List<DiagnosticExporter.NetworkCall>): List<RateGroup> =
        calls.groupBy { it.origin }.mapNotNull { (origin, group) ->
            val sorted = group.sortedBy { it.wallTimeMs }
            val peak = peakWindow(sorted) { it.wallTimeMs }
            if (peak.count >= NETWORK_HIGH_RATE_MIN_CALLS) {
                RateGroup(origin, sorted.size, peak.count, peak.calls.take(5).map { it.seq })
            } else {
                null
            }
        }.sortedByDescending { it.maxInWindow }

    private data class ExcessSummary(
        val lines: List<String>,
        val circuitOpenGroups: Int,
        val repeatedGroups: Int,
        val highRateOrigins: Int,
    )

    private fun networkExcessSummary(network: DiagnosticExporter.NetworkTotals): ExcessSummary {
        val out = ArrayList<String>()
        val circuitOpen = network.calls.filter { it.circuitOpen }.groupBy { it.origin to it.host }
            .entries.sortedByDescending { it.value.size }
        circuitOpen.take(5).forEach { (key, calls) ->
            out += "${calls.size} calls from ${key.first} to ${key.second} were rejected by an open circuit " +
                "(seq ${calls.take(5).joinToString(",") { it.seq.toString() }})"
        }
        val bursts = networkBursts(network.calls)
        bursts.take(5).forEach { burst ->
            out += "${burst.method} ${burst.host}${burst.path} repeated ${burst.maxInWindow} times in 60 s " +
                "(${burst.total} total; origins: ${burst.origins.joinToString(", ")}; seq ${burst.examples.joinToString(",")})"
        }
        val highRate = networkHighRateOrigins(network.calls)
        highRate.take(5).forEach { rate ->
            out += "${rate.origin} made ${rate.maxInWindow} requests in 60 s " +
                "(${rate.total} total; seq ${rate.examples.joinToString(",")})"
        }
        return ExcessSummary(out, circuitOpen.size, bursts.size, highRate.size)
    }

    private fun buildsJson(session: SessionMeta): JSONArray = JSONArray().apply {
        session.processes
            .filter { it.appVersion.isNotBlank() }
            .map { Triple(it.appVersion, it.versionCode, it.installedAtMs) }
            .distinct()
            .forEach { (version, code, installedAt) ->
                put(JSONObject().apply {
                    put("appVersion", version)
                    put("versionCode", code)
                    put("installedAt", if (installedAt > 0) Instant.ofEpochMilli(installedAt).toString() else JSONObject.NULL)
                })
            }
    }

    private fun statusCountsJson(counts: Map<String, Long>): JSONObject = JSONObject().apply {
        val order = listOf("2xx", "3xx", "4xx", "5xx", "unknown", "0", "circuit_open", "other")
        order.forEach { key -> if (counts.containsKey(key)) put(key, counts.getValue(key)) }
        counts.keys.filter { it !in order }.sorted().forEach { key -> put(key, counts.getValue(key)) }
    }

    private fun countsJson(counts: Map<String, Long>): JSONObject = JSONObject().apply {
        counts.entries.sortedByDescending { it.value }.forEach { (key, value) -> put(key, value) }
    }

    private fun Double.round(): Double =
        if (!isFinite()) 0.0 else String.format(Locale.US, "%.2f", this).toDoubleOrNull() ?: 0.0
}
