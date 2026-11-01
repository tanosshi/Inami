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
}

/** Records nothing; the default where telemetry is optional (previews, tests). */
object NoTelemetry : TelemetryRepository {
    override fun record(category: String, key: String, delta: Long) = Unit
    override fun recordDuration(category: String, key: String, ms: Long) = Unit
    override suspend fun rawReport(): String = ""
    override suspend fun reset() = Unit
}
