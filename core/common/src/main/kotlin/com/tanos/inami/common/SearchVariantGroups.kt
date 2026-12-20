package com.tanos.inami.common

import com.tanos.inami.model.ArtistCredit
import com.tanos.inami.model.HangulAlias
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.StreamSource

data class TrackGroup(
    val lead: RemoteTrack,
    val versions: List<RemoteTrack> = emptyList(),
) {
    val key: String = lead.backend.name + ":" + lead.sourceUrl
}

fun groupTrackVersions(tracks: List<RemoteTrack>): List<TrackGroup> {
    if (tracks.size < 2) return tracks.map { TrackGroup(it) }
    val groups = ArrayList<TrackGroup>(tracks.size)
    val familyIndex = HashMap<String, MutableList<Int>>()
    tracks.forEach { track ->
        val key = familyKey(track)
        val family = key?.let { familyIndex.getOrPut(it, ::mutableListOf) }
        val existing = family?.firstOrNull { sameAct(groups[it].lead, track) }
        if (existing != null) {
            val group = groups[existing]
            groups[existing] = group.copy(versions = group.versions + track)
        } else {
            groups += TrackGroup(track)
            family?.add(groups.lastIndex)
        }
    }
    return groups
}

private fun familyKey(track: RemoteTrack): String? {
    if (track.backend == StreamSource.SOULSEEK) return null
    val words = TrackMatching.normalize(latinTitle(track.title))
        .split(' ').filter(String::isNotEmpty)
    return words.takeIf(List<String>::isNotEmpty)?.joinToString(" ")
}

/**
 * The title without brackets, read in Latin when it has a Hangul twin: "캐치 캐치 (Catch Catch) (PUNK Ver.)" and
 * "Catch Catch" share "Catch Catch", while the version bracket still stays out of the family name.
 */
private fun latinTitle(title: String): String {
    val stripped = BRACKETED.replace(title, " ")
    HangulAlias.latinName(stripped)?.let { return it }
    if (stripped.any { it in 'a'..'z' || it in 'A'..'Z' }) return stripped
    val twin = BRACKETED.findAll(title).map { it.value.drop(1).dropLast(1) }
        .firstOrNull { inner -> inner.any { it in 'a'..'z' || it in 'A'..'Z' } }
    return if (twin != null && HangulAlias.latinName("$stripped ($twin)") != null) twin else stripped
}

private fun sameAct(lead: RemoteTrack, track: RemoteTrack): Boolean {
    val left = actWords(lead)
    val right = actWords(track)
    if (left.isEmpty() || right.isEmpty()) return false
    return left.containsAll(right) || right.containsAll(left)
}

private fun actWords(track: RemoteTrack): Set<String> =
    TrackMatching.normalize(ArtistCredit.primary(track.artist.orEmpty()))
        .split(' ').filter { it.length > 1 }.toSet()

private val BRACKETED = Regex("[(\\[{【][^)\\]}】]*[)\\]}】]")
