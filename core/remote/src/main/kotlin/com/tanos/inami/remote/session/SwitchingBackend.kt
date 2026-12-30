@file:OptIn(ExperimentalCoroutinesApi::class)

package com.tanos.inami.remote.session

import androidx.paging.PagingData
import com.tanos.inami.common.InamiResult
import com.tanos.inami.data.*
import com.tanos.inami.model.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn

/**
 * The player and repositories a platform's screens use when they are created once and outlive a device switch
 * (Android, D12). Every call goes to whichever backend is active; every observed flow follows a switch. The
 * local implementations stay available on their own for code that must never reach another device, such as
 * this device's host.
 */
class SwitchingBackend(val active: StateFlow<InamiBackendServices>, scope: CoroutineScope) {
    val playback: PlayerController = SwitchingPlayerController(active, scope)
    val music: MusicRepository = SwitchingMusicRepository(active)
    val playlists: PlaylistRepository = SwitchingPlaylistRepository(active)
    val favorites: FavoritesRepository = SwitchingFavoritesRepository(active)
    val lyrics: LyricsRepository = SwitchingLyricsRepository(active, scope)
    val homeStats: HomeStatsRepository = SwitchingHomeStatsRepository(active, scope)
}

private fun <T> StateFlow<InamiBackendServices>.follow(select: (InamiBackendServices) -> Flow<T>): Flow<T> = flatMapLatest(select)

private fun <T> StateFlow<InamiBackendServices>.followState(
    scope: CoroutineScope,
    started: SharingStarted = SharingStarted.Eagerly,
    select: (InamiBackendServices) -> StateFlow<T>,
): StateFlow<T> = flatMapLatest(select).stateIn(scope, started, select(value).value)

class SwitchingPlayerController(private val active: StateFlow<InamiBackendServices>, scope: CoroutineScope) : PlayerController {
    private val current get() = active.value.playback
    override val state: StateFlow<PlaybackState> = active.followState(scope) { it.playback.state }
    override val structuralState: StateFlow<StructuralPlaybackState> = active.followState(scope) { it.playback.structuralState }
    override val positionState: StateFlow<PlaybackPositionState> = active.followState(scope) { it.playback.positionState }

    override fun setQueue(items: List<MediaItemSpec>, startIndex: Int) = current.setQueue(items, startIndex)
    override fun setRadioSeed(seed: MediaItemSpec) = current.setRadioSeed(seed)
    override fun appendRadioItems(items: List<RecommendationCandidate>) = current.appendRadioItems(items)
    override fun insertRadioItem(item: RecommendationCandidate, next: Boolean) = current.insertRadioItem(item, next)
    override fun retrySongRadio() = current.retrySongRadio()
    override fun dismissSongRadio() = current.dismissSongRadio()
    override fun removeQueueEndSongs() = current.removeQueueEndSongs()
    override fun startFreshMix(choice: com.tanos.inami.model.FreshMixChoice) = current.startFreshMix(choice)
    override fun cancelFreshMix() = current.cancelFreshMix()
    override fun dismissFreshMix() = current.dismissFreshMix()
    override fun queueSimilarSongs(song: Song) = current.queueSimilarSongs(song)
    override fun consumePlaybackNotice() = current.consumePlaybackNotice()
    override fun retryCurrent() = current.retryCurrent()
    override fun removeRemoteSongs() = current.removeRemoteSongs()
    override fun setFreshMixSurfaceVisible(visible: Boolean) = current.setFreshMixSurfaceVisible(visible)
    override fun playNext(spec: MediaItemSpec) = current.playNext(spec)
    override fun setPendingStreamQueue(
        items: List<MediaItemSpec>,
        startIndex: Int,
        suggestionPlaylist: com.tanos.inami.model.SuggestionPlaylist?,
    ) = current.setPendingStreamQueue(items, startIndex, suggestionPlaylist)
    override fun connect() = current.connect()
    override fun play() = current.play()
    override fun pause() = current.pause()
    override fun seekTo(positionMs: Long) = current.seekTo(positionMs)
    override fun seekToExact(positionMs: Long) = current.seekToExact(positionMs)
    override fun seekToIndex(index: Int) = current.seekToIndex(index)
    override fun moveQueueItem(from: Int, to: Int) = current.moveQueueItem(from, to)
    override fun removeQueueItem(index: Int) = current.removeQueueItem(index)
    override fun removeRecycledSongs(songIds: Set<Long>) = current.removeRecycledSongs(songIds)
    override fun skipToNext() = current.skipToNext()
    override fun skipToPrevious() = current.skipToPrevious()
    override fun setRepeatMode(mode: RepeatMode) = current.setRepeatMode(mode)
    override fun setShuffleEnabled(enabled: Boolean) = current.setShuffleEnabled(enabled)
    override fun startOnlineRadioShuffle() = current.startOnlineRadioShuffle()
    override fun setFavorite(mediaId: Long, favorite: Boolean) = current.setFavorite(mediaId, favorite)
    override fun enqueueResolved(spec: MediaItemSpec) = current.enqueueResolved(spec)
    override fun reResolveCurrentStream() = current.reResolveCurrentStream()
    override fun replaceCurrentIfStream(mediaId: String, spec: MediaItemSpec) = current.replaceCurrentIfStream(mediaId, spec)
    override fun failStream(mediaId: String, message: String) = current.failStream(mediaId, message)
    override fun replaceWhenSilent(mediaId: String, spec: MediaItemSpec) = current.replaceWhenSilent(mediaId, spec)
    override fun preloadStreamHead(spec: MediaItemSpec) = current.preloadStreamHead(spec)
    override fun preloadArtwork(url: String?) = current.preloadArtwork(url)
    override fun reloadCurrentRemote() = current.reloadCurrentRemote()
    override fun setQueueAt(items: List<MediaItemSpec>, startIndex: Int, startPositionMs: Long) =
        current.setQueueAt(items, startIndex, startPositionMs)

