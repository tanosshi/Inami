package com.tanos.inami.data

import com.tanos.inami.model.EqualizerAssignment
import com.tanos.inami.model.EqualizerAssignmentTargetType
import com.tanos.inami.model.EqualizerPreset
import java.util.Locale
import javax.inject.Inject

fun equalizerAlbumAssignmentKey(album: String): String = "album:${album.stableAssignmentPart()}"

fun equalizerArtistAssignmentKey(artist: String): String = "artist:${artist.stableAssignmentPart()}"

private fun String.stableAssignmentPart(): String = trim()
    .lowercase(Locale.US)
    .replace(Regex("""\s+"""), " ")
    .take(120)

data class EqualizerAssignmentContext(
    val outputKeys: List<Pair<EqualizerAssignmentTargetType, String>> = emptyList(),
    val albumKey: String? = null,
    val artistKey: String? = null,
    val temporaryPresetId: String? = null,
)

class EqualizerAssignmentResolver @Inject constructor() {
    fun resolvePreset(
        assignments: List<EqualizerAssignment>,
        presets: List<EqualizerPreset>,
        context: EqualizerAssignmentContext,
        globalPreset: EqualizerPreset,
        automationEnabled: Boolean,
    ): EqualizerPreset {
        context.temporaryPresetId?.let { temporaryId ->
            presets.firstOrNull { it.id == temporaryId }?.let { return it }
        }
        if (!automationEnabled) return globalPreset
        val assignment = resolveAssignment(assignments, context) ?: return globalPreset
        return assignment.configurationSnapshot
            ?: presets.firstOrNull { it.id == assignment.presetId }
            ?: globalPreset
    }

    fun resolvePresetId(
        assignments: List<EqualizerAssignment>,
        context: EqualizerAssignmentContext,
        globalPresetId: String,
        automationEnabled: Boolean,
    ): String {
        context.temporaryPresetId?.let { return it }
        if (!automationEnabled) return globalPresetId
        return resolveAssignment(assignments, context)?.presetId ?: globalPresetId
    }

    private fun resolveAssignment(
        assignments: List<EqualizerAssignment>,
        context: EqualizerAssignmentContext,
    ): EqualizerAssignment? {
        val enabled = assignments.filter(EqualizerAssignment::enabled)
        context.outputKeys.forEach { (type, key) ->
            enabled.best(type, key)?.let { return it }
        }
        context.albumKey?.let { key ->
            enabled.best(EqualizerAssignmentTargetType.ALBUM, key)?.let { return it }
        }
        context.artistKey?.let { key ->
            enabled.best(EqualizerAssignmentTargetType.ARTIST, key)?.let { return it }
        }
        return null
    }

    private fun List<EqualizerAssignment>.best(
        type: EqualizerAssignmentTargetType,
        key: String,
    ): EqualizerAssignment? = asSequence()
        .filter { it.targetType == type && it.targetKey == key }
        .maxWithOrNull(compareBy<EqualizerAssignment> { it.priority }.thenBy { it.id })
}
