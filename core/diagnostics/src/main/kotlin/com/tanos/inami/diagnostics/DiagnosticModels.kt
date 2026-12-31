package com.tanos.inami.diagnostics

import java.time.Instant
import java.util.Locale

enum class DiagnosticCategory(val id: String, val label: String) {
    SESSION("session", "Session"),
    PERFORMANCE("performance", "Performance"),
    UI("ui", "UI and frames"),
    PLAYBACK("playback", "Playback"),
    NETWORK("network", "Network"),
    DATABASE("database", "Database"),
    MEMORY("memory", "Memory and CPU"),
    BATTERY("battery", "Battery and thermal"),
    STORAGE("storage", "Storage"),
    ERRORS("errors", "Errors"),
    WORK("work", "Background work"),
    SYSTEM("system", "System and lifecycle"),
    ;

    companion object {
        val ALL: Set<DiagnosticCategory> = entries.toSet()

        fun fromId(id: String?): DiagnosticCategory? = entries.firstOrNull { it.id == id }
    }
}

enum class Severity(val rank: Int, val json: String) {
    DEBUG(0, "DEBUG"),
    INFO(1, "INFO"),
    WARN(2, "WARN"),
    ERROR(3, "ERROR"),
    CRITICAL(4, "CRITICAL"),
}

enum class DiagnosticVerbosity(val id: String, val label: String, val description: String) {
    MINIMAL("minimal", "Minimal", "Errors, session and lifecycle only"),
    STANDARD("standard", "Standard", "All problem and flow events, no per-frame detail"),
    DETAILED("detailed", "Detailed", "Every event, including per-frame jank detail"),
    ;

    val minimumRank: Int get() = when (this) {
        MINIMAL -> Severity.WARN.rank
        STANDARD -> Severity.INFO.rank
        DETAILED -> Severity.DEBUG.rank
    }

    companion object {
        fun fromId(id: String?): DiagnosticVerbosity = entries.firstOrNull { it.id == id } ?: STANDARD
    }
}

data class DiagnosticEvent(
    val seq: Long,
    val sessionId: String,
    val processInstance: String,
    val pid: Int,
    val wallTimeMs: Long,
    val uptimeMs: Long,
    val monotonicNs: Long,
    val category: DiagnosticCategory,
    val name: String,
    val severity: Severity,
    val fields: Map<String, String>,
) {
    fun isoTime(): String = Instant.ofEpochMilli(wallTimeMs).toString()

    fun number(key: String): Double? = fields[key]?.toDoubleOrNull()

    fun long(key: String): Long? = fields[key]?.toLongOrNull()
}

data class SamplingIntervals(
    val memoryMs: Long,
    val cpuMs: Long,
    val deviceMs: Long,
    val watchdogMs: Long,
) {
    fun background(): SamplingIntervals = copy(
        memoryMs = memoryMs * 3,
        cpuMs = cpuMs * 3,
        deviceMs = deviceMs * 2,
        watchdogMs = WATCHDOG_BACKGROUND_MS,
    )

    fun describe(): String =
        "memory ${memoryMs / 1000}s, CPU ${cpuMs / 1000}s, battery/thermal ${deviceMs / 1000}s"

    companion object {
        const val WATCHDOG_BACKGROUND_MS = 2_000L

        fun forVerbosity(verbosity: DiagnosticVerbosity): SamplingIntervals = when (verbosity) {
            DiagnosticVerbosity.MINIMAL -> SamplingIntervals(30_000, 30_000, 45_000, 1_000)
            DiagnosticVerbosity.STANDARD -> SamplingIntervals(20_000, 15_000, 30_000, 1_000)
            DiagnosticVerbosity.DETAILED -> SamplingIntervals(10_000, 8_000, 15_000, 750)
        }
    }
}

enum class ProfiledPhase { NOT_STARTED, RECORDING, STOPPED }

data class ExportReport(
    val file: String,
    val bytes: Long,
    val entries: Int,
    val tookMs: Long,
    val verified: Boolean,
    val rows: Long,
)

sealed interface ExportState {
    data object Idle : ExportState
    data class Running(val stage: String, val startedWallMs: Long) : ExportState
    data class Done(val report: ExportReport) : ExportState
    data class Failed(val message: String, val atWallMs: Long) : ExportState
}

data class ProfiledSnapshot(
    val phase: ProfiledPhase = ProfiledPhase.NOT_STARTED,
    val sessionId: String? = null,
    val startedWallMs: Long = 0,
    val stoppedWallMs: Long = 0,
    val lastRecordWallMs: Long = 0,
    val eventCount: Long = 0,
    val droppedEvents: Long = 0,
    val emergencyEvents: Long = 0,
    val segments: Int = 0,
    val repairedSegments: Int = 0,
    val trimmedSegments: Int = 0,
    val processRestarts: Int = 0,
    val crashes: Int = 0,
    val interruptions: Int = 0,
    val lastInterruptionReason: String? = null,
    val verbosity: DiagnosticVerbosity = DiagnosticVerbosity.STANDARD,
    val categories: Set<DiagnosticCategory> = DiagnosticCategory.ALL,
    val budgetBytes: Long = DEFAULT_BUDGET_BYTES,
    val storageBytes: Long = 0,
    val freeDiskBytes: Long = 0,
    val export: ExportState = ExportState.Idle,
    val crashLoopGuard: Boolean = false,
    val sampling: String = "",
    val previousSessions: Int = 0,
    val collectorIssue: String? = null,
    val testing: Boolean = false,
    val bugs: List<BugMark> = emptyList(),
) {
    val durationMs: Long
        get() = when {
            startedWallMs == 0L -> 0
            stoppedWallMs > 0 -> (stoppedWallMs - startedWallMs).coerceAtLeast(0)
            else -> (System.currentTimeMillis() - startedWallMs).coerceAtLeast(0)
        }

    val storageFraction: Float
        get() = if (budgetBytes <= 0) 0f else (storageBytes.toFloat() / budgetBytes).coerceIn(0f, 1f)

    val storageLow: Boolean get() = budgetBytes > 0 && storageBytes > budgetBytes * 8 / 10

    val diskLow: Boolean get() = freeDiskBytes in 1..MIN_FREE_DISK_BYTES

    companion object {
        const val DEFAULT_BUDGET_BYTES = 256L * 1024 * 1024
        const val MIN_BUDGET_BYTES = 32L * 1024 * 1024
        const val MAX_BUDGET_BYTES = 2048L * 1024 * 1024
        const val MIN_FREE_DISK_BYTES = 200L * 1024 * 1024
    }
}

fun formatDuration(millis: Long): String {
    val totalSeconds = (millis / 1000).coerceAtLeast(0)
    val hours = totalSeconds / 3600
    val minutes = totalSeconds % 3600 / 60
    val seconds = totalSeconds % 60
    return if (hours > 0) {
        String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format(Locale.US, "%02d:%02d", minutes, seconds)
    }
}

fun formatBytes(bytes: Long): String {
    if (bytes < 1024) return "$bytes B"
    val units = arrayOf("kB", "MB", "GB")
    var value = bytes / 1024.0
    var unit = 0
    while (value >= 1024 && unit < units.lastIndex) {
        value /= 1024
        unit++
    }
    return String.format(Locale.US, "%.1f %s", value, units[unit])
}
