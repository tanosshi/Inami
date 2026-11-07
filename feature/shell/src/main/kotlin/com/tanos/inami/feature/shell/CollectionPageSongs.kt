package com.tanos.inami.feature.shell

import com.tanos.inami.common.TrackMatching
import com.tanos.inami.model.ArtistCredit
import com.tanos.inami.model.Song
import com.tanos.inami.model.withoutReleaseSuffix

/**
 * Songs an album or artist page shows. The tracks already come from the library for that album or artist, so
 * names only narrow out strays: they are compared the way lists show them (release suffixes off, lead artist of
 * a multi-artist credit), on both this phone's and another device's library. A name check never empties a page
 * that has tracks; when names disagree, as when the other device's display settings differ, every track stays.
 */
fun albumPageSongs(tracks: List<Song>, albumName: String?): List<Song> {
    val wanted = albumName?.let(::collectionNameKey)?.takeIf(String::isNotEmpty) ?: return tracks
    return tracks.filter { collectionNameKey(it.album) == wanted }.ifEmpty { tracks }
}

fun artistPageSongs(tracks: List<Song>, artistName: String?, grouped: Boolean): List<Song> {
    if (grouped) return tracks.withoutCrossSpellingDuplicates()
    val wanted = artistName?.let(::creditKeys)?.takeIf(Set<String>::isNotEmpty) ?: return tracks
    return tracks.filter { song -> creditKeys(song.artist).any(wanted::contains) }.ifEmpty { tracks }
}

/** Keys an artist page matches on: the whole credit, its lead artist and every credited artist. */
internal fun creditKeys(credit: String): Set<String> {
    val cleaned = credit.replace(BracketedFeature, " ").withoutReleaseSuffix()
    return buildSet {
        add(collectionNameKey(cleaned))
        ArtistCredit.split(cleaned).forEach { add(collectionNameKey(it)) }
    }.filterTo(HashSet(), String::isNotEmpty)
}

internal fun collectionNameKey(name: String): String = TrackMatching.normalize(name.withoutReleaseSuffix())
    .replace(TopicSuffix, "")
    .replace(NonAlphanumeric, "")

private val BracketedFeature = Regex("""\s*[(\[]\s*(?:feat\.?|ft\.?|featuring|with)\s+[^)\]]*[)\]]""", RegexOption.IGNORE_CASE)
private val TopicSuffix = Regex("\\s*-\\s*topic$")
private val NonAlphanumeric = Regex("[^\\p{L}\\p{N}]+")
