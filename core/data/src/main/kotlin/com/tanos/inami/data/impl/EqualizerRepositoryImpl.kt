package com.tanos.inami.data.impl

import com.tanos.inami.data.EqualizerRepository
import com.tanos.inami.data.EqualizerState
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.database.EqualizerAssignmentEntity
import com.tanos.inami.database.EqualizerDao
import com.tanos.inami.database.EqualizerPresetEntity
import com.tanos.inami.model.BUILTIN_FLAT_EQUALIZER_ID
import com.tanos.inami.model.BuiltInEqualizerPresets
import com.tanos.inami.model.EqualizerAppSettings
import com.tanos.inami.model.EqualizerAssignment
import com.tanos.inami.model.EqualizerAssignmentTargetType
import com.tanos.inami.model.EqualizerPreset
import com.tanos.inami.model.EqualizerPresetSource
import com.tanos.inami.model.validated
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Singleton
internal class EqualizerRepositoryImpl @Inject constructor(
    private val dao: EqualizerDao,
    private val settingsRepository: SettingsRepository,
) : EqualizerRepository {
    private val changing = Mutex()
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    override val presets: Flow<List<EqualizerPreset>> = dao.observeUserPresets().map { entities ->
        BuiltInEqualizerPresets.all + entities.mapNotNull { it.decodeSafely() }
    }

    override val assignments: Flow<List<EqualizerAssignment>> = dao.observeAssignments().map { entities ->
        entities.mapNotNull { it.toDomainSafely() }
    }

    override val state: Flow<EqualizerState> = combine(
        settingsRepository.observeSettings(),
        presets,
    ) { settings, available ->
        val requestedId = settings.equalizer.activePresetId
        val active = available.firstOrNull { it.id == requestedId } ?: BuiltInEqualizerPresets.flat
        EqualizerState(
            enabled = settings.equalizer.enabled,
            activePreset = active,
            activePresetMissing = requestedId != active.id,
        )
    }

    override suspend fun setEnabled(enabled: Boolean) {
        change { it.copy(enabled = enabled) }
    }

    override suspend fun activatePreset(id: String) {
        require(presets.first().any { it.id == id }) { "Unknown equalizer preset: $id" }
        change { it.copy(activePresetId = id) }
    }

    /** One at a time: two changes that read the same old settings would undo each other. */
    private suspend fun change(update: (EqualizerAppSettings) -> EqualizerAppSettings) = changing.withLock {
        val current = settingsRepository.observeSettings().first().equalizer
        val updated = update(current)
        if (updated != current) settingsRepository.setEqualizer(updated)
    }

    override suspend fun savePreset(preset: EqualizerPreset, source: EqualizerPresetSource) {
        require(BuiltInEqualizerPresets.find(preset.id) == null) { "Built-in presets are immutable" }
        val safe = preset.validated()
        val existing = dao.getPreset(safe.id)
        val now = System.currentTimeMillis()
        dao.upsertPreset(
            EqualizerPresetEntity(
                id = safe.id,
                name = safe.name,
                description = safe.description,
                iconKey = safe.iconKey,
                colorArgb = safe.colorArgb,
                category = "USER",
                source = source.name,
                payloadVersion = safe.formatVersion,
                payloadJson = json.encodeToString(safe),
                createdAtEpochMs = existing?.createdAtEpochMs ?: now,
                updatedAtEpochMs = now,
            ),
        )
    }

    override suspend fun duplicatePreset(id: String, newName: String): String {
        val source = presets.first().firstOrNull { it.id == id }
            ?: error("Unknown equalizer preset: $id")
        val newId = "user:${UUID.randomUUID()}"
        savePreset(
            preset = source.copy(id = newId, name = newName.take(100).ifBlank { "${source.name} copy" }),
            source = if (BuiltInEqualizerPresets.find(id) != null) {
                EqualizerPresetSource.FORKED_BUILTIN
            } else {
                EqualizerPresetSource.USER
            },
        )
        return newId
    }

    override suspend fun deletePreset(id: String) {
        require(BuiltInEqualizerPresets.find(id) == null) { "Built-in presets are immutable" }
        change { if (it.activePresetId == id) it.copy(activePresetId = BUILTIN_FLAT_EQUALIZER_ID) else it }
        dao.deletePresetAndAssignments(id)
    }

    override suspend fun assignPreset(
        targetType: EqualizerAssignmentTargetType,
        targetKey: String,
        presetId: String,
        priority: Int,
        enabled: Boolean,
    ) {
        require(targetKey.isNotBlank()) { "Assignment key is blank" }
        require(presets.first().any { it.id == presetId }) { "Unknown equalizer preset: $presetId" }
        upsertAssignment(
            targetType = targetType,
            targetKey = targetKey,
            presetId = presetId,
            configuration = null,
            sourcePresetId = presetId,
            sourcePresetName = presets.first().firstOrNull { it.id == presetId }?.name,
            copiedAtEpochMs = 0L,
            priority = priority,
            enabled = enabled,
        )
    }

    override suspend fun assignConfiguration(
        targetType: EqualizerAssignmentTargetType,
        targetKey: String,
        configuration: EqualizerPreset,
        sourcePresetId: String?,
        sourcePresetName: String?,
        priority: Int,
        enabled: Boolean,
    ) {
        require(targetKey.isNotBlank()) { "Assignment key is blank" }
        val safe = configuration.validated()
        val now = System.currentTimeMillis()
        upsertAssignment(
            targetType = targetType,
            targetKey = targetKey,
            presetId = sourcePresetId ?: safe.id,
            configuration = safe,
            sourcePresetId = sourcePresetId,
            sourcePresetName = sourcePresetName,
            copiedAtEpochMs = now,
            priority = priority,
            enabled = enabled,
        )
    }

    private suspend fun upsertAssignment(
        targetType: EqualizerAssignmentTargetType,
        targetKey: String,
        presetId: String,
        configuration: EqualizerPreset?,
        sourcePresetId: String?,
        sourcePresetName: String?,
        copiedAtEpochMs: Long,
        priority: Int,
        enabled: Boolean,
    ) {
        val existing = dao.getAssignment(targetType.name, targetKey)
        val now = System.currentTimeMillis()
        dao.upsertAssignment(
            EqualizerAssignmentEntity(
                id = existing?.id ?: "assignment:${UUID.randomUUID()}",
                targetType = targetType.name,
                targetKey = targetKey,
                presetId = presetId,
                configurationJson = configuration?.let { json.encodeToString(it) },
                sourcePresetId = sourcePresetId,
                sourcePresetNameAtCopyTime = sourcePresetName,
                copiedAtEpochMs = copiedAtEpochMs,
                enabled = enabled,
                priority = priority,
                createdAtEpochMs = existing?.createdAtEpochMs ?: now,
                updatedAtEpochMs = now,
            ),
        )
    }

    override suspend fun setAssignmentEnabled(id: String, enabled: Boolean) {
        dao.setAssignmentEnabled(id, enabled, System.currentTimeMillis())
    }

    override suspend fun removeAssignment(targetType: EqualizerAssignmentTargetType, targetKey: String) {
        dao.getAssignment(targetType.name, targetKey)?.let { dao.deleteAssignment(it.id) }
    }

    private fun EqualizerPresetEntity.decodeSafely(): EqualizerPreset? =
        runCatching { json.decodeFromString<EqualizerPreset>(payloadJson).validated() }.getOrNull()

    private fun EqualizerAssignmentEntity.toDomainSafely(): EqualizerAssignment? = runCatching {
        EqualizerAssignment(
            id = id,
            targetType = EqualizerAssignmentTargetType.valueOf(targetType),
            targetKey = targetKey,
            presetId = presetId,
            configurationSnapshot = configurationJson?.let { payload ->
                runCatching { json.decodeFromString<EqualizerPreset>(payload).validated() }.getOrNull()
            },
            sourcePresetId = sourcePresetId,
            sourcePresetNameAtCopyTime = sourcePresetNameAtCopyTime,
            copiedAtEpochMs = copiedAtEpochMs,
            enabled = enabled,
            priority = priority,
        )
    }.getOrNull()
}
