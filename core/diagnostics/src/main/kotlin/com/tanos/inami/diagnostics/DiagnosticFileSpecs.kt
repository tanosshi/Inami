package com.tanos.inami.diagnostics

internal class CsvSpec(
    val path: String,
    val headers: List<String>,
    val accepts: (DiagnosticEvent) -> Boolean,
    val row: (DiagnosticEvent) -> List<String?>,
)

internal class JsonlSpec(val path: String, val accepts: (DiagnosticEvent) -> Boolean)

private fun DiagnosticEvent.value(key: String): String = fields[key].orEmpty()

// The privacy filter drops the user-file `path` key; HTTP rows use `httpPath` for the URL path without query.
private fun DiagnosticEvent.httpPath(): String =
    fields["httpPath"]?.takeIf { it.isNotBlank() && it != DiagnosticPrivacy.OMITTED }
        ?: fields["path"]?.takeIf { it.isNotBlank() && it != DiagnosticPrivacy.OMITTED }.orEmpty()

private fun DiagnosticEvent.i(key: String): String = fields[key]?.toIntOrNull()?.toString().orEmpty()

private fun DiagnosticEvent.time(): String = DiagnosticJson.isoTime(wallTimeMs)

internal object CsvSpecs {
    fun all(): List<CsvSpec> = listOf(
        CsvSpec(
            path = "performance/frame-timings.csv",
            headers = listOf(
                "seq", "time", "up_ms", "screen", "total_ms", "deadline_ms", "delay_ms", "input_ms",
                "anim_ms", "layout_ms", "draw_ms", "sync_ms", "commands_ms", "swap_ms", "gpu_ms", "dropped_reports",
            ),
            accepts = { it.name == "jank" },
            row = { event ->
                listOf(
                    event.seq.toString(), event.time(), event.uptimeMs.toString(), event.value("screen"), event.value("totalMs"),
                    event.value("deadlineMs"), event.value("delay"), event.value("input"),
                    event.value("anim"), event.value("layout"), event.value("draw"), event.value("sync"),
                    event.value("commands"), event.value("swap"), event.value("gpu"), event.value("droppedReports"),
                )
            },
        ),
        CsvSpec(
            path = "performance/frame-summary.csv",
            headers = listOf("seq", "time", "screen", "frames", "janky", "worst_ms", "seconds"),
            accepts = { it.name == "frames" },
            row = { event ->
                listOf(
                    event.seq.toString(), event.time(), event.value("screen"), event.value("n"), event.value("jank"),
                    event.value("worstMs"), event.value("seconds"),
                )
            },
        ),
        CsvSpec(
            path = "performance/startup-and-navigation.csv",
            headers = listOf(
                "seq", "time", "type", "name", "ms", "outcome", "detail",
                "since_process_start_ms", "since_activity_create_ms", "since_app_create_ms",
            ),
            accepts = {
                it.name in setOf(
                    "startup_task", "first_frame", "first_draw", "screen", "startup", "app_create", "activity_create",
                )
            },
            row = { event ->
                when (event.name) {
                    "startup_task" -> listOf(
                        event.seq.toString(), event.time(), "startup_task", event.value("name"), event.value("ms"),
                        event.value("outcome"), "", "", "", "",
                    )

                    "first_frame" -> listOf(
                        event.seq.toString(), event.time(), "first_frame", "first_frame",
                        event.value("sinceActivityCreateMs").takeIf { it.isNotEmpty() && it != "-1" }
                            ?: event.value("sinceProcessStartMs"),
                        "", "process_start_ms=${event.value("sinceProcessStartMs")} app_create_ms=${event.value("sinceAppCreateMs")}",
                        event.value("sinceProcessStartMs"), event.value("sinceActivityCreateMs"), event.value("sinceAppCreateMs"),
                    )

                    "first_draw" -> listOf(
                        event.seq.toString(), event.time(), "first_draw", "first_draw", event.value("totalMs"), "", "",
                        "", "", "",
                    )

                    "screen" -> listOf(
                        event.seq.toString(), event.time(), "screen", event.value("name"), "", "", event.value("from"),
                        "", "", "",
                    )

                    "app_create", "activity_create" -> listOf(
                        event.seq.toString(), event.time(), event.name, event.name, event.value("sinceProcessStartMs"),
                        "", "sinceAppCreateMs=${event.value("sinceAppCreateMs")}",
                        event.value("sinceProcessStartMs"), "", event.value("sinceAppCreateMs"),
                    )

                    else -> listOf(
                        event.seq.toString(), event.time(), "process", event.value("device"), "", "",
                        "sdk=${event.value("sdk")} pid=${event.value("pid")}", "", "", "",
                    )
                }
            },
        ),
        CsvSpec(
            path = "performance/cpu-memory-samples.csv",
            headers = listOf(
                "seq", "time", "process", "kind", "heap_used_mb", "heap_max_mb", "native_heap_mb", "pss_mb",
                "pss_dalvik_mb", "pss_native_mb", "pss_other_mb",
                "gc_count", "gc_ms", "blocking_gc", "threads", "cpu_percent", "foreground",
            ),
            accepts = { it.name == "cpu" || (it.name == "memory" && !it.fields.containsKey("gcs")) },
            row = { event ->
                listOf(
                    event.seq.toString(), event.time(), event.processInstance, event.name, event.value("heapUsedMb"),
                    event.value("heapMaxMb"), event.value("nativeHeapMb"), event.value("pssMb"),
                    event.value("pssDalvikMb"), event.value("pssNativeMb"), event.value("pssOtherMb"),
                    event.value("gcCount"), event.value("gcMs"), event.value("blockingGc"),
                    event.value("threads"), event.value("cpuPercent"), event.value("fg"),
                )
            },
        ),
        CsvSpec(
            path = "performance/activity-memory-samples.csv",
            headers = listOf(
                "seq", "time", "process", "heap_used_mb", "heap_max_mb", "threads", "gc_delta_ms",
                "gc_delta_count", "blocking_gc_total", "screen", "foreground",
            ),
            accepts = { it.name == "activity_memory" || (it.name == "memory" && it.fields.containsKey("gcs")) },
            row = { event ->
                listOf(
                    event.seq.toString(), event.time(), event.processInstance, event.value("heapUsedMb"),
                    event.value("heapMaxMb"), event.value("threads"), event.value("gcMs"), event.value("gcs"),
                    event.value("blockingGcTotal"), event.value("screen"), event.value("fg"),
                )
            },
        ),
        CsvSpec(
            path = "performance/image-timings.csv",
            headers = listOf("seq", "time", "ms", "fetch_ms", "decode_ms", "source", "size", "bytes", "loader", "screen"),
            accepts = { it.name == "image" },
            row = { event ->
                listOf(
                    event.seq.toString(), event.time(), event.value("ms"), event.value("fetchMs"),
                    event.value("decodeMs"), event.value("source"), event.value("size"), event.value("bytes"),
                    event.value("loader"), event.value("screen"),
                )
            },
        ),
        CsvSpec(
            path = "performance/library-scans.csv",
            headers = listOf("seq", "time", "ms", "items", "existing", "added", "updated", "removed", "remove_missing"),
            accepts = { it.name == "scan" },
            row = { event ->
                listOf(
                    event.seq.toString(), event.time(), event.value("ms"), event.value("items"),
                    event.value("existing"), event.value("added"), event.value("updated"), event.value("removed"),
                    event.value("removeMissing"),
                )
            },
        ),
        CsvSpec(
            path = "database/slow-queries.csv",
            headers = listOf("seq", "time", "kind", "ms", "main", "rows", "thread", "screen", "sql"),
            accepts = { it.name in setOf("slow_query", "main_thread_query", "slow_tx") },
            row = { event ->
                val main = event.value("main").ifEmpty { if (event.name == "main_thread_query") "true" else "" }
                listOf(
                    event.seq.toString(), event.time(), event.name, event.value("ms"), main, event.value("rows"),
                    event.value("thread"), event.value("screen"), event.value("sql"),
                )
            },
        ),
        CsvSpec(
            path = "battery/battery-timeline.csv",
            headers = listOf(
                "seq", "time", "level_pct", "status", "plugged", "temperature_c", "voltage_mv",
                "current_ua", "power_save", "screen_on", "avail_mem_mb", "heap_used_mb", "foreground",
            ),
            accepts = { it.name == "battery" },
            row = { event ->
                listOf(
                    event.seq.toString(), event.time(), event.value("levelPct"), event.value("status"), event.value("plugged"),
                    event.value("temperatureC"), event.value("voltageMv"), event.value("currentUa"),
                    event.value("powerSave"), event.value("screenOn"), event.value("availMemMb"),
                    event.value("heapUsedMb"), event.value("fg"),
                )
            },
        ),
        CsvSpec(
            path = "battery/thermal-timeline.csv",
            headers = listOf("seq", "time", "kind", "status", "level", "headroom"),
            accepts = { it.name == "thermal" || it.name == "thermal_change" },
            row = { event ->
                listOf(
                    event.seq.toString(), event.time(), event.name, event.value("thermalStatus"),
                    event.value("thermalLevel"), event.value("headroom"),
                )
            },
        ),
        CsvSpec(
            path = "playback/buffering-and-underruns.csv",
            headers = listOf(
                "seq", "time", "kind", "player", "ms", "buffer_ms", "since_last_feed_ms", "bytes", "data_type", "error",
            ),
            accepts = { it.name in setOf("audio_underrun", "audio_sink_error", "media_load", "media_load_error", "player_error") },
            row = { event ->
                listOf(
                    event.seq.toString(), event.time(), event.name, event.value("player"), event.value("ms"),
                    event.value("bufferMs"), event.value("sinceLastFeedMs"), event.value("bytes"),
                    event.value("dataType"), event.value("error"),
                )
            },
        ),
        CsvSpec(
            path = "playback/transitions.csv",
            headers = listOf("seq", "time", "kind", "player", "state", "detail"),
            accepts = {
                it.name in setOf("playback_state", "playback_is_playing", "playback_suppression", "audio_focus")
            },
            row = { event ->
                listOf(
                    event.seq.toString(), event.time(), event.name, event.value("player"), event.value("state"),
                    event.value("reason").ifEmpty { event.value("detail") },
                )
            },
        ),
        CsvSpec(
            path = "network/request-timings.csv",
            headers = listOf(
                "seq", "time", "ms", "ttfb_ms", "connect_ms", "code", "bytes", "method", "host", "path", "error",
                "origin", "module", "transport", "screen_start", "protocol", "dns_ms", "tls_ms", "request_ms",
                "sent_bytes", "exchanges", "cache", "main", "operation", "outcome",
            ),
            accepts = { it.name == "http" },
            row = { event ->
                listOf(
                    event.seq.toString(), event.time(), event.value("ms"), event.value("ttfbMs"), event.value("connectMs"),
                    event.value("code"), event.value("bytes"), event.value("method"), event.value("host"),
                    event.httpPath(), event.value("error"),
                    event.value("origin").ifEmpty { "unknown" }, event.value("module").ifEmpty { "unknown" },
                    event.value("transport").ifEmpty { "okhttp" },
                    event.value("screenStart").ifEmpty { event.value("screen") },
                    event.value("protocol"), event.value("dnsMs"), event.value("tlsMs"), event.value("requestMs"),
                    event.value("sentBytes"), event.value("exchanges"), event.value("cache"),
                    event.value("main"), event.value("operation"), event.value("outcome"),
                )
            },
        ),
        CsvSpec(
            path = "system/storage-and-resource-events.csv",
            headers = listOf("seq", "time", "kind", "available_mb", "total_mb", "low_storage", "detail"),
            accepts = {
                it.name in setOf("storage", "storage_trimmed", "collector_overflow", "collector_issue")
            },
            row = { event ->
                listOf(
                    event.seq.toString(), event.time(), event.name, event.value("availableMb"), event.value("totalMb"),
                    event.value("lowStorage"),
                    listOf("droppedSoFar", "queueCapacity", "segments", "reason")
                        .mapNotNull { key -> event.fields[key]?.let { "$key=$it" } }
                        .joinToString(" "),
                )
            },
        ),
    )
}

