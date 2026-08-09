package com.tanos.inami.feature.shell.settings.equalizer

import com.tanos.inami.model.BuiltInEqualizerPresets
import com.tanos.inami.model.EqualizerPreset
import com.tanos.inami.model.hasSameConfigurationAs

enum class PresetKind { BUILT_IN, USER }

enum class PresetSaveMode { UPDATE_EXISTING, SAVE_AS_NEW }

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
    val saveDialogVisible: Boolean = false,
    val saveMode: PresetSaveMode? = null,
    val pendingNavigation: PendingEditorNavigation? = null,
    val leaveReady: Boolean = false,
) {
    val isDirty: Boolean
        get() = !workingPreset.hasSameConfigurationAs(savedBaseline)

    companion object {
        fun fromPreset(preset: EqualizerPreset): EqualizerEditorState = EqualizerEditorState(
            initialized = true,
            sourcePresetId = preset.id,
            sourcePresetKind = if (BuiltInEqualizerPresets.find(preset.id) == null) {
                PresetKind.USER
            } else {
                PresetKind.BUILT_IN
            },
            savedBaseline = preset,
            workingPreset = preset,
        )
    }
}
