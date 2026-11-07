package com.tanos.inami.database

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import androidx.room.Upsert

/**
 * One local-only behavioural counter, keyed by (category, key). Values only ever grow.
 * [firstAtMs]/[lastAtMs] are wall-clock epoch millis; 0 for counters recorded before timestamps existed.
 */
@Entity(tableName = "telemetry_counters", primaryKeys = ["category", "key"])
data class TelemetryCounterEntity(
    val category: String,
    val key: String,
    val value: Long,
    @ColumnInfo(defaultValue = "0") val firstAtMs: Long = 0L,
    @ColumnInfo(defaultValue = "0") val lastAtMs: Long = 0L,
)

/**
 * One row of the rolling telemetry log. A row stands for [count] occurrences of (category, key) between
 * [atMs] and [lastAtMs] with their deltas summed in [value]: repeats, background lookups and old days are
 * merged instead of stored one by one. [lastAtMs] is 0 for single, unmerged rows.
 */
@Entity(tableName = "telemetry_events", indices = [Index("atMs")])
data class TelemetryEventEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val atMs: Long,
    val category: String,
    val key: String,
    val value: Long,
    @ColumnInfo(defaultValue = "1") val count: Int = 1,
    @ColumnInfo(defaultValue = "0") val lastAtMs: Long = 0L,
)

private const val EVENT_DAY = "strftime('%Y-%m-%d', atMs / 1000, 'unixepoch', 'localtime')"
private const val EVENT_GROUP = "category || char(31) || `key` || char(31) || $EVENT_DAY"

@Dao
interface TelemetryDao {

    @Query("SELECT * FROM telemetry_counters WHERE category = :category AND `key` = :key")
    suspend fun get(category: String, key: String): TelemetryCounterEntity?

    @Upsert
    suspend fun upsert(counter: TelemetryCounterEntity)

    @Transaction
    suspend fun increment(delta: TelemetryCounterEntity) {
        val current = get(delta.category, delta.key)
        upsert(
            TelemetryCounterEntity(
                category = delta.category,
                key = delta.key,
                value = (current?.value ?: 0L) + delta.value,
                firstAtMs = current?.firstAtMs?.takeIf { it > 0L } ?: delta.firstAtMs,
                lastAtMs = maxOf(current?.lastAtMs ?: 0L, delta.lastAtMs),
            ),
        )
    }

    @Insert
    suspend fun insertEvents(events: List<TelemetryEventEntity>): List<Long>

    @Update
    suspend fun updateEvents(events: List<TelemetryEventEntity>)

    /**
     * Batched flush in one transaction: counter increments, new log rows and grown merged rows.
     * Returns the row ids of [inserted], in order, so still-open merged rows can be updated later.
     */
    @Transaction
    suspend fun flush(
        deltas: List<TelemetryCounterEntity>,
        inserted: List<TelemetryEventEntity>,
        updated: List<TelemetryEventEntity>,
    ): List<Long> {
        deltas.forEach { increment(it) }
        if (updated.isNotEmpty()) updateEvents(updated)
        return if (inserted.isEmpty()) emptyList() else insertEvents(inserted)
    }

    @Query("SELECT * FROM telemetry_counters ORDER BY category, `key`")
    suspend fun all(): List<TelemetryCounterEntity>

    @Query("SELECT * FROM telemetry_events ORDER BY atMs DESC, id DESC LIMIT :limit")
    suspend fun recentEvents(limit: Int): List<TelemetryEventEntity>

    @Query("SELECT name FROM playlists WHERE id = :id")
    suspend fun playlistName(id: Long): String?

    @Query("SELECT COUNT(*) FROM telemetry_events")
    suspend fun eventCount(): Int

    /** Occurrences the log stands for, counting every merged repeat. */
    @Query("SELECT COALESCE(SUM(count), 0) FROM telemetry_events")
    suspend fun eventOccurrences(): Long

    @Query("SELECT MIN(atMs) FROM telemetry_events")
    suspend fun oldestEventAtMs(): Long?

    /** Occurrences per local day (`yyyy-MM-dd`), newest first. */
    @Query(
        "SELECT $EVENT_DAY AS day, SUM(count) AS events " +
            "FROM telemetry_events GROUP BY day ORDER BY day DESC LIMIT :days",
    )
    suspend fun eventsPerDay(days: Int): List<TelemetryDayCount>

    /**
     * Log upkeep: rows older than [rollUpBeforeMs] collapse to one row per (category, key, day), rows older
     * than [dropBeforeMs] are deleted, then everything beyond the newest [keep] rows.
     */
    @Transaction
    suspend fun compactEvents(rollUpBeforeMs: Long, dropBeforeMs: Long, keep: Int) {
        deleteEventsBefore(dropBeforeMs)
        val lastId = lastEventId()
        if (lastId != null) {
            insertDailyRollUps(rollUpBeforeMs)
            deleteRolledUpEvents(rollUpBeforeMs, lastId)
        }
        deleteEventsBeyond(keep)
    }

    @Query("SELECT MAX(id) FROM telemetry_events")
    suspend fun lastEventId(): Long?

    @Query(
        "INSERT INTO telemetry_events (atMs, category, `key`, value, count, lastAtMs) " +
            "SELECT MIN(atMs), category, `key`, SUM(value), SUM(count), " +
            "MAX(CASE WHEN lastAtMs > atMs THEN lastAtMs ELSE atMs END) " +
            "FROM telemetry_events WHERE atMs < :beforeMs " +
            "GROUP BY category, `key`, $EVENT_DAY HAVING COUNT(*) > 1",
    )
    suspend fun insertDailyRollUps(beforeMs: Long)

    /** Removes the rows [insertDailyRollUps] just summed; roll-ups are the rows above [lastId]. */
    @Query(
        "DELETE FROM telemetry_events WHERE id <= :lastId AND atMs < :beforeMs AND $EVENT_GROUP IN " +
            "(SELECT $EVENT_GROUP FROM telemetry_events WHERE id > :lastId)",
    )
    suspend fun deleteRolledUpEvents(beforeMs: Long, lastId: Long)

    @Query("DELETE FROM telemetry_events WHERE atMs < :beforeMs")
    suspend fun deleteEventsBefore(beforeMs: Long)

    /** Ordered by time, not id: roll-ups get fresh ids for old days. */
    @Query(
        "DELETE FROM telemetry_events WHERE id IN " +
            "(SELECT id FROM telemetry_events ORDER BY atMs DESC, id DESC LIMIT -1 OFFSET :keep)",
    )
    suspend fun deleteEventsBeyond(keep: Int)

    @Query("DELETE FROM telemetry_counters")
    suspend fun clearCounters()

    @Query("DELETE FROM telemetry_events")
    suspend fun clearEvents()

    @Transaction
    suspend fun clear() {
        clearCounters()
        clearEvents()
    }
}

data class TelemetryDayCount(val day: String, val events: Int)
