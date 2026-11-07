package com.tanos.inami.data.internal

import com.tanos.inami.database.TelemetryEventEntity

/** How a telemetry record lands in the timestamped log; counters are exact for every kind. */
enum class TelemetryEventKind {
    /** One row per occurrence; quick repeats of the same key fold into the open row. */
    SINGLE,

    /** Automatic, high-volume work: one row per key per [TelemetryEventLog.MERGE_WINDOW_MS]. */
    MERGED,

    /** Duplicates another row recorded at the same moment, or derivable from the row time. */
    COUNTER_ONLY,
}

private val counterOnlyCategories = setOf("listenHour", "listenDay", "appOpenHour", "ambienceSoundMs")

private val mergedCategories = setOf(
    "lyricsChosen", "lyricsLookup",
    "metadataSource", "metadataLookup", "artistImageSource", "coverLookup",
    "commentsLookup", "translationTarget",
    "settingField", "lastFm",
)

fun telemetryEventKind(category: String, key: String): TelemetryEventKind = when {
    category in counterOnlyCategories -> TelemetryEventKind.COUNTER_ONLY
    category == "listen" && key == "totalMs" -> TelemetryEventKind.COUNTER_ONLY
    category == "sleepTimer" && (key.startsWith("openHour:") || key.startsWith("startHour:")) ->
        TelemetryEventKind.COUNTER_ONLY
    category in mergedCategories || category.endsWith("Provider") -> TelemetryEventKind.MERGED
    else -> TelemetryEventKind.SINGLE
}

/**
 * In-memory front of the telemetry log. Rows stay open while they can still absorb repeats; a flush
 * [drain]s what changed, and rows already written are updated in place instead of inserted again.
 * Thread-safe; [add] is a map lookup under an uncontended lock.
 */
internal class TelemetryEventLog(private val maxPending: Int = MAX_PENDING) {

    class Row internal constructor(val category: String, val key: String, val merged: Boolean, val firstAtMs: Long) {
        var id = 0L
        var lastAtMs = firstAtMs
        var count = 0
        var value = 0L
        var dirty = false

        fun accepts(nowMs: Long): Boolean =
            if (merged) nowMs - firstAtMs < MERGE_WINDOW_MS else nowMs - lastAtMs <= REPEAT_GAP_MS

        fun toEntity() = TelemetryEventEntity(
            id = id,
            atMs = firstAtMs,
            category = category,
            key = key,
            value = value,
            count = count,
            lastAtMs = if (count > 1) lastAtMs else 0L,
        )
    }

    class Batch internal constructor(
        val inserted: List<TelemetryEventEntity>,
        val updated: List<TelemetryEventEntity>,
        internal val insertedRows: List<Row>,
        internal val updatedRows: List<Row>,
    ) {
        val isEmpty: Boolean get() = inserted.isEmpty() && updated.isEmpty()
    }

    private val lock = Any()
    private val open = HashMap<Pair<String, String>, Row>()
    private val closed = ArrayDeque<Row>()

    fun add(category: String, key: String, delta: Long, nowMs: Long) {
        val kind = telemetryEventKind(category, key)
        if (kind == TelemetryEventKind.COUNTER_ONLY) return
        val slot = category to key
        synchronized(lock) {
            val row = open[slot]?.takeIf { it.accepts(nowMs) }
                ?: Row(category, key, kind == TelemetryEventKind.MERGED, nowMs).also { fresh ->
                    open.put(slot, fresh)?.let(::close)
                }
            row.count++
            row.value += delta
            row.lastAtMs = nowMs
            row.dirty = true
        }
    }

    /** Takes every changed row; open rows past their window are let go once taken. */
    fun drain(nowMs: Long): Batch = synchronized(lock) {
        val pending = ArrayList<Row>(closed.size + open.size)
        pending += closed
        closed.clear()
        open.values.filterTo(pending) { it.dirty }
        open.values.removeAll { !it.accepts(nowMs) }
        pending.forEach { it.dirty = false }
        val (fresh, known) = pending.partition { it.id == 0L }
        Batch(fresh.map { it.toEntity() }, known.map { it.toEntity() }, fresh, known)
    }

    /** Ids returned by the insert, in [Batch.inserted] order, so later repeats update those rows. */
    fun written(batch: Batch, insertedIds: List<Long>) = synchronized(lock) {
        batch.insertedRows.forEachIndexed { index, row ->
            insertedIds.getOrNull(index)?.takeIf { it > 0L }?.let { row.id = it }
        }
    }

    /** A failed write puts its rows back so the next flush retries them. */
    fun failed(batch: Batch) = synchronized(lock) {
        (batch.insertedRows + batch.updatedRows).forEach { row ->
            row.dirty = true
            if (open[row.category to row.key] !== row) close(row)
        }
    }

    fun clear() = synchronized(lock) {
        open.clear()
        closed.clear()
    }

    private fun close(row: Row) {
        if (!row.dirty) return
        closed.addLast(row)
        while (closed.size > maxPending) closed.removeFirst()
    }

    companion object {
        /** Same key again within this gap (seek scrubs, skip spam) extends the open row. */
        const val REPEAT_GAP_MS = 5_000L
        const val MERGE_WINDOW_MS = 15 * 60_000L
        const val MAX_PENDING = 2_000
    }
}
