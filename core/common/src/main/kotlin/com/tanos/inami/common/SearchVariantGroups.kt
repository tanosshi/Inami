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

/**
 * One row per song version, for lists with no room to expand a group: "Song (Official Video)" and the topic upload of
 * "Song" by the same act fold under whichever comes first, while "Song (Live)" or a remix keeps its own row.
 */
fun collapseTrackVersions(tracks: List<RemoteTrack>): List<RemoteTrack> {
    if (tracks.size < 2) return tracks
    val kept = ArrayList<RemoteTrack>(tracks.size)
    val seenUploads = HashSet<String>(tracks.size)
    val byVersion = HashMap<String, MutableList<Int>>()
    tracks.forEach { track ->
        if (!seenUploads.add(track.backend.name + ":" + track.sourceId)) return@forEach
        val family = familyKey(track)?.let { byVersion.getOrPut(it + VERSION_SEPARATOR + versionTags(track.title), ::mutableListOf) }
        if (family?.any { sameAct(kept[it], track) } == true) return@forEach
        kept += track
        family?.add(kept.lastIndex)
    }
    return kept
}

/**
 * Identity of one version of a song by its lead act, for de-duplicating rows that never meet in one list (queued
 * radio pages, merged feeds). Upload decorations drop out; version tags such as "live" or "slowed" stay in.
 */
fun songVersionKey(title: String, artist: String?): String {
    val family = (familyOf(title) ?: TrackMatching.normalize(title)).wordsOnly()
    val act = actWordsOf(artist).joinToString(" ").wordsOnly().split(' ').sorted().joinToString(" ")
    return family + VERSION_SEPARATOR + versionTags(title) + VERSION_SEPARATOR + act
}

private fun String.wordsOnly(): String = replace(NON_WORD, " ").trim()

private fun versionTags(title: String): String = TrackMatching.variantsOf(title).sorted().joinToString(",")

private fun familyKey(track: RemoteTrack): String? =
    if (track.backend == StreamSource.SOULSEEK) null else familyOf(track.title)

private fun familyOf(title: String): String? {
    val words = TrackMatching.normalize(latinTitle(title))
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

private fun actWords(track: RemoteTrack): Set<String> = actWordsOf(track.artist)

private fun actWordsOf(artist: String?): Set<String> =
    TrackMatching.normalize(ArtistCredit.primary(artist.orEmpty()))
        .split(' ').filter { it.length > 1 }.toSet()

private const val VERSION_SEPARATOR = "\u001f"
private val NON_WORD = Regex("[^\\p{L}\\p{N}]+")
private val BRACKETED = Regex("[(\\[{【][^)\\]}】]*[)\\]}】]")