    /** Resolvers are installed by Play here on the local player itself, never through the screens. */
    override fun setRemoteSourceResolver(resolver: PlaybackSourceResolver?) = Unit

    /** The screens never own a player: the app releases the local one, the session manager the others. */
    override fun release() = Unit
}

class SwitchingMusicRepository(private val active: StateFlow<InamiBackendServices>) : MusicRepository {
    private val current get() = active.value.music
    override fun observeSongs(sortOrder: SortOrder) = active.follow { it.music.observeSongs(sortOrder) }
    override fun observeRecentlyAddedSongs(limit: Int) = active.follow { it.music.observeRecentlyAddedSongs(limit) }
    override fun observeSongCount() = active.follow { it.music.observeSongCount() }
    override fun observeSongYears() = active.follow { it.music.observeSongYears() }
    override fun observeSongs(songIds: List<Long>) = active.follow { it.music.observeSongs(songIds) }
    override fun pagedSongs(request: SongPagingRequest): Flow<PagingData<SongListItem>> = active.follow { it.music.pagedSongs(request) }
    override suspend fun queueSongs(request: SongPagingRequest) = current.queueSongs(request)
    override suspend fun songIds(request: SongPagingRequest) = current.songIds(request)
    override fun pagedFolders(parentId: Long?): Flow<PagingData<LibraryFolder>> = active.follow { it.music.pagedFolders(parentId) }
    override fun observeFolder(folderId: Long) = active.follow { it.music.observeFolder(folderId) }
    override suspend fun titlePosition(letter: Char) = current.titlePosition(letter)
    override fun observeAlbums(sortOrder: SortOrder) = active.follow { it.music.observeAlbums(sortOrder) }
    override fun observeRecentlyAddedAlbums(limit: Int) = active.follow { it.music.observeRecentlyAddedAlbums(limit) }
    override fun observeArtists(sortOrder: SortOrder) = active.follow { it.music.observeArtists(sortOrder) }
    override fun observeArtists(artistIds: List<Long>) = active.follow { it.music.observeArtists(artistIds) }
    override fun observeMostPopulatedArtists(limit: Int) = active.follow { it.music.observeMostPopulatedArtists(limit) }
    override fun observeGenres() = active.follow { it.music.observeGenres() }
    override fun observeSong(songId: Long) = active.follow { it.music.observeSong(songId) }
    override fun observeAlbumTracks(albumId: Long) = active.follow { it.music.observeAlbumTracks(albumId) }
    override fun observeArtistTracks(artistId: Long) = active.follow { it.music.observeArtistTracks(artistId) }
    override fun observeGenreTracks(genreId: Long) = active.follow { it.music.observeGenreTracks(genreId) }
    override fun search(query: String) = active.follow { it.music.search(query) }
    override suspend fun searchByLyrics(query: String) = current.searchByLyrics(query)
    override suspend fun sampleArtworkUri() = current.sampleArtworkUri()
    override suspend fun getSong(songId: Long) = current.getSong(songId)
    override suspend fun getSongs(songIds: List<Long>) = current.getSongs(songIds)
    override suspend fun getPlayableSongs(songIds: List<Long>) = current.getPlayableSongs(songIds)
    override suspend fun recycleSongs(songIds: List<Long>) = current.recycleSongs(songIds)
    override suspend fun deleteSongsFromDevice(songIds: List<Long>) = current.deleteSongsFromDevice(songIds)
}

