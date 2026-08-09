package com.tanos.inami.feature.shell.settings.equalizer

import com.tanos.inami.model.BuiltInEqualizerPresets
import com.tanos.inami.model.EqualizerPreset
import com.tanos.inami.model.hasSameConfigurationAs
import com.tanos.inami.model.isSimpleCompatible
import com.tanos.inami.model.withResolvedEditorMetadata

enum class PresetKind { BUILT_IN, USER }

enum class PresetSaveMode { UPDATE_EXISTING, SAVE_AS_NEW }

enum class EqualizerGraphTool { SELECT, DRAW, ADD }

enum class EqualizerDrawSmoothing { LOW, MEDIUM, HIGH }

sealed interface PendingEditorNavigation {
    data object Leave : PendingEditorNavigation
    data class SelectPreset(val presetId: String) : PendingEditorNavigation
}

internal data class EqualizerEditorState(
    val initialized: Boolean = false,
    val sourcePresetId: String? = null,
    val sourcePresetKind: PresetKind = PresetKind.BUILT_IN,
    val savedBaseline: EqualizerPreset = BuiltInEqualizerPresets.flat,
    val workingPreset: EqualizerPreset = BuiltInEqualizerPresets.flat,
    val selectedBandId: String? = null,
    val soloBandId: String? = null,
    val gainRangeDb: Float = 12f,
    val graphTool: EqualizerGraphTool = EqualizerGraphTool.SELECT,
    val drawSmoothing: EqualizerDrawSmoothing = EqualizerDrawSmoothing.MEDIUM,
    val undoStack: List<EqualizerPreset> = emptyList(),
    val continuousEditStart: EqualizerPreset? = null,
    val drawStartPreset: EqualizerPreset? = null,
    val drawStartUndoSize: Int = 0,
    val curveFitRmsErrorDb: Double? = null,
    val curveFitMaximumErrorDb: Double? = null,
    val editorMessage: String? = null,
    val saveDialogVisible: Boolean = false,
    val saveMode: PresetSaveMode? = null,
    val pendingNavigation: PendingEditorNavigation? = null,
    val leaveReady: Boolean = false,
) {
    val isDirty: Boolean
        get() = !workingPreset.hasSameConfigurationAs(savedBaseline)

    companion object {
        fun fromPreset(preset: EqualizerPreset): EqualizerEditorState {
            val normalized = preset.withResolvedEditorMetadata { index -> "layout:${preset.id}:$index" }
            return EqualizerEditorState(
            initialized = true,
            sourcePresetId = normalized.id,
            sourcePresetKind = if (BuiltInEqualizerPresets.find(normalized.id) == null) {
                PresetKind.USER
            } else {
                PresetKind.BUILT_IN
            },
            savedBaseline = normalized,
            workingPreset = normalized,
            selectedBandId = normalized.bands.firstOrNull { it.isSimpleCompatible() }?.id
                ?: normalized.bands.firstOrNull()?.id,
        )
        }
    }
}
