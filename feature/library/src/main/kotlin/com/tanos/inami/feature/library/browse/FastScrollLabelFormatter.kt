package com.tanos.inami.feature.library.browse

import com.tanos.inami.feature.library.model.FolderNode
import com.tanos.inami.model.Album
import com.tanos.inami.model.Artist
import com.tanos.inami.model.Genre
import com.tanos.inami.model.Playlist
import com.tanos.inami.model.Song
import com.tanos.inami.model.SongPlayCount
import com.tanos.inami.model.SongListItem
import java.math.RoundingMode
import java.text.BreakIterator
import java.text.DateFormat
import java.text.NumberFormat
import java.util.Date
import java.util.Locale

internal fun trackFastScrollLabel(
    song: Song,
    field: LibrarySortField,
    index: Int,
    totalCount: Int,
    playStats: SongPlayCount?,
    locale: Locale,
): String = when (field) {
    LibrarySortField.MOST_PLAYED -> "${compactNumber(playStats?.playCount?.toLong() ?: 0L, locale)} plays"
    LibrarySortField.YEAR -> song.year.takeIf { it > 0 }?.toString() ?: "?"
    LibrarySortField.DURATION -> formatDuration(song.durationMs)
    LibrarySortField.TRACK_NUMBER -> song.trackNumber.takeIf { it > 0 }?.toString() ?: "?"
    LibrarySortField.FILE_SIZE -> formatFileSize(song.sizeBytes, locale)
    LibrarySortField.SHUFFLED,
    LibrarySortField.USUALLY_PLAYED_NOW,
    LibrarySortField.SKIP_RATE,
    -> positionLabel(index, totalCount, locale)
    LibrarySortField.TITLE -> unicodeBucket(song.title, locale)
    LibrarySortField.ARTIST -> unicodeBucket(song.artist, locale)
    LibrarySortField.ALBUM -> unicodeBucket(song.album, locale)
    LibrarySortField.DATE_ADDED -> localizedDate(song.dateAddedSec, locale)
    LibrarySortField.LAST_PLAYED -> playStats?.lastPlayedSec
        ?.takeIf { it > 0L }
        ?.let { localizedDate(it, locale) }
        ?: "Never"
}

internal fun trackFastScrollLabel(
    song: SongListItem,
    field: LibrarySortField,
    index: Int,
    totalCount: Int,
    locale: Locale,
): String = when (field) {
    LibrarySortField.MOST_PLAYED -> "${compactNumber(song.playCount.toLong(), locale)} plays"
    LibrarySortField.YEAR -> song.year.takeIf { it > 0 }?.toString() ?: "?"
    LibrarySortField.DURATION -> formatDuration(song.durationMs)
    LibrarySortField.TRACK_NUMBER -> song.trackNumber.takeIf { it > 0 }?.toString() ?: "?"
    LibrarySortField.FILE_SIZE -> formatFileSize(song.sizeBytes, locale)
    LibrarySortField.SHUFFLED,
    LibrarySortField.USUALLY_PLAYED_NOW,
    LibrarySortField.SKIP_RATE,
    -> positionLabel(index, totalCount, locale)
    LibrarySortField.TITLE -> unicodeBucket(song.title, locale)
    LibrarySortField.ARTIST -> unicodeBucket(song.artist, locale)
    LibrarySortField.ALBUM -> unicodeBucket(song.album, locale)
    LibrarySortField.DATE_ADDED -> localizedDate(song.dateAddedSec, locale)
    LibrarySortField.LAST_PLAYED -> song.lastPlayedSec
        ?.takeIf { it > 0L }
        ?.let { localizedDate(it, locale) }
        ?: "Never"
}

internal fun albumFastScrollLabel(
    album: Album,
    field: LibrarySortField,
    index: Int,
    totalCount: Int,
    locale: Locale,
): String = when (field) {
    LibrarySortField.ARTIST -> unicodeBucket(album.artistName, locale)
    LibrarySortField.YEAR -> album.year?.takeIf { it > 0 }?.toString() ?: "?"
    LibrarySortField.TRACK_NUMBER -> pluralCount(album.trackCount, "track", locale)
    LibrarySortField.SHUFFLED, LibrarySortField.USUALLY_PLAYED_NOW -> positionLabel(index, totalCount, locale)
    else -> unicodeBucket(album.name, locale)
}

internal fun artistFastScrollLabel(
    artist: Artist,
    field: LibrarySortField,
    index: Int,
    totalCount: Int,
    locale: Locale,
): String = when (field) {
    LibrarySortField.ALBUM -> pluralCount(artist.albumCount, "album", locale)
    LibrarySortField.TRACK_NUMBER -> pluralCount(artist.trackCount, "track", locale)
    LibrarySortField.SHUFFLED, LibrarySortField.USUALLY_PLAYED_NOW -> positionLabel(index, totalCount, locale)
    else -> unicodeBucket(artist.name, locale)
}

internal fun genreFastScrollLabel(
    genre: Genre,
    index: Int,
    totalCount: Int,
    shuffled: Boolean,
    locale: Locale,
): String = if (shuffled) {
    positionLabel(index, totalCount, locale)
} else {
    unicodeBucket(genre.name, locale)
}

