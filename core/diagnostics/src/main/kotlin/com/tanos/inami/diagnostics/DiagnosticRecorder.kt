package com.tanos.inami.diagnostics

import android.os.Process
import android.os.SystemClock
import com.tanos.inami.common.diagnostics.PerfDiagnostics
import java.util.concurrent.atomic.AtomicLong

class DiagnosticRecorder {
    private val sequence = AtomicLong(1)
    private val lock = Any()
    private val ring = ArrayDeque<RingEntry>(RING_CAPACITY)

    @Volatile private var store: DiagnosticStore? = null
    @Volatile private var sessionId: String = ""
    @Volatile private var processInstance: String = ""
    @Volatile private var pid: Int = Process.myPid()
    @Volatile private var settings: DiagnosticSettings = DiagnosticSettings()
    @Volatile private var lastRecordWallMs: Long = 0
    @Volatile private var eventsWritten: Long = 0
    @Volatile private var foreground: Boolean = true
    @Volatile private var screen: String = "unknown"

    val isRecording: Boolean get() = store != null

    fun bind(
        store: DiagnosticStore,
        sessionId: String,
        processInstance: String,
        startSequence: Long,
        settings: DiagnosticSettings,
    ) {
        sequence.set(startSequence)
        this.sessionId = sessionId
        this.processInstance = processInstance
        this.settings = settings
        this.store = store
    }

    fun unbind() {
        store = null
    }

    fun updateSettings(settings: DiagnosticSettings) {
        this.settings = settings
    }

    fun updateForeground(foreground: Boolean) {
        this.foreground = foreground
    }

    fun updateScreen(screen: String?) {
        if (!screen.isNullOrBlank()) this.screen = screen
    }

    fun nextSequence(): Long = sequence.get()

    fun record(category: DiagnosticCategory, name: String, severity: Severity, fields: Map<String, String>) {
        val currentStore = store ?: return
        val snapshot = settings
        if (!snapshot.categories.contains(category)) return
        if (severity.rank < snapshot.verbosity.minimumRank) return
        val event = buildEvent(category, name, severity, DiagnosticPrivacy.filter(fields))
        append(currentStore, event)
    }

    fun sinkEvent(kind: String, rawFields: String) {
        val mapping = categorize(kind)
        val snapshot = settings
        if (!snapshot.categories.contains(mapping.category)) return
        val fields = DiagnosticFields.parse(rawFields)
        val severity = mapping.severity(fields)
        if (severity.rank < snapshot.verbosity.minimumRank) return
        if (kind == "image" && snapshot.verbosity != DiagnosticVerbosity.DETAILED) return
        var clean = DiagnosticPrivacy.filter(fields)
        if (kind == "media_load" || kind == "media_load_error") clean = clean - "uri"
        val event = buildEvent(mapping.category, kind, severity, clean)
        append(store ?: return, event)
    }

    fun recordCritical(category: DiagnosticCategory, name: String, severity: Severity, fields: Map<String, String>) {
        val currentStore = store ?: return
        val event = buildEvent(category, name, severity, DiagnosticPrivacy.filter(fields))
        append(currentStore, event)
    }

    fun emergencyRecord(category: DiagnosticCategory, name: String, fields: Map<String, String>): DiagnosticEvent {
        val event = buildEvent(category, name, Severity.CRITICAL, DiagnosticPrivacy.filter(fields))
        store?.writeEmergency(event)
        return event
    }

    fun recentLines(limit: Int = RING_SNAPSHOT): List<String> = synchronized(lock) {
        if (ring.isEmpty()) return emptyList()
        ring.toList().takeLast(limit).map { it.line }
    }

    fun eventCount(): Long = eventsWritten

    private fun append(target: DiagnosticStore, event: DiagnosticEvent) {
        val line = DiagnosticJson.line(event)
        target.enqueue(line)
        eventsWritten++
        lastRecordWallMs = event.wallTimeMs
        synchronized(lock) {
            if (ring.size >= RING_CAPACITY) ring.removeFirst()
            ring.addLast(RingEntry(event.wallTimeMs, event.name, line))
        }
    }

