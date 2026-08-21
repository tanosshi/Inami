package com.tanos.inami.database

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "equalizer_presets")
data class EqualizerPresetEntity(
    @PrimaryKey val id: String,
    val name: String,
    val description: String?,
    val iconKey: String?,
    val colorArgb: Long?,
    val category: String,
    val source: String,
    val payloadVersion: Int,
    val payloadJson: String,
    val createdAtEpochMs: Long,
    val updatedAtEpochMs: Long,
)

@Entity(
    tableName = "equalizer_assignments",
    indices = [
        Index(value = ["targetType", "targetKey"], unique = true),
        Index(value = ["presetId"]),
    ],
)
data class EqualizerAssignmentEntity(
    @PrimaryKey val id: String,
    val targetType: String,
    val targetKey: String,
    val presetId: String,
    val configurationJson: String?,
    val sourcePresetId: String?,
    val sourcePresetNameAtCopyTime: String?,
    @ColumnInfo(defaultValue = "0") val copiedAtEpochMs: Long,
    val enabled: Boolean,
    val priority: Int,
    val createdAtEpochMs: Long,
    val updatedAtEpochMs: Long,
)

@Dao
interface EqualizerDao {
    @Query("SELECT * FROM equalizer_presets ORDER BY name COLLATE NOCASE")
    fun observeUserPresets(): Flow<List<EqualizerPresetEntity>>

    @Query("SELECT * FROM equalizer_presets WHERE id = :id")
    suspend fun getPreset(id: String): EqualizerPresetEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPreset(entity: EqualizerPresetEntity)

    @Query("DELETE FROM equalizer_presets WHERE id = :id")
    suspend fun deletePreset(id: String)

    @Query("SELECT * FROM equalizer_assignments ORDER BY priority DESC, updatedAtEpochMs DESC")
    fun observeAssignments(): Flow<List<EqualizerAssignmentEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAssignment(entity: EqualizerAssignmentEntity)

    @Query("UPDATE equalizer_assignments SET enabled = :enabled, updatedAtEpochMs = :updatedAtEpochMs WHERE id = :id")
    suspend fun setAssignmentEnabled(id: String, enabled: Boolean, updatedAtEpochMs: Long)

    @Query("DELETE FROM equalizer_assignments WHERE id = :id")
    suspend fun deleteAssignment(id: String)

    @Query("DELETE FROM equalizer_assignments WHERE presetId = :presetId AND configurationJson IS NULL")
    suspend fun deleteAssignmentsForPreset(presetId: String)

    @Query("SELECT * FROM equalizer_assignments WHERE targetType = :targetType AND targetKey = :targetKey")
    suspend fun getAssignment(targetType: String, targetKey: String): EqualizerAssignmentEntity?

    @Transaction
    suspend fun duplicatePreset(sourceId: String, newId: String, newName: String, nowEpochMs: Long) {
        val source = requireNotNull(getPreset(sourceId)) { "Unknown preset: $sourceId" }
        upsertPreset(
            source.copy(
                id = newId,
                name = newName,
                source = "USER",
                createdAtEpochMs = nowEpochMs,
                updatedAtEpochMs = nowEpochMs,
            ),
        )
    }

    @Transaction
    suspend fun deletePresetAndAssignments(id: String) {
        deleteAssignmentsForPreset(id)
        deletePreset(id)
    }
}
