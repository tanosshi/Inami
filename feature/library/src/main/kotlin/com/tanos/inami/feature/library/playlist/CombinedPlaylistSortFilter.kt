package com.tanos.inami.feature.library.playlist

import com.tanos.inami.data.CrossSyncPlaylistLink
import com.tanos.inami.feature.library.browse.LibraryFilterOption
import com.tanos.inami.feature.library.browse.LibrarySortDirection
import com.tanos.inami.feature.library.browse.LibrarySortField
import com.tanos.inami.feature.library.browse.LibrarySortFilterState
import com.tanos.inami.model.Playlist
import com.tanos.inami.model.YouTubeMusicPlaylist
import java.util.Locale

/** An entry of the playlists tab. */
internal sealed interface PlaylistTabItem {
    val key: String
    val title: String
    val createdAtSec: Long?
}

/** The liked songs of more than one account. */
internal data class LikedSongsItem(val sides: List<LikedSongsSide>, val artwork: String?) : PlaylistTabItem {
    override val key: String = "liked_songs"
    override val title: String = "Liked songs"
    override val createdAtSec: Long? = sides.firstNotNullOfOrNull { it.item.createdAtSec }
}

internal sealed interface PlaylistListItem : PlaylistTabItem {

    data class Local(
        val playlist: Playlist,
    ) : PlaylistListItem {
        override val key: String = "local_${playlist.id}"
        override val title: String = playlist.name
        override val createdAtSec: Long = playlist.createdAtSec
    }

    data class Online(
        val playlist: YouTubeMusicPlaylist,
        val linkedLocalId: Long?,
        override val createdAtSec: Long?,
    ) : PlaylistListItem {
        override val key: String = "ytm_${playlist.id}"
        override val title: String = playlist.title
    }
}

internal fun combinedPlaylistItems(
    entries: PlaylistListEntries,
    links: List<CrossSyncPlaylistLink>,
    favoriteLocalIds: Set<Long>,
    state: LibrarySortFilterState,
    habitScores: Map<Long, Double> = emptyMap(),
    autoPlaylistIds: Set<Long> = emptySet(),
    shuffle: (List<PlaylistListItem>) -> List<PlaylistListItem> = { it.shuffled() },
): List<PlaylistListItem> {
    val linksByRemoteId = links.associateBy { it.remotePlaylistId.normalizedRemoteId() }
    val items = entries.local.map(PlaylistListItem::Local) +
        entries.online.map { playlist ->
            val link = linksByRemoteId[playlist.id.normalizedRemoteId()]
            PlaylistListItem.Online(
                playlist = playlist,
                linkedLocalId = link?.localPlaylistId,
                createdAtSec = link?.createdAtSec,
            )
        }
    val filtered = if (LibraryFilterOption.LIKED in state.filters) {
        items.filter { item ->
            when (item) {
                is PlaylistListItem.Local -> item.playlist.id in favoriteLocalIds
                is PlaylistListItem.Online ->
                    item.linkedLocalId?.let(favoriteLocalIds::contains) == true
            }
        }
    } else {
        items
    }
    val byTitle = compareBy<PlaylistListItem>(
        { it.title.lowercase(Locale.ROOT) },
        PlaylistListItem::key,
    )
    val sorted = when (state.field) {
        LibrarySortField.DATE_ADDED -> filtered.sortedWith(
            compareBy<PlaylistListItem> { it.createdAtSec ?: Long.MIN_VALUE }
                .then(byTitle),
        )
        LibrarySortField.SHUFFLED -> shuffle(filtered)
        LibrarySortField.USUALLY_PLAYED_NOW -> filtered.sortedWith(
            compareByDescending<PlaylistListItem> { item ->
                when (item) {
                    is PlaylistListItem.Local -> habitScores[item.playlist.id]
                    is PlaylistListItem.Online -> item.linkedLocalId?.let(habitScores::get)
                } ?: 0.0
            }.then(byTitle),
        )
        else -> filtered.sortedWith(byTitle)
    }
    val ordered = if (state.direction == LibrarySortDirection.DESCENDING && state.field.hasDirection) {
        sorted.asReversed()
    } else {
        sorted
    }
    val withLiked = ordered.withLikedSongsFirst(links)
    if (!state.pinAutoPlaylists || autoPlaylistIds.isEmpty()) return withLiked
    val (auto, rest) = withLiked.partition { it is PlaylistListItem.Local && it.playlist.id in autoPlaylistIds }
    return auto + rest
}

private fun List<PlaylistListItem>.withLikedSongsFirst(links: List<CrossSyncPlaylistLink>): List<PlaylistListItem> {
    val liked = likedSongsSides(links).map { it.item }
    return if (liked.isEmpty()) this else liked + (this - liked.toSet())
}

private fun String.normalizedRemoteId(): String = removePrefix("VL")
