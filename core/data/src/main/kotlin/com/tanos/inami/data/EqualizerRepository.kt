package com.tanos.inami.data

import com.tanos.inami.model.EqualizerAssignment
import com.tanos.inami.model.EqualizerAssignmentTargetType
import com.tanos.inami.model.EqualizerPreset
import com.tanos.inami.model.EqualizerPresetSource
import kotlinx.coroutines.flow.Flow

data class EqualizerState(
    val enabled: Boolean,
    val activePreset: EqualizerPreset,
    val activePresetMissing: Boolean = false,
)

interface EqualizerRepository {
    val state: Flow<EqualizerState>
    val presets: Flow<List<EqualizerPreset>>
    val assignments: Flow<List<EqualizerAssignment>>

    suspend fun setEnabled(enabled: Boolean)
    suspend fun activatePreset(id: String)
    suspend fun savePreset(preset: EqualizerPreset, source: EqualizerPresetSource = EqualizerPresetSource.USER)
    suspend fun duplicatePreset(id: String, newName: String): String
    suspend fun deletePreset(id: String)
    suspend fun assignPreset(
        targetType: EqualizerAssignmentTargetType,
        targetKey: String,
        presetId: String,
        priority: Int = 0,
        enabled: Boolean = true,
    )
    suspend fun assignConfiguration(
        targetType: EqualizerAssignmentTargetType,
        targetKey: String,
        configuration: EqualizerPreset,
        sourcePresetId: String?,
        sourcePresetName: String?,
        priority: Int = 0,
        enabled: Boolean = true,
    )
    suspend fun setAssignmentEnabled(id: String, enabled: Boolean)
    suspend fun removeAssignment(targetType: EqualizerAssignmentTargetType, targetKey: String)
}
