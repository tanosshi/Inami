package com.tanos.inami.data

import com.tanos.inami.model.EqualizerAssignment
import com.tanos.inami.model.EqualizerAssignmentTargetType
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
    fun resolvePresetId(
        assignments: List<EqualizerAssignment>,
        context: EqualizerAssignmentContext,
        globalPresetId: String,
        automationEnabled: Boolean,
    ): String {
        context.temporaryPresetId?.let { return it }
        if (!automationEnabled) return globalPresetId
        val enabled = assignments.filter(EqualizerAssignment::enabled)
        context.outputKeys.forEach { (type, key) ->
            enabled.best(type, key)?.let { return it.presetId }
        }
        context.albumKey?.let { enabled.best(EqualizerAssignmentTargetType.ALBUM, it)?.let { match -> return match.presetId } }
        context.artistKey?.let { enabled.best(EqualizerAssignmentTargetType.ARTIST, it)?.let { match -> return match.presetId } }
        return globalPresetId
    }

    private fun List<EqualizerAssignment>.best(
        type: EqualizerAssignmentTargetType,
        key: String,
    ): EqualizerAssignment? = asSequence()
        .filter { it.targetType == type && it.targetKey == key }
        .maxWithOrNull(compareBy<EqualizerAssignment> { it.priority }.thenBy { it.id })
}
