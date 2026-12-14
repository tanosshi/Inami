package com.tanos.inami.common

import com.tanos.inami.model.ArtistCredit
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
    val words = TrackMatching.normalize(BRACKETED.replace(track.title, " "))
        .split(' ').filter(String::isNotEmpty)
    return words.takeIf(List<String>::isNotEmpty)?.joinToString(" ")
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
