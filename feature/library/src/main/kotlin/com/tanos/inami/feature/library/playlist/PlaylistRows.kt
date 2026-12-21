package com.tanos.inami.feature.library.playlist

import com.tanos.inami.data.PlaylistRowId
import com.tanos.inami.designsystem.artwork.PlaylistCollage
import com.tanos.inami.data.CrossSyncPlaylistLink
import com.tanos.inami.data.PendingCrossSyncState
import com.tanos.inami.data.PlaylistChange
import com.tanos.inami.data.PlaylistChangeKind
import com.tanos.inami.data.PlaylistOnlineRow
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.Song

internal val PlaylistDisplayRow.trackId: String?
    get() = when (this) {
        is PlaylistDisplayRow.Local -> null
        is PlaylistDisplayRow.Online -> track.sourceId
        is PlaylistDisplayRow.Pending -> item.pending.remoteTrack.sourceId
    }

sealed interface PlaylistDisplayRow {
    val key: String

    data class Local(
        val localIndex: Int,
        val song: Song,
    ) : PlaylistDisplayRow {
        override val key: String = "local_${song.id}"
    }

    /** An online song. [localSong] is its file when the list shows an online playlist whose song was downloaded. */
    data class Online(
        val track: RemoteTrack,
        val localSong: Song? = null,
    ) : PlaylistDisplayRow {
        override val key: String = "online_${track.sourceId}"
    }

    data class Pending(
        val item: PendingPlaylistTrackItem,
    ) : PlaylistDisplayRow {
        override val key: String = "online_${item.pending.remoteTrack.sourceId}"
    }
}

internal data class PlaylistRowPlan(
    val rows: List<PlaylistDisplayRow>,
    /** Songs shown as files, in order. Members whose file is gone and whose online row plays instead are left out. */
    val songs: List<Song>,
)

/**
 * One list out of the playlist's songs and its online rows. A song with a playable file stands for its online row; when
 * the file goes missing the online row takes the same place again. Other online rows follow the song they come after
 * online.
 */
internal fun planPlaylistRows(
    members: List<Song>,
    unavailable: Set<Long>,
    onlineRows: List<PlaylistOnlineRow>,
    pending: Map<String, PendingPlaylistTrackItem>,
    showOnline: Boolean,
): PlaylistRowPlan {
    fun displayed(track: RemoteTrack): PlaylistDisplayRow? {
        val item = pending[track.sourceId]?.takeIf { it.pending.state != PendingCrossSyncState.CANCELLED }
        return when {
            item != null -> PlaylistDisplayRow.Pending(item)
            showOnline -> PlaylistDisplayRow.Online(track)
            else -> null
        }
    }

    val memberIds = members.mapTo(HashSet(members.size)) { it.id }
    val standIns = HashMap<Long, PlaylistDisplayRow>()
    val following = HashMap<Long, MutableList<PlaylistDisplayRow>>()
    val leadingLinked = ArrayList<PlaylistDisplayRow>()
    val leadingOwn = ArrayList<PlaylistDisplayRow>()
    var anchor: Long? = null
    var firstAnchor: Long? = null
    onlineRows.forEach { row ->
        val songId = row.localSongId?.takeIf { it in memberIds }
        if (songId != null) {
            if (firstAnchor == null) firstAnchor = songId
            anchor = songId
            if (songId in unavailable) displayed(row.track)?.let { standIns[songId] = it }
            return@forEach
        }
        val shown = displayed(row.track) ?: return@forEach
        val after = anchor
        when {
            after != null -> following.getOrPut(after) { ArrayList() } += shown
            row.linked -> leadingLinked += shown
            else -> leadingOwn += shown
        }
    }

    val rows = ArrayList<PlaylistDisplayRow>(members.size + onlineRows.size)
    val songs = ArrayList<Song>(members.size)
    if (firstAnchor == null) rows += leadingLinked
    members.forEach { song ->
        if (song.id == firstAnchor) {
            rows += leadingLinked
            rows += leadingOwn
        }
        val standIn = standIns[song.id]
        if (standIn != null) {
            rows += standIn
        } else {
            rows += PlaylistDisplayRow.Local(songs.size, song)
            songs += song
        }
        following[song.id]?.let(rows::addAll)
    }
    if (firstAnchor == null) rows += leadingOwn
    return PlaylistRowPlan(rows, songs)
}

internal val PlaylistDisplayRow.rowId: PlaylistRowId
    get() = if (this is PlaylistDisplayRow.Local) PlaylistRowId(songId = song.id) else PlaylistRowId(trackId = trackId)

internal fun PlaylistDetailState.withRowMoved(from: Int, to: Int): PlaylistDetailState {
    if (from !in rows.indices || to !in rows.indices) return this
    val moved = rows.toMutableList().apply { add(to, removeAt(from)) }
    var index = 0
    val numbered = moved.map { if (it is PlaylistDisplayRow.Local) it.copy(localIndex = index++) else it }
    return copy(
        rows = numbered,
        tracks = numbered.mapNotNull { (it as? PlaylistDisplayRow.Local)?.song },
        isReordering = true,
    )
}

