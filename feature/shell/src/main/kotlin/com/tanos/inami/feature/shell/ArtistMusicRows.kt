package com.tanos.inami.feature.shell

import androidx.compose.runtime.Immutable
import com.tanos.inami.model.ReleaseType

enum class ArtistMusicSort(val label: String) {
    NEWEST("Newest first"),
    OLDEST("Oldest first"),
    NAME("A to Z"),
}

@Immutable
data class ArtistSongUi(
    /** Unique in the list; the same song can sit on a single and on the album. */
    val key: String,
    /** What the player and the resolver know the song by. */
    val mediaKey: String,
    val title: String,
    val number: Int = 0,
    val detail: String = "",
    val artwork: String? = null,
)

@Immutable
data class ArtistReleaseUi(
    val key: String,
    val title: String,
    val type: ReleaseType? = null,
    val year: Int? = null,
    val artwork: String? = null,
    /** Null until the release's songs are known. */
    val songs: List<ArtistSongUi>? = null,
    val durationMs: Long = 0L,
    val failed: Boolean = false,
    /** False for songs without an album tag: there is no album page behind them. */
    val hasPage: Boolean = true,
) {
    /** A release that needs no header of its own: one row says it all. */
    val isSolo: Boolean
        get() = songs?.size == 1 || (type == ReleaseType.SINGLE && songs.isNullOrEmpty())
}

/** Songs that belong to no release of the artist, listed after the releases. */
@Immutable
data class ArtistLooseSongs(val title: String, val songs: List<ArtistSongUi>)

/** One line of an artist's music list. [index] and [count] place it in its connected group. */
@Immutable
sealed interface ArtistMusicRow {
    val key: String

    data class Section(val title: String, val count: Int) : ArtistMusicRow {
        override val key: String get() = "section:$title"
    }

    data class ReleaseHeader(val release: ArtistReleaseUi, val expanded: Boolean, val count: Int) : ArtistMusicRow {
        override val key: String get() = "release:${release.key}"
    }

    data class ReleaseSong(val song: ArtistSongUi, val index: Int, val count: Int) : ArtistMusicRow {
        override val key: String get() = "song:${song.key}"
    }

    data class SoloRelease(val release: ArtistReleaseUi, val index: Int, val count: Int) : ArtistMusicRow {
        override val key: String get() = "release:${release.key}"
    }

    data class LooseSong(val song: ArtistSongUi, val index: Int, val count: Int) : ArtistMusicRow {
        override val key: String get() = "song:${song.key}"
    }
}

internal fun List<ArtistReleaseUi>.sortedFor(sort: ArtistMusicSort): List<ArtistReleaseUi> = when (sort) {
    ArtistMusicSort.NEWEST -> sortedByDescending { it.year ?: 0 }
    // Reversed first, so releases of one year run oldest first too; unknown years stay last either way.
    ArtistMusicSort.OLDEST -> asReversed().sortedBy { it.year ?: Int.MAX_VALUE }
    ArtistMusicSort.NAME -> sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER, ArtistReleaseUi::title))
}

/** [releases] in the order the list shows them: by type when they have one, sorted within it. */
internal fun List<ArtistReleaseUi>.inListOrder(sort: ArtistMusicSort): List<ArtistReleaseUi> =
    sortedFor(sort).sortedBy { it.type?.ordinal ?: 0 }

/** Lines for [releases], which must already be [inListOrder]. */
internal fun artistMusicRows(
    releases: List<ArtistReleaseUi>,
    collapsed: Set<String> = emptySet(),
    loose: List<ArtistLooseSongs> = emptyList(),
): List<ArtistMusicRow> = buildList {
    var index = 0
    var section: ReleaseType? = null
    while (index < releases.size) {
        val release = releases[index]
        val type = release.type
        if (type != null && type != section) {
            section = type
            add(ArtistMusicRow.Section(type.pluralLabel, releases.count { it.type == type }))
        }
        if (release.isSolo) {
            val end = (index until releases.size).firstOrNull { !releases[it].isSolo || releases[it].type != type }
                ?: releases.size
            for (position in index until end) {
                add(ArtistMusicRow.SoloRelease(releases[position], position - index, end - index))
            }
            index = end
            continue
        }
        val songs = release.songs.orEmpty()
        val expanded = songs.isNotEmpty() && release.key !in collapsed
        val count = if (expanded) songs.size + 1 else 1
        add(ArtistMusicRow.ReleaseHeader(release, expanded, count))
        if (expanded) songs.forEachIndexed { position, song -> add(ArtistMusicRow.ReleaseSong(song, position + 1, count)) }
        index++
    }
    loose.forEach { group ->
        if (group.songs.isEmpty()) return@forEach
        add(ArtistMusicRow.Section(group.title, group.songs.size))
        group.songs.forEachIndexed { position, song -> add(ArtistMusicRow.LooseSong(song, position, group.songs.size)) }
    }
}

internal val ReleaseType.pluralLabel: String
    get() = when (this) {
        ReleaseType.ALBUM -> "Albums"
        ReleaseType.EP -> "EPs"
        ReleaseType.SINGLE -> "Singles"
    }

internal fun songClock(durationMs: Long): String {
    val seconds = (durationMs / 1_000L).coerceAtLeast(0L)
    val hours = seconds / 3_600L
    val minutes = seconds / 60L % 60L
    val rest = (seconds % 60L).toString().padStart(2, '0')
    return if (hours > 0L) "$hours:${minutes.toString().padStart(2, '0')}:$rest" else "$minutes:$rest"
}

/** "45 min" or "1 h 12 min"; null when the length is unknown. */
internal fun listeningTime(durationMs: Long): String? {
    if (durationMs <= 0L) return null
    val minutes = (durationMs / 60_000L).coerceAtLeast(1L)
    val hours = minutes / 60L
    val rest = minutes % 60L
    return when {
        hours == 0L -> "$rest min"
        rest == 0L -> "$hours h"
        else -> "$hours h $rest min"
    }
}

internal fun countOf(count: Int, noun: String): String = "$count $noun${if (count == 1) "" else "s"}"