    private fun buildEvent(
        category: DiagnosticCategory,
        name: String,
        severity: Severity,
        fields: Map<String, String>,
    ): DiagnosticEvent {
        val nowWall = System.currentTimeMillis()
        val nowMono = System.nanoTime()
        val merged = LinkedHashMap<String, String>(fields.size + 2)
        merged.putAll(fields)
        merged["screen"] = fields["screen"]?.takeIf { it.isNotBlank() } ?: screen
        merged["fg"] = if (foreground) "1" else "0"
        return DiagnosticEvent(
            seq = sequence.getAndIncrement(),
            sessionId = sessionId,
            processInstance = processInstance,
            pid = pid,
            wallTimeMs = nowWall,
            uptimeMs = SystemClock.elapsedRealtime(),
            monotonicNs = nowMono,
            category = category,
            name = name,
            severity = severity,
            fields = merged,
        )
    }

    private data class RingEntry(val wallMs: Long, val name: String, val line: String)

    private class Mapping(val category: DiagnosticCategory, val severity: (Map<String, String>) -> Severity)

    private fun categorize(kind: String): Mapping = when {
        kind.startsWith("audio_") || kind.startsWith("media_") || kind.startsWith("player") ->
            Mapping(DiagnosticCategory.PLAYBACK) { fields -> if (kind.endsWith("_error") || "error" in fields) Severity.ERROR else Severity.INFO }

        kind.startsWith("http") ->
            Mapping(DiagnosticCategory.NETWORK) { fields ->
                when {
                    "error" in fields -> Severity.WARN
                    (fields["code"]?.toIntOrNull() ?: 0) >= 500 -> Severity.WARN
                    (fields["code"]?.toIntOrNull() ?: 0) >= 400 -> Severity.WARN
                    else -> Severity.INFO
                }
            }

        kind == "slow_query" || kind == "main_thread_query" || kind == "slow_tx" ->
            Mapping(DiagnosticCategory.DATABASE) { Severity.WARN }

        kind == "image" || kind == "image_error" ->
            Mapping(DiagnosticCategory.PERFORMANCE) { if (kind == "image_error") Severity.WARN else Severity.DEBUG }

        kind == "jank" || kind == "frames" || kind == "startup" || kind == "startup_task" ||
            kind == "first_frame" || kind == "first_draw" || kind == "screen" ->
            Mapping(DiagnosticCategory.PERFORMANCE) { fields ->
                val worst = fields["totalMs"]?.toDoubleOrNull() ?: 0.0
                if (kind == "jank" && worst >= SLOW_FRAME_MS) Severity.WARN else Severity.INFO
            }

        kind == "slow_msg" || kind == "stall" ->
            Mapping(DiagnosticCategory.UI) { Severity.WARN }

        kind == "suspected_anr" -> Mapping(DiagnosticCategory.ERRORS) { Severity.ERROR }

        kind == "memory" || kind == "cpu" -> Mapping(DiagnosticCategory.MEMORY) { Severity.INFO }

        kind == "battery" || kind == "thermal" -> Mapping(DiagnosticCategory.BATTERY) { Severity.INFO }

        kind == "storage" || kind == "storage_trimmed" -> Mapping(DiagnosticCategory.STORAGE) { Severity.INFO }

        kind == "lifecycle" || kind == "config" || kind == "trim" || kind == "low_memory" ||
            kind.startsWith("process_") || kind == "previous_exit" ->
            Mapping(DiagnosticCategory.SYSTEM) { if (kind == "low_memory") Severity.WARN else Severity.INFO }

        kind == "work" -> Mapping(DiagnosticCategory.WORK) { fields -> if (fields["state"] == "FAILED") Severity.WARN else Severity.INFO }

        kind == "crash" || kind == "anr" -> Mapping(DiagnosticCategory.ERRORS) { Severity.CRITICAL }

        kind == "session" || kind == "collection" || kind == "collector_overflow" || kind == "collector_issue" ->
            Mapping(DiagnosticCategory.SESSION) { if (kind == "collector_overflow" || kind == "collector_issue") Severity.ERROR else Severity.INFO }

        else -> Mapping(DiagnosticCategory.SYSTEM) { Severity.INFO }
    }

    private companion object {
        const val RING_CAPACITY = 256
        const val RING_SNAPSHOT = 120
        const val SLOW_FRAME_MS = 32.0
    }
}

internal object DiagnosticSink : PerfDiagnostics.DiagnosticSink {
    @Volatile var recorder: DiagnosticRecorder? = null

    override fun onEvent(kind: String, fields: String) {
        recorder?.sinkEvent(kind, fields)
    }
}
