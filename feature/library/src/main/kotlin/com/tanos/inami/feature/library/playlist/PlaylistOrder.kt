package com.tanos.inami.feature.library.playlist

import androidx.compose.runtime.Immutable
import com.tanos.inami.model.PlaylistSort
import com.tanos.inami.model.PlaylistSortField
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.Song
import java.util.Locale

/** A playlist's songs as sorted for the screen. [items] is null while they are in the playlist's own order. */
@Immutable
data class PlaylistOrder<T>(
    /** The playlist this was made for; null before its remembered sort is known. */
    val playlistKey: String? = null,
    val sort: PlaylistSort = PlaylistSort(),
    val items: List<T>? = null,
)

/** What the track list needs to show a playlist sorted and to change that. */
internal class PlaylistOrderUi(
    val sort: PlaylistSort,
    val rows: List<PlaylistDisplayRow>?,
    val onSort: (PlaylistSort) -> Unit,
)

private class SortKey<T>(val item: T, val text: String, val number: Long)

/** Null for the playlist's own order. Songs that miss the value stay at the end in both directions, ties keep their order. */
internal fun <T> List<T>.sortedForPlaylist(sort: PlaylistSort, track: (T) -> TrackFacts): List<T>? {
    if (sort.isPlaylistOrder) return null
    if (sort.field == PlaylistSortField.PLAYLIST_ORDER) return asReversed().toList()
    val (known, unknown) = map { item ->
        val facts = track(item)
        when (sort.field) {
            PlaylistSortField.TITLE -> SortKey(item, facts.title.sortText(), 0L)
            PlaylistSortField.ARTIST -> SortKey(item, facts.artist.sortText(), 0L)
            PlaylistSortField.ALBUM -> SortKey(item, facts.album.sortText(), 0L)
            else -> SortKey(item, "", facts.durationMs)
        }
    }.partition { if (sort.field == PlaylistSortField.DURATION) it.number > 0L else it.text.isNotEmpty() }
    val ascending = compareBy<SortKey<T>>({ it.text }, { it.number })
    val sorted = known.sortedWith(if (sort.descending) ascending.reversed() else ascending)
    return (sorted + unknown).map { it.item }
}

internal fun List<PlaylistDisplayRow>.songs(): List<Song> = mapNotNull { (it as? PlaylistDisplayRow.Local)?.song }

internal class TrackFacts(val title: String, val artist: String, val album: String, val durationMs: Long)

internal fun PlaylistDisplayRow.facts(): TrackFacts = when (this) {
    is PlaylistDisplayRow.Local -> TrackFacts(song.title, song.artist, song.album, song.durationMs)
    is PlaylistDisplayRow.Online -> track.facts()
    is PlaylistDisplayRow.Pending -> item.pending.remoteTrack.facts()
}

internal fun RemoteTrack.facts() = TrackFacts(title, artist.orEmpty(), album.orEmpty(), durationMs)

private fun String.sortText(): String = trim().lowercase(Locale.ROOT)