internal fun folderFastScrollLabel(
    folder: FolderNode,
    index: Int,
    totalCount: Int,
    shuffled: Boolean,
    locale: Locale,
): String = if (shuffled) {
    positionLabel(index, totalCount, locale)
} else {
    unicodeBucket(folder.displayName, locale)
}

internal fun playlistFastScrollLabel(
    playlist: Playlist,
    field: LibrarySortField,
    index: Int,
    totalCount: Int,
    locale: Locale,
): String = when (field) {
    LibrarySortField.DATE_ADDED -> localizedDate(playlist.createdAtSec, locale)
    LibrarySortField.TRACK_NUMBER -> pluralCount(playlist.trackCount, "track", locale)
    LibrarySortField.SHUFFLED, LibrarySortField.USUALLY_PLAYED_NOW -> positionLabel(index, totalCount, locale)
    else -> unicodeBucket(playlist.name, locale)
}

internal fun playlistListFastScrollLabel(
    title: String,
    createdAtSec: Long?,
    field: LibrarySortField,
    index: Int,
    totalCount: Int,
    locale: Locale,
    lastPlayedSec: Long? = null,
): String = when (field) {
    LibrarySortField.LAST_PLAYED -> lastPlayedSec?.let { localizedDate(it, locale) } ?: "Not played yet"
    LibrarySortField.DATE_ADDED -> createdAtSec?.let { localizedDate(it, locale) } ?: "?"
    LibrarySortField.SHUFFLED, LibrarySortField.USUALLY_PLAYED_NOW -> positionLabel(index, totalCount, locale)
    else -> unicodeBucket(title, locale)
}

internal fun unicodeBucket(value: String?, locale: Locale): String {
    val text = value?.trim().orEmpty()
    if (text.isEmpty()) return "?"
    val iterator = characterIterator(locale)
    iterator.setText(text)
    var start = iterator.first()
    var end = iterator.next()
    while (end != BreakIterator.DONE) {
        val grapheme = text.substring(start, end)
        val firstCodePoint = grapheme.codePointAt(0)
        when {
            Character.isDigit(firstCodePoint) -> return "#"
            Character.isLetter(firstCodePoint) -> return grapheme.uppercase(locale)
        }
        start = end
        end = iterator.next()
    }
    return "#"
}

private val characterIterators = ThreadLocal<Pair<Locale, BreakIterator>>()

private fun characterIterator(locale: Locale): BreakIterator =
    characterIterators.get()?.takeIf { it.first == locale }?.second
        ?: BreakIterator.getCharacterInstance(locale).also { characterIterators.set(locale to it) }

internal fun positionLabel(index: Int, totalCount: Int, locale: Locale): String {
    val numbers = NumberFormat.getIntegerInstance(locale)
    val safeTotal = totalCount.coerceAtLeast(0)
    val position = if (safeTotal == 0) 0 else index.coerceIn(0, safeTotal - 1) + 1
    return "${numbers.format(position)} / ${numbers.format(safeTotal)}"
}

private fun localizedDate(epochSeconds: Long, locale: Locale): String {
    if (epochSeconds <= 0L) return "?"
    return DateFormat.getDateInstance(DateFormat.SHORT, locale).format(Date(epochSeconds * 1_000L))
}

private fun formatDuration(durationMs: Long): String {
    if (durationMs <= 0L) return "?"
    val totalSeconds = durationMs / 1_000L
    val hours = totalSeconds / 3_600L
    val minutes = totalSeconds % 3_600L / 60L
    val seconds = totalSeconds % 60L
    return if (hours > 0L) {
        "%d:%02d:%02d".format(Locale.ROOT, hours, minutes, seconds)
    } else {
        "%d:%02d".format(Locale.ROOT, minutes, seconds)
    }
}

private fun formatFileSize(bytes: Long, locale: Locale): String {
    if (bytes <= 0L) return "?"
    val mebibytes = bytes / (1_024.0 * 1_024.0)
    val value: Double
    val suffix: String
    if (mebibytes >= 1_024.0) {
        value = mebibytes / 1_024.0
        suffix = "GB"
    } else {
        value = mebibytes
        suffix = "MB"
    }
    val number = NumberFormat.getNumberInstance(locale).apply { maximumFractionDigits = 1 }
    return "${number.format(value)} $suffix"
}

private fun compactNumber(value: Long, locale: Locale): String {
    val absolute = kotlin.math.abs(value)
    if (absolute < 1_000L) return NumberFormat.getIntegerInstance(locale).format(value)
    val divisor = when {
        absolute >= 1_000_000_000L -> 1_000_000_000.0
        absolute >= 1_000_000L -> 1_000_000.0
        else -> 1_000.0
    }
    val suffix = when (divisor) {
        1_000_000_000.0 -> "B"
        1_000_000.0 -> "M"
        else -> "K"
    }
    val number = NumberFormat.getNumberInstance(locale).apply {
        maximumFractionDigits = 1
        roundingMode = RoundingMode.HALF_UP
    }
    return number.format(value / divisor) + suffix
}

private fun pluralCount(value: Int, singular: String, locale: Locale): String {
    val count = NumberFormat.getIntegerInstance(locale).format(value.coerceAtLeast(0))
    return "$count $singular${if (value == 1) "" else "s"}"
}