class SwitchingPlaylistRepository(private val active: StateFlow<InamiBackendServices>) : PlaylistRepository {
    private val current get() = active.value.playlists
    override fun observePlaylists() = active.follow { it.playlists.observePlaylists() }
    override fun observePlaylistOpens() = active.follow { it.playlists.observePlaylistOpens() }
    override suspend fun recordPlaylistOpened(playlistId: Long) = current.recordPlaylistOpened(playlistId)
    override fun observePlaylistShelf() = active.follow { it.playlists.observePlaylistShelf() }
    override suspend fun recordPlaylistPlayed(playlistId: String) = current.recordPlaylistPlayed(playlistId)
    override suspend fun setPlaylistPinned(keys: List<String>, pinned: Boolean) = current.setPlaylistPinned(keys, pinned)
    override fun observePlaylist(playlistId: Long) = active.follow { it.playlists.observePlaylist(playlistId) }
    override fun observePlaylistTracks(playlistId: Long) = active.follow { it.playlists.observePlaylistTracks(playlistId) }
    override fun observePlaylistsWith(songId: Long) = active.follow { it.playlists.observePlaylistsWith(songId) }
    override fun observeUnavailableSongIds(playlistId: Long) = active.follow { it.playlists.observeUnavailableSongIds(playlistId) }
    override suspend fun replaceMissingSong(missingSongId: Long, replacementSongId: Long) =
        current.replaceMissingSong(missingSongId, replacementSongId)
    override fun observeCrossSyncLinks() = active.follow { it.playlists.observeCrossSyncLinks() }
    override fun observeCrossSyncOnlineTracks(localPlaylistId: Long) = active.follow { it.playlists.observeCrossSyncOnlineTracks(localPlaylistId) }
    override fun observePendingCrossSyncDownloads(playlistId: Long) = active.follow { it.playlists.observePendingCrossSyncDownloads(playlistId) }
    override fun observeOnlineRows(playlistId: Long) = active.follow { it.playlists.observeOnlineRows(playlistId) }
    override fun observePlaylistChanges() = active.follow { it.playlists.observePlaylistChanges() }
    override suspend fun removeOnlineTracks(playlistId: Long, remoteTrackIds: Set<String>) = current.removeOnlineTracks(playlistId, remoteTrackIds)
    override fun observeAllPendingCrossSyncDownloads() = active.follow { it.playlists.observeAllPendingCrossSyncDownloads() }
    override suspend fun markPendingCrossSyncDownloadActive(downloadId: String) = current.markPendingCrossSyncDownloadActive(downloadId)
    override suspend fun pendingCrossSyncDownloads() = current.pendingCrossSyncDownloads()
    override suspend fun recordPendingCrossSyncDownload(playlistId: Long, request: CrossSyncDownloadRequest, downloadId: String) =
        current.recordPendingCrossSyncDownload(playlistId, request, downloadId)
    override suspend fun markPendingCrossSyncDownloadTerminal(downloadId: String, state: PendingCrossSyncState, errorReason: String?) =
        current.markPendingCrossSyncDownloadTerminal(downloadId, state, errorReason)
    override suspend fun removePendingCrossSyncDownload(downloadId: String) = current.removePendingCrossSyncDownload(downloadId)
    override suspend fun reconcilePendingCrossSyncDownloads() = current.reconcilePendingCrossSyncDownloads()
    override fun observeResolvedOnlineTracks(playlistId: Long) = active.follow { it.playlists.observeResolvedOnlineTracks(playlistId) }
    override suspend fun addResolvedOnlineTracks(playlistId: Long, tracks: List<RemoteTrack>) = current.addResolvedOnlineTracks(playlistId, tracks)
    override suspend fun replaceOnlineTrack(playlistId: Long, remoteTrackId: String, replacement: RemoteTrack) =
        current.replaceOnlineTrack(playlistId, remoteTrackId, replacement)
    override suspend fun clearResolvedOnlineTracks(playlistId: Long) = current.clearResolvedOnlineTracks(playlistId)
    override suspend fun spotifyPlaylistLink(spotifyPlaylistId: String) = current.spotifyPlaylistLink(spotifyPlaylistId)
    override fun observeSpotifyPlaylistLink(localPlaylistId: Long) = active.follow { it.playlists.observeSpotifyPlaylistLink(localPlaylistId) }
    override suspend fun saveSpotifyPlaylistLink(link: com.tanos.inami.model.SpotifyPlaylistLink) = current.saveSpotifyPlaylistLink(link)
    override suspend fun replaceOnlineTrackWithLocal(playlistId: Long, remoteTrackId: String, localSongId: Long) =
        current.replaceOnlineTrackWithLocal(playlistId, remoteTrackId, localSongId)
    override suspend fun replacePendingCrossSyncDownload(playlistId: Long, remoteTrackId: String, localSongId: Long, downloadId: String) =
        current.replacePendingCrossSyncDownload(playlistId, remoteTrackId, localSongId, downloadId)
    override suspend fun backfillOnlineTrackArtist(remoteTrackId: String, artist: String) = current.backfillOnlineTrackArtist(remoteTrackId, artist)
    override suspend fun backfillOnlineTrackArtwork(remoteTrackId: String, thumbnailUrl: String) = current.backfillOnlineTrackArtwork(remoteTrackId, thumbnailUrl)
    override suspend fun crossSyncLinks() = current.crossSyncLinks()
    override suspend fun linkYouTubeMusicPlaylist(
        localPlaylistId: Long,
        remotePlaylistId: String,
        missingTrackPolicy: CrossSyncMissingTrackPolicy,
        autoLinked: Boolean,
        followOnly: Boolean,
        fromYouTubeMusic: Boolean,
    ) = current.linkYouTubeMusicPlaylist(localPlaylistId, remotePlaylistId, missingTrackPolicy, autoLinked, followOnly, fromYouTubeMusic)
    override fun observeOnlineCopies() = active.follow { it.playlists.observeOnlineCopies() }
    override suspend fun reorderRows(playlistId: Long, shown: List<com.tanos.inami.data.PlaylistRowId>) = current.reorderRows(playlistId, shown)
    override suspend fun unlinkYouTubeMusicPlaylist(localPlaylistId: Long) = current.unlinkYouTubeMusicPlaylist(localPlaylistId)
    override suspend fun markYouTubeMusicPlaylistSynced(localPlaylistId: Long, syncedAtSec: Long) =
        current.markYouTubeMusicPlaylistSynced(localPlaylistId, syncedAtSec)
    override suspend fun recordYouTubeMusicRemoteItems(remotePlaylistId: String, tracks: List<RemoteTrack>, firstLoad: Boolean, loadedAtSec: Long) =
        current.recordYouTubeMusicRemoteItems(remotePlaylistId, tracks, firstLoad, loadedAtSec)
    override suspend fun createPlaylist(name: String) = current.createPlaylist(name)
    override suspend fun importPlaylist(name: String, sourceName: String, m3uContent: String) = current.importPlaylist(name, sourceName, m3uContent)
    override suspend fun syncImportedPlaylist(name: String, sourceName: String, m3uContent: String, replaceExisting: Boolean) =
        current.syncImportedPlaylist(name, sourceName, m3uContent, replaceExisting)
    override suspend fun matchLinkedPlaylistEntry(m3uContent: String) = current.matchLinkedPlaylistEntry(m3uContent)
    override suspend fun syncLinkedPlaylist(playlistId: Long, m3uContent: String, replaceExisting: Boolean, firstSync: Boolean, syncedAtSec: Long) =
        current.syncLinkedPlaylist(playlistId, m3uContent, replaceExisting, firstSync, syncedAtSec)
    override suspend fun renamePlaylist(playlistId: Long, name: String) = current.renamePlaylist(playlistId, name)
    override suspend fun setPlaylistCover(playlistId: Long, uri: String?) = current.setPlaylistCover(playlistId, uri)
    override suspend fun deletePlaylist(playlistId: Long) = current.deletePlaylist(playlistId)
    override suspend fun addToPlaylist(playlistId: Long, songIds: List<Long>) = current.addToPlaylist(playlistId, songIds)
    override suspend fun removeFromPlaylist(playlistId: Long, songId: Long) = current.removeFromPlaylist(playlistId, songId)
    override suspend fun reorder(playlistId: Long, orderedSongIds: List<Long>) = current.reorder(playlistId, orderedSongIds)
}

