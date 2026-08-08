package com.tanos.inami.data

import com.tanos.inami.model.EqualizerAssignment
import com.tanos.inami.model.EqualizerAssignmentTargetType
import org.junit.Assert.assertEquals
import org.junit.Test

class EqualizerAssignmentResolverTest {
    @Test
    fun specificOutputWinsAndDisabledAssignmentsAreIgnored() {
        val assignments = listOf(
            assignment("artist", EqualizerAssignmentTargetType.ARTIST, "artist:artist", "artist-preset"),
            assignment("album", EqualizerAssignmentTargetType.ALBUM, "album:album", "album-preset"),
            assignment("output", EqualizerAssignmentTargetType.USB_DAC, "usb_dac:dac", "output-preset"),
            assignment("disabled", EqualizerAssignmentTargetType.USB_DAC, "usb_dac:dac", "disabled-preset", enabled = false, priority = 99),
        )

        val resolved = EqualizerAssignmentResolver().resolvePresetId(
            assignments = assignments,
            context = EqualizerAssignmentContext(
                outputKeys = listOf(EqualizerAssignmentTargetType.USB_DAC to "usb_dac:dac"),
                albumKey = "album:album",
                artistKey = "artist:artist",
            ),
            globalPresetId = "global-preset",
            automationEnabled = true,
        )

        assertEquals("output-preset", resolved)
    }

    private fun assignment(
        id: String,
        type: EqualizerAssignmentTargetType,
        key: String,
        presetId: String,
        enabled: Boolean = true,
        priority: Int = 0,
    ) = EqualizerAssignment(id, type, key, presetId, enabled, priority)
}
