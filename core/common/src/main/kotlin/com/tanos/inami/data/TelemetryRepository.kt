package com.tanos.inami.data

/**
 * Local-only behavioural counters. Recording is buffered in memory and flushed to Room in
 * batches — calling [record] from hot paths costs a map operation, never disk IO.
 */
interface TelemetryRepository {
    /** Adds [delta] to the (category, key) counter. No-op while telemetry is disabled. */
    fun record(category: String, key: String, delta: Long = 1L)

    /** Accumulates a duration counter (milliseconds). */
    fun recordDuration(category: String, key: String, ms: Long)

    /** Human-readable dump of every raw counter plus derived stats. */
    suspend fun rawReport(): String

    /** Wipes every collected counter. */
    suspend fun reset()

    /** Logged occurrences and summed values per (category, key) since [sinceMs]. */
    suspend fun totalsSince(sinceMs: Long, categories: Set<String>): List<TelemetryTotal> = emptyList()

    suspend fun totalsBetween(sinceMs: Long, untilMs: Long, categories: Set<String>): List<TelemetryTotal> = emptyList()

    suspend fun oldestEventAtMs(): Long? = null

    /** Start times of logged rows since [sinceMs] whose key starts with [keyPrefix], oldest first. */
    suspend fun timesSince(sinceMs: Long, category: String, keyPrefix: String = ""): List<Long> = emptyList()

    /** Logged rows since [sinceMs] whose key starts with [keyPrefix], oldest first. */
    suspend fun rowsSince(sinceMs: Long, category: String, keyPrefix: String = ""): List<TelemetryRow> = emptyList()

    /** Opens per local day and hour (playlist opens, app opens) since [sinceEpochDay]; kept for 180 days. */
    suspend fun habitsSince(sinceEpochDay: Long, categories: Set<String>): List<TelemetryHabit> = emptyList()

    /** Full plays of online library songs since [sinceMs], one per play. */
    suspend fun streamFullPlaysSince(sinceMs: Long): List<StreamFullPlay> = emptyList()
}

data class TelemetryTotal(val category: String, val key: String, val count: Long, val value: Long)

data class TelemetryRow(val atMs: Long, val key: String, val count: Int, val value: Long)

data class TelemetryHabit(val category: String, val key: String, val epochDay: Long, val hour: Int, val count: Int)

data class StreamFullPlay(
    val songId: Long,
    val title: String,
    val artist: String,
    val album: String,
    val durationMs: Long,
    val mediaUri: String,
    val playedAtMs: Long,
)

/** Records nothing; the default where telemetry is optional (previews, tests). */
object NoTelemetry : TelemetryRepository {
    override fun record(category: String, key: String, delta: Long) = Unit
    override fun recordDuration(category: String, key: String, ms: Long) = Unit
    override suspend fun rawReport(): String = ""
    override suspend fun reset() = Unit
}
