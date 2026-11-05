package com.tanos.inami.data.scan

import com.tanos.inami.common.LibraryStreams
import com.tanos.inami.database.SongEntity
import com.tanos.inami.model.ArtistCredit
import com.tanos.inami.model.DuplicateKeepPreference
import com.tanos.inami.model.DuplicateRules
import java.util.Locale

data class DuplicateGroup(val keeperId: Long, val duplicateIds: List<Long>)

internal fun resolveDuplicates(songs: List<SongEntity>, rules: DuplicateRules = DuplicateRules()): List<DuplicateGroup> {
    val groups = mutableListOf<DuplicateGroup>()
    val tolerance = rules.durationToleranceMs.toLong().coerceAtLeast(0L)
    songs
        .groupBy { "${duplicateTitleKey(it.title, rules.matchSimilarTitles)}|${duplicateArtistKey(it.artist)}" }
        .values
        .forEach { sameSong ->
            if (sameSong.size < 2) return@forEach
            val sorted = sameSong.sortedBy { it.durationMs }
            var cluster = mutableListOf(sorted.first())
            fun flush() {
                if (cluster.size >= 2) {
                    val keeper = cluster.maxWith(keeperOrder(rules.keep))
                    groups += DuplicateGroup(
                        keeperId = keeper.id,
                        duplicateIds = cluster.map { it.id }.filter { it != keeper.id },
                    )
                }
            }
            sorted.drop(1).forEach { song ->
                if (song.durationMs - cluster.last().durationMs <= tolerance) {
                    cluster.add(song)
                } else {
                    flush()
                    cluster = mutableListOf(song)
                }
            }
            flush()
        }
    return groups
}

private fun keeperOrder(keep: DuplicateKeepPreference): Comparator<SongEntity> {
    val quality = compareBy<SongEntity>({ it.isLossless() }, { it.bitrate ?: 0 }, { it.sampleRate ?: 0 })
    val tags = compareBy<SongEntity> { it.metadataScore() }
    val descriptive = compareBy<SongEntity> { it.title.contains('(') }
    val primary = when (keep) {
        DuplicateKeepPreference.BEST_QUALITY -> quality.then(descriptive).then(tags)
        DuplicateKeepPreference.MOST_COMPLETE -> tags.then(quality).then(descriptive)
    }
    // A file on the device always beats the online copy of the same song.
    return compareBy<SongEntity> { !LibraryStreams.isStream(it.mediaUri) }.then(primary).thenBy { it.id }
}

private fun SongEntity.isLossless(): Boolean =
    mimeType.lowercase(Locale.ROOT).let { mime -> LOSSLESS_MIME_HINTS.any(mime::contains) }

internal fun SongEntity.metadataScore(): Int = listOf(
    year != null,
    !artworkUri.isNullOrBlank(),
    sampleRate != null,
    trackNumber != null,
    discNumber != null,
    album.isNotBlank(),
    trackGainDb != null,
).count { it }

internal fun duplicateTitleKey(title: String, similar: Boolean): String {
    var value = title.trim()
    if (similar) {
        value = value.replace(BRACKETED_VERSION, " ")
            .replace(DASHED_VERSION, " ")
            .replace(BRACKETED_FEATURE, " ")
            .replace(TRAILING_FEATURE, " ")
    }
    return value.lowercase(Locale.ROOT).matchText()
}

internal fun duplicateArtistKey(artist: String): String {
    val lead = ArtistCredit.primary(artist.replace(BRACKETED_FEATURE, " "))
    return lead.lowercase(Locale.ROOT).matchText().ifEmpty { artist.lowercase(Locale.ROOT).trim() }
}

private fun String.matchText(): String =
    map { if (it.isLetterOrDigit()) it else ' ' }.joinToString("").split(' ').filter(String::isNotEmpty).joinToString(" ")

private const val VERSION_TAG =
    """(?:\d{4}\s+)?(?:digital(?:ly)?\s+)?(?:remaster(?:ed)?|re-?master(?:ed)?|deluxe|expanded|anniversary|mono|stereo|""" +
        """single|album|explicit|clean|bonus\s+track|lp|edit(?:ion)?)(?:\s+(?:version|edition|mix|remaster))?(?:\s+\d{4})?"""

private val BRACKETED_VERSION = Regex("""\s*[(\[]\s*$VERSION_TAG\s*[)\]]""", RegexOption.IGNORE_CASE)
private val DASHED_VERSION = Regex("""\s+[-–—]\s+$VERSION_TAG\s*$""", RegexOption.IGNORE_CASE)
private val BRACKETED_FEATURE = Regex("""\s*[(\[]\s*(?:feat\.?|ft\.?|featuring|with)\s+[^)\]]*[)\]]""", RegexOption.IGNORE_CASE)
private val TRAILING_FEATURE = Regex("""\s+(?:feat\.?|ft\.?|featuring)\s+.*$""", RegexOption.IGNORE_CASE)
private val LOSSLESS_MIME_HINTS = listOf("flac", "alac", "wav", "aiff", "ape", "dsd", "dsf")