/** Puts a dragged order of the shown songs back into the stored order, which also holds songs that aren't shown. */
internal fun mergeReorder(storedIds: List<Long>, shownIds: List<Long>): List<Long> {
    val shown = shownIds.toHashSet()
    val next = shownIds.iterator()
    return storedIds.map { id -> if (id in shown && next.hasNext()) next.next() else id }
}

/** The songs are one block at the top, so their place in the list is their place in the playlist and can be dragged. */
internal fun List<PlaylistDisplayRow>.songsLead(songCount: Int): Boolean =
    songCount > 0 && size >= songCount && this[songCount - 1] is PlaylistDisplayRow.Local &&
        (this[songCount - 1] as PlaylistDisplayRow.Local).localIndex == songCount - 1

/** How much of a playlist with online songs is on this phone. Null when it has none. */
data class PlaylistOfflineUi(
    val total: Int,
    val saved: Int,
    val active: Int,
    val failed: Int,
    /** The playlist follows an online one, so songs added there later can download too. */
    val canKeepOffline: Boolean,
    val keepsOffline: Boolean,
    val preparing: Boolean = false,
    val waitingToUpload: Int = 0,
    /** Songs that need the user: not found online, not accepted, or removed online. */
    val needsAnswer: Int = 0,
    val canOpenSync: Boolean = false,
) {
    val complete: Boolean get() = saved == total

    /** A one-time download with every song here; a playlist that is kept offline goes on taking in new songs. */
    val isFinishedDownload: Boolean get() = !canKeepOffline && !preparing && total > 0 && complete
}

internal fun playlistOfflineUi(
    rows: List<PlaylistDisplayRow>,
    savedRows: Int,
    link: CrossSyncPlaylistLink?,
    changes: List<PlaylistChange> = emptyList(),
    preparing: Boolean = false,
): PlaylistOfflineUi? {
    val open = rows.count { (it is PlaylistDisplayRow.Online && it.localSong == null) || it is PlaylistDisplayRow.Pending }
    val total = open + savedRows
    if (total == 0 && link == null) return null
    val pending = rows.filterIsInstance<PlaylistDisplayRow.Pending>()
    return PlaylistOfflineUi(
        total = total,
        saved = savedRows,
        active = pending.count { !it.item.isStopped },
        failed = pending.count { it.item.isStopped },
        canKeepOffline = link != null,
        keepsOffline = link?.keepsOffline == true,
        preparing = preparing,
        waitingToUpload = changes.count { it.kind == PlaylistChangeKind.UPLOADING || it.kind == PlaylistChangeKind.REMOVING },
        needsAnswer = changes.count { it.needsAnswer },
        canOpenSync = link != null && !link.autoLinked,
    )
}

internal val PlaylistChange.needsAnswer: Boolean
    get() = when (kind) {
        PlaylistChangeKind.UPLOAD_FAILED, PlaylistChangeKind.NOT_FOUND_ONLINE, PlaylistChangeKind.REMOVED_ONLINE -> true
        PlaylistChangeKind.REMOVING -> errorReason != null
        PlaylistChangeKind.UPLOADING -> false
    }

internal enum class PlaylistDownloadChoice(val label: String, val startsDownloads: Boolean) {
    DOWNLOAD("Download playlist", true),
    STOP("Stop downloading", false),
    KEEP_OFFLINE("Keep offline", true),
    STOP_KEEPING_OFFLINE("Stop keeping offline", false),
}

internal val PlaylistOfflineUi.menuChoice: PlaylistDownloadChoice?
    get() = when {
        canKeepOffline -> if (keepsOffline) PlaylistDownloadChoice.STOP_KEEPING_OFFLINE else PlaylistDownloadChoice.KEEP_OFFLINE
        active > 0 || preparing -> PlaylistDownloadChoice.STOP
        complete -> null
        else -> PlaylistDownloadChoice.DOWNLOAD
    }

/** Artwork in the order of the list, so a song keeps its place in the cover while it downloads. */
internal fun List<PlaylistDisplayRow>.coverArtwork(): List<String> = asSequence()
    .mapNotNull { row ->
        when (row) {
            is PlaylistDisplayRow.Local -> row.song.artworkUri
            is PlaylistDisplayRow.Online -> row.track.thumbnailUrl
            is PlaylistDisplayRow.Pending -> row.item.pending.remoteTrack.thumbnailUrl
        }
    }
    .filter(String::isNotBlank)
    .distinct()
    .take(PlaylistCollage.TILES)
    .toList()

internal fun PlaylistOfflineUi.statusText(): String = when {
    preparing -> "Looking up songs"
    total == 0 -> "No songs yet"
    complete -> if (total == 1) "The song is on this phone" else "All $total songs are on this phone"
    active > 0 -> "$saved of $total on this phone, $active downloading"
    else -> "$saved of $total on this phone"
}