internal object JsonSpecs {
    private val playback: (DiagnosticEvent) -> Boolean = {
        it.category == DiagnosticCategory.PLAYBACK ||
            it.name.startsWith("audio_") || it.name.startsWith("media_") || it.name.startsWith("player") ||
            it.name.startsWith("playback_")
    }

    fun all(): List<JsonlSpec> = listOf(
        JsonlSpec("performance/main-thread-stalls.jsonl") {
            it.name in setOf("slow_msg", "stall", "stall_recovered", "suspected_anr")
        },
        JsonlSpec("errors/anr-and-stall-events.jsonl") { it.name == "suspected_anr" || it.name == "stall" },
        JsonlSpec("errors/exceptions.jsonl") {
            it.category == DiagnosticCategory.ERRORS || it.name == "crash" || it.name.endsWith("_error") ||
                (it.severity.rank >= Severity.WARN.rank && it.name !in setOf("jank", "frames", "slow_query", "slow_tx"))
        },
        JsonlSpec("playback/playback-events.jsonl", playback),
        JsonlSpec("playback/online-lookups.jsonl") { it.name.startsWith("stream_") },
        JsonlSpec("network/failures.jsonl") {
            (it.name == "http" && (it.fields.containsKey("error") || (it.fields["code"]?.toIntOrNull() ?: 0) >= 400)) ||
                (it.name == "http_ws" && (it.fields["state"] == "failed" || it.fields.containsKey("error")))
        },
        JsonlSpec("network/websockets.jsonl") { it.name == "http_ws" },
        JsonlSpec("battery/background-work.jsonl") {
            it.name == "work" || it.name == "process_foreground" || it.name == "process_background" || it.name == "trim"
        },
        JsonlSpec("performance/home-events.jsonl") {
            it.name == "home_sections" || it.name == "home_compose" || it.name == "home_scroll"
        },
        JsonlSpec("system/lifecycle-events.jsonl") {
            it.name in setOf(
                "lifecycle", "config", "trim", "low_memory", "process_foreground", "process_background",
                "previous_exit", "session", "collection", "process_resumed", "process_interrupted",
                "process_start",
            )
        },
    )
}
