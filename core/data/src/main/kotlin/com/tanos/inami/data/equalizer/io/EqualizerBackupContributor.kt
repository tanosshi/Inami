package com.tanos.inami.data.equalizer.io

import androidx.room.withTransaction
import com.tanos.inami.data.BackupContributor
import com.tanos.inami.data.BackupSettingsGroup
import com.tanos.inami.database.EqualizerAssignmentEntity
import com.tanos.inami.database.EqualizerDao
import com.tanos.inami.database.EqualizerPresetEntity
import com.tanos.inami.database.InamiDatabase
import javax.inject.Inject
import kotlinx.coroutines.flow.first
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement

/** Your own equalizer presets and where they apply (devices, albums, artists); rows keep their ids, so a restore replaces instead of duplicating. */
internal class EqualizerBackupContributor @Inject constructor(
    private val dao: EqualizerDao,
    private val database: InamiDatabase,
) : BackupContributor {
    override val id: String = "equalizer"
    override val group: BackupSettingsGroup = BackupSettingsGroup.PLAYBACK

    override suspend fun export(): JsonElement? {
        val presets = dao.observeUserPresets().first()
        val assignments = dao.observeAssignments().first()
        if (presets.isEmpty() && assignments.isEmpty()) return null
        return json.encodeToJsonElement(
            EqualizerBackup.serializer(),
            EqualizerBackup(presets.map(::BackupEqualizerPreset), assignments.map(::BackupEqualizerAssignment)),
        )
    }

    override suspend fun restore(data: JsonElement) {
        val backup = json.decodeFromJsonElement(EqualizerBackup.serializer(), data)
        database.withTransaction {
            backup.presets.forEach { dao.upsertPreset(it.toEntity()) }
            backup.assignments.forEach { dao.upsertAssignment(it.toEntity()) }
        }
    }

    private companion object {
        val json = Json { ignoreUnknownKeys = true }
    }
}

@Serializable
private data class EqualizerBackup(
    val presets: List<BackupEqualizerPreset> = emptyList(),
    val assignments: List<BackupEqualizerAssignment> = emptyList(),
)

@Serializable
private data class BackupEqualizerPreset(
    val id: String,
    val name: String,
    val description: String? = null,
    val iconKey: String? = null,
    val colorArgb: Long? = null,
    val category: String,
    val source: String,
    val payloadVersion: Int,
    val payloadJson: String,
    val createdAtEpochMs: Long,
    val updatedAtEpochMs: Long,
) {
    constructor(entity: EqualizerPresetEntity) : this(
        entity.id, entity.name, entity.description, entity.iconKey, entity.colorArgb, entity.category, entity.source,
        entity.payloadVersion, entity.payloadJson, entity.createdAtEpochMs, entity.updatedAtEpochMs,
    )

    fun toEntity() = EqualizerPresetEntity(
        id, name, description, iconKey, colorArgb, category, source, payloadVersion, payloadJson, createdAtEpochMs, updatedAtEpochMs,
    )
}

@Serializable
private data class BackupEqualizerAssignment(
    val id: String,
    val targetType: String,
    val targetKey: String,
    val presetId: String,
    val configurationJson: String? = null,
    val sourcePresetId: String? = null,
    val sourcePresetNameAtCopyTime: String? = null,
    val copiedAtEpochMs: Long = 0L,
    val enabled: Boolean,
    val priority: Int,
    val createdAtEpochMs: Long,
    val updatedAtEpochMs: Long,
) {
    constructor(entity: EqualizerAssignmentEntity) : this(
        entity.id, entity.targetType, entity.targetKey, entity.presetId, entity.configurationJson, entity.sourcePresetId,
        entity.sourcePresetNameAtCopyTime, entity.copiedAtEpochMs, entity.enabled, entity.priority, entity.createdAtEpochMs,
        entity.updatedAtEpochMs,
    )

    fun toEntity() = EqualizerAssignmentEntity(
        id, targetType, targetKey, presetId, configurationJson, sourcePresetId, sourcePresetNameAtCopyTime, copiedAtEpochMs,
        enabled, priority, createdAtEpochMs, updatedAtEpochMs,
    )
}