class SwitchingFavoritesRepository(private val active: StateFlow<InamiBackendServices>) : FavoritesRepository {
    private val current get() = active.value.favorites
    override fun observeFavorites() = active.follow { it.favorites.observeFavorites() }
    override suspend fun setFavorite(songId: Long, favorite: Boolean) = current.setFavorite(songId, favorite)
    override suspend fun setFavorites(songIds: Collection<Long>, favorite: Boolean) = current.setFavorites(songIds, favorite)
    override suspend fun isFavorite(songId: Long) = current.isFavorite(songId)
    override fun observeFavoriteAlbums() = active.follow { it.favorites.observeFavoriteAlbums() }
    override suspend fun setAlbumFavorite(albumId: Long, favorite: Boolean) = current.setAlbumFavorite(albumId, favorite)
    override fun observeFavoritePlaylists() = active.follow { it.favorites.observeFavoritePlaylists() }
    override suspend fun setPlaylistFavorite(playlistId: Long, favorite: Boolean) = current.setPlaylistFavorite(playlistId, favorite)
    override fun observeFavoriteArtists() = active.follow { it.favorites.observeFavoriteArtists() }
    override suspend fun setArtistsFavorite(artists: Collection<FavoriteArtist>, favorite: Boolean) =
        current.setArtistsFavorite(artists, favorite)
}

