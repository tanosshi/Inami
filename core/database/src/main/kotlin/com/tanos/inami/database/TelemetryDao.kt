package com.tanos.inami.database

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert

/** One local-only behavioural counter, keyed by (category, key). Values only ever grow. */
@Entity(tableName = "telemetry_counters", primaryKeys = ["category", "key"])
data class TelemetryCounterEntity(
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
    suspend fun increment(category: String, key: String, delta: Long) {
        val current = get(category, key)?.value ?: 0L
        upsert(TelemetryCounterEntity(category, key, current + delta))
    }

    /** Batched flush of buffered increments in one transaction. */
    @Transaction
    suspend fun incrementAll(deltas: List<TelemetryCounterEntity>) {
        deltas.forEach { increment(it.category, it.key, it.value) }
    }

    @Query("SELECT * FROM telemetry_counters ORDER BY category, `key`")
    suspend fun all(): List<TelemetryCounterEntity>

    @Query("DELETE FROM telemetry_counters")
    suspend fun clear()
}
