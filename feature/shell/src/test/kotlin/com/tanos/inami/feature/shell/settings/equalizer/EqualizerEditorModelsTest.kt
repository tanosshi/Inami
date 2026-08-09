package com.tanos.inami.feature.shell.settings.equalizer

import com.tanos.inami.model.BuiltInEqualizerPresets
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EqualizerEditorModelsTest {
    @Test
    fun editingBuiltInChangesOnlyWorkingDraft() {
        val source = BuiltInEqualizerPresets.all.first { it.bands.isNotEmpty() }
        val editor = EqualizerEditorState.fromPreset(source)
        val edited = editor.copy(
            workingPreset = source.copy(
                bands = source.bands.mapIndexed { index, band ->
                    if (index == 0) band.copy(gainDb = band.gainDb + 0.1) else band
                },
            ),
        )

        assertEquals(PresetKind.BUILT_IN, edited.sourcePresetKind)
        assertEquals(source, edited.savedBaseline)
        assertTrue(edited.isDirty)
        assertFalse(editor.isDirty)
    }
}
