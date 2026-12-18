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

/**
 * Opens per local day and hour for the few things weekly habits are read from (playlist opens, app opens).
 * Kept apart from the event log because log roll-ups drop the hour, and habits need weeks of it.
 */
@Entity(tableName = "telemetry_habits", primaryKeys = ["category", "key", "day", "hour"])
data class TelemetryHabitEntity(
    val category: String,
    val key: String,
    /** Local epoch day. */
    val day: Long,
    val hour: Int,
    val count: Int,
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
        habits: List<TelemetryHabitEntity> = emptyList(),
    ): List<Long> {
        deltas.forEach { increment(it) }
        habits.forEach { addHabit(it) }
        if (updated.isNotEmpty()) updateEvents(updated)
        return if (inserted.isEmpty()) emptyList() else insertEvents(inserted)
    }

    /** Insert-then-add, since SQLite upserts need API 30. */
    @Transaction
    suspend fun addHabit(habit: TelemetryHabitEntity) {
        insertHabitSlot(habit.category, habit.key, habit.day, habit.hour)
        addHabitCount(habit.category, habit.key, habit.day, habit.hour, habit.count)
    }

    @Query("INSERT OR IGNORE INTO telemetry_habits (category, `key`, day, hour, count) VALUES (:category, :key, :day, :hour, 0)")
    suspend fun insertHabitSlot(category: String, key: String, day: Long, hour: Int)

    @Query("UPDATE telemetry_habits SET count = count + :count WHERE category = :category AND `key` = :key AND day = :day AND hour = :hour")
    suspend fun addHabitCount(category: String, key: String, day: Long, hour: Int, count: Int)

    @Query("SELECT * FROM telemetry_habits WHERE day >= :sinceDay AND category IN (:categories)")
    suspend fun habitsSince(sinceDay: Long, categories: List<String>): List<TelemetryHabitEntity>

    @Query("DELETE FROM telemetry_habits WHERE day < :beforeDay")
    suspend fun deleteHabitsBefore(beforeDay: Long)

    /** One-time start for habits from log rows that still carry their hour (single or short merged rows). */
    @Query(
        "INSERT OR IGNORE INTO telemetry_habits (category, `key`, day, hour, count) " +
            "SELECT category, `key`, " +
            "CAST(julianday(date(atMs / 1000, 'unixepoch', 'localtime')) - 2440587.5 AS INTEGER), " +
            "CAST(strftime('%H', atMs / 1000, 'unixepoch', 'localtime') AS INTEGER), SUM(count) " +
            "FROM telemetry_events WHERE (category = 'playlistOpen' OR (category = 'app' AND `key` = 'foreground')) " +
            "AND (lastAtMs = 0 OR lastAtMs - atMs < 3600000) GROUP BY 1, 2, 3, 4",
    )
    suspend fun seedHabitsFromEvents()

    @Query("DELETE FROM telemetry_habits")
    suspend fun clearHabits()

    /** Full plays of online library songs (`inami-stream:` rows) since [sinceSec], one row per play. */
    @Query(
        "SELECT s.id AS songId, s.title AS title, s.artist AS artist, s.album AS album, s.durationMs AS durationMs, " +
            "s.mediaUri AS mediaUri, p.playedAtSec AS playedAtSec FROM play_events p JOIN songs s ON s.id = p.songId " +
            "WHERE p.completed = 1 AND p.playedAtSec >= :sinceSec AND s.isDeleted = 0 " +
            "AND s.mediaUri >= 'inami-stream:' AND s.mediaUri < 'inami-stream;'",
    )
    suspend fun streamFullPlaysSince(sinceSec: Long): List<StreamPlayRow>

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

    @Query(
        "SELECT category, `key`, SUM(count) AS count, SUM(value) AS value FROM telemetry_events " +
            "WHERE atMs >= :sinceMs AND category IN (:categories) GROUP BY category, `key`",
    )
    suspend fun totalsSince(sinceMs: Long, categories: List<String>): List<TelemetryTotalRow>

    @Query(
        "SELECT category, `key`, SUM(count) AS count, SUM(value) AS value FROM telemetry_events " +
            "WHERE atMs >= :sinceMs AND atMs < :untilMs AND category IN (:categories) GROUP BY category, `key`",
    )
    suspend fun totalsBetween(sinceMs: Long, untilMs: Long, categories: List<String>): List<TelemetryTotalRow>

    @Query(
        "SELECT atMs, `key`, count, value FROM telemetry_events WHERE atMs >= :sinceMs AND category = :category " +
            "AND substr(`key`, 1, length(:keyPrefix)) = :keyPrefix ORDER BY atMs",
    )
    suspend fun rowsSince(sinceMs: Long, category: String, keyPrefix: String): List<TelemetryTimedRow>

    @Query(
        "SELECT atMs FROM telemetry_events WHERE atMs >= :sinceMs AND category = :category " +
            "AND substr(`key`, 1, length(:keyPrefix)) = :keyPrefix ORDER BY atMs",
    )
    suspend fun timesSince(sinceMs: Long, category: String, keyPrefix: String): List<Long>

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
        clearHabits()
    }
}

data class TelemetryDayCount(val day: String, val events: Int)

data class TelemetryTotalRow(val category: String, val key: String, val count: Long, val value: Long)

data class TelemetryTimedRow(val atMs: Long, val key: String, val count: Int, val value: Long)

data class StreamPlayRow(
    val songId: Long,
    val title: String,
    val artist: String,
    val album: String,
    val durationMs: Long,
    val mediaUri: String,
    val playedAtSec: Long,
)
