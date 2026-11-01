package com.tanos.inami.database

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Transaction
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

/** One timestamped telemetry entry; a rolling log capped by [TelemetryDao.trimEvents]. */
@Entity(tableName = "telemetry_events", indices = [Index("atMs")])
data class TelemetryEventEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val atMs: Long,
    val category: String,
    val key: String,
    val value: Long,
)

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
    suspend fun insertEvents(events: List<TelemetryEventEntity>)

    /** Batched flush of buffered increments and events in one transaction. */
    @Transaction
    suspend fun flush(deltas: List<TelemetryCounterEntity>, events: List<TelemetryEventEntity>) {
        deltas.forEach { increment(it) }
        if (events.isNotEmpty()) insertEvents(events)
    }

    @Query("SELECT * FROM telemetry_counters ORDER BY category, `key`")
    suspend fun all(): List<TelemetryCounterEntity>

    @Query("SELECT * FROM telemetry_events ORDER BY atMs DESC, id DESC LIMIT :limit")
    suspend fun recentEvents(limit: Int): List<TelemetryEventEntity>

    @Query("SELECT name FROM playlists WHERE id = :id")
    suspend fun playlistName(id: Long): String?

    @Query("SELECT COUNT(*) FROM telemetry_events")
    suspend fun eventCount(): Int

    @Query("SELECT MIN(atMs) FROM telemetry_events")
    suspend fun oldestEventAtMs(): Long?

    /** Events per local day (`yyyy-MM-dd`), newest first. */
    @Query(
        "SELECT strftime('%Y-%m-%d', atMs / 1000, 'unixepoch', 'localtime') AS day, COUNT(*) AS events " +
            "FROM telemetry_events GROUP BY day ORDER BY day DESC LIMIT :days",
    )
    suspend fun eventsPerDay(days: Int): List<TelemetryDayCount>

    /** Drops events older than [beforeMs] and everything beyond the newest [keep] rows. */
    @Transaction
    suspend fun trimEvents(beforeMs: Long, keep: Int) {
        deleteEventsBefore(beforeMs)
        deleteEventsBeyond(keep)
    }

    @Query("DELETE FROM telemetry_events WHERE atMs < :beforeMs")
    suspend fun deleteEventsBefore(beforeMs: Long)

    @Query(
        "DELETE FROM telemetry_events WHERE id <= " +
            "(SELECT id FROM telemetry_events ORDER BY id DESC LIMIT 1 OFFSET :keep)",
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