/** The history of the library on screen: [local] for this phone, the active device's own otherwise. */
class SwitchingListeningHistory(
    private val active: StateFlow<InamiBackendServices>,
    private val local: ListeningHistorySource,
) : ListeningHistorySource {
    private fun InamiBackendServices.source() = history ?: local
    override fun observeRecentPlays(startSec: Long?, endSec: Long?, limit: Int) =
        active.follow { it.source().observeRecentPlays(startSec, endSec, limit) }
    override fun observeTopSongsInRange(startSec: Long?, endSec: Long?, limit: Int) =
        active.follow { it.source().observeTopSongsInRange(startSec, endSec, limit) }
    override val isOtherDevice: Flow<Boolean> = active.follow { it.source().isOtherDevice }
}

class SwitchingHomeStatsRepository(private val active: StateFlow<InamiBackendServices>, scope: CoroutineScope) : HomeStatsRepository {
    override val state: StateFlow<HomeStats> =
        active.followState(scope, SharingStarted.WhileSubscribed(STATS_STOP_TIMEOUT_MS)) { it.homeStats.state }

    override fun rangedStats(sinceSec: Long?): Flow<HomeStats> = active.follow { it.homeStats.rangedStats(sinceSec) }

    override fun close() = Unit
}

class SwitchingLyricsRepository(private val active: StateFlow<InamiBackendServices>, scope: CoroutineScope) : LyricsRepository {
    private val current get() = active.value.lyrics
    override fun observeLyrics(songId: Long) = active.follow { it.lyrics.observeLyrics(songId) }
    override fun observeSourceReport(songId: Long) = active.follow { it.lyrics.observeSourceReport(songId) }
    override suspend fun load(songId: Long, title: String, artist: String, album: String): InamiResult<Lyrics> =
        current.load(songId, title, artist, album)
    override fun observeTranslation(songId: Long) = active.follow { it.lyrics.observeTranslation(songId) }
    override fun observeLyricsProvider(songId: Long) = active.follow { it.lyrics.observeLyricsProvider(songId) }
    override suspend fun randomSyncedSample(minLines: Int) = current.randomSyncedSample(minLines)
    override fun observeTargetLanguage() = active.follow { it.lyrics.observeTargetLanguage() }
    override suspend fun translate(songId: Long, title: String, artist: String): InamiResult<TranslatedLyrics> =
        current.translate(songId, title, artist)
}

private const val STATS_STOP_TIMEOUT_MS = 5_000L
