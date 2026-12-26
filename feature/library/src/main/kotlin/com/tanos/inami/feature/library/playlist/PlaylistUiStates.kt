package com.tanos.inami.feature.library.playlist


import com.tanos.inami.data.MissingSongRecoveryState
import com.tanos.inami.model.DownloadState
import com.tanos.inami.model.Playlist
import com.tanos.inami.model.PlaylistImportLog
import com.tanos.inami.model.Song
import com.tanos.inami.model.SpotifyPlaylistLink
import com.tanos.inami.model.MediaItemSpec
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.YouTubeMusicPlaylist
import com.tanos.inami.data.CrossSyncPlaylistLink
import com.tanos.inami.data.PendingCrossSyncState
import com.tanos.inami.data.PendingPlaylistTrack

data class PlaylistDetailState(
    val playlistId: Long? = null,
    /** The online playlist shown, when it isn't one of this phone's. */
    val onlineId: String? = null,
    val playlist: Playlist? = null,
    val crossSyncLink: CrossSyncPlaylistLink? = null,
    val spotifyLink: SpotifyPlaylistLink? = null,
    /** Share of songs searched while a Spotify playlist is still being matched; null when idle. */
    val spotifySyncProgress: Float? = null,
    /** Songs shown as files; their online stand-ins and the other online songs are in [rows]. */
    val tracks: List<Song> = emptyList(),
    /** Every stored song in order, also those whose online row plays because the file is gone. */
    val memberIds: List<Long> = emptyList(),
    val rows: List<PlaylistDisplayRow> = emptyList(),
    val offline: PlaylistOfflineUi? = null,
    val loaded: Boolean = false,
    val isReordering: Boolean = false,
    val onlineTracks: List<RemoteTrack> = emptyList(),
    val pendingTracks: List<PendingPlaylistTrackItem> = emptyList(),
    val onlineLoading: Boolean = false,
    val onlineError: String? = null,
    val error: String? = null,
    val unavailableSongIds: Set<Long> = emptySet(),
    /** Online rows whose server was removed. */
    val unavailableTrackIds: Set<String> = emptySet(),
    val recoveries: Map<Long, MissingSongRecoveryState> = emptyMap(),
    val refreshing: Boolean = false,
) {
    /** The order goes online, so files and online songs move alike. */
    val movesRows: Boolean get() = crossSyncLink?.editsOnline == true
}

data class PendingPlaylistTrackItem(
    val pending: PendingPlaylistTrack,
    val downloadState: DownloadState,
)

data class OnlinePlaylistCopy(
    val link: CrossSyncPlaylistLink? = null,
    val songs: Map<String, Song> = emptyMap(),
    val pending: Map<String, PendingPlaylistTrackItem> = emptyMap(),
    val preparing: Boolean = false,
) {
    val playlistId: Long? get() = link?.localPlaylistId
}

internal fun PendingPlaylistTrack.fallbackDownloadState(): DownloadState = when (state) {
    PendingCrossSyncState.ACTIVE -> DownloadState.Queued
    PendingCrossSyncState.FAILED -> DownloadState.Failed(errorReason ?: "Download failed")
    PendingCrossSyncState.CANCELLED -> DownloadState.Cancelled
}

data class SpotifyPlaylistOpenState(
    val loading: Boolean = false,
    val localPlaylistId: Long? = null,
    val error: String? = null,
)

internal data class SpotifyPlaylistImport(
    val playlist: YouTubeMusicPlaylist,
    val localPlaylistId: Long,
    val note: String?,
)

data class YouTubeMusicPlaylistDetailState(
    val playlist: YouTubeMusicPlaylist? = null,
    val tracks: List<RemoteTrack> = emptyList(),
    val resolved: Map<String, MediaItemSpec> = emptyMap(),
    val resolvingIds: Set<String> = emptySet(),
    val loading: Boolean = false,
    val isAccountLibraryPlaylist: Boolean = false,
    val libraryPlaylistId: Long? = null,
    val libraryUpdating: Boolean = false,
    val refreshing: Boolean = false,
    val error: String? = null,
) {
    val isInLibrary: Boolean get() = isAccountLibraryPlaylist || libraryPlaylistId != null
}

sealed interface PlaylistImportState {
    data object Idle : PlaylistImportState
    data object Importing : PlaylistImportState
    data class Complete(val playlistId: Long, val playlistName: String, val log: PlaylistImportLog) : PlaylistImportState
    data class Error(val message: String, val title: String = "Import failed") : PlaylistImportState
}

/** The playlist's own page lists another cover than the account's list, so the one already on screen stays. */
internal fun YouTubeMusicPlaylist.withDetailsOf(page: YouTubeMusicPlaylist): YouTubeMusicPlaylist =
    page.copy(isLikedSongs = isLikedSongs, thumbnailUrl = thumbnailUrl ?: page.thumbnailUrl)
