package com.tanos.inami.data

import com.tanos.inami.database.PlaylistDao
import com.tanos.inami.database.PlaylistEntity
import com.tanos.inami.database.PlaylistSongEntity
import com.tanos.inami.database.SongDao
import com.tanos.inami.database.CrossSyncPlaylistLinkEntity
import com.tanos.inami.database.CrossSyncRemoteItemEntity
import com.tanos.inami.database.CrossSyncPendingDownloadEntity
import com.tanos.inami.database.PlaylistImportItemEntity
import com.tanos.inami.database.SongEntity
import com.tanos.inami.database.SongListRow
import com.tanos.inami.model.Playlist
import com.tanos.inami.model.PlaylistImportLog
import com.tanos.inami.model.PlaylistImportItem
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.Song
import com.tanos.inami.model.SongSource
import com.tanos.inami.model.StreamSource
import kotlin.time.Clock
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class DesktopPlaylistRepository(
    private val playlistDao: PlaylistDao,
    private val songDao: SongDao,
) : PlaylistRepository {
    override fun observePlaylists(): Flow<List<Playlist>> =
        playlistDao.observePlaylistSummaries().map { rows -> rows.map { it.toPlaylist() } }

    override fun observePlaylist(playlistId: Long): Flow<Playlist?> = combine(
        playlistDao.observePlaylist(playlistId),
        playlistDao.observePlaylistTracks(playlistId),
    ) { playlist, tracks -> playlist?.toPlaylist(tracks) }

    override fun observePlaylistTracks(playlistId: Long): Flow<List<Song>> =
        playlistDao.observePlaylistTracks(playlistId).map { rows -> rows.map(SongListRow::toDesktopSong) }

    override suspend fun createPlaylist(name: String): Long = playlistDao.insertPlaylist(
        PlaylistEntity(name = name.trim().ifEmpty { "Playlist" }, createdAtSec = Clock.System.now().epochSeconds),
    )

    override suspend fun renamePlaylist(playlistId: Long, name: String) =
        playlistDao.renamePlaylist(playlistId, name.trim().ifEmpty { "Playlist" })

    override suspend fun setPlaylistCover(playlistId: Long, uri: String?) = playlistDao.setCustomArtwork(playlistId, uri)

    override suspend fun deletePlaylist(playlistId: Long) {
        val playlist = playlistDao.observePlaylist(playlistId).firstValue() ?: return
        playlistDao.deletePlaylist(playlist)
    }

    override suspend fun addToPlaylist(playlistId: Long, songIds: List<Long>) {
        val start = playlistDao.maxPosition(playlistId) + 1
        val now = Clock.System.now().epochSeconds
        playlistDao.insertMembers(songIds.distinct().mapIndexed { index, songId ->
            PlaylistSongEntity(playlistId, songId, start + index, now)
        })
    }

    override suspend fun removeFromPlaylist(playlistId: Long, songId: Long) =
        playlistDao.removeMember(playlistId, songId)

    override suspend fun reorder(playlistId: Long, orderedSongIds: List<Long>) =
        playlistDao.reorder(playlistId, orderedSongIds)

    override fun observeCrossSyncLinks(): Flow<List<CrossSyncPlaylistLink>> = playlistDao.observeYouTubeMusicLinks().map { rows -> rows.map { it.toModel() } }
    override fun observeCrossSyncOnlineTracks(localPlaylistId: Long): Flow<List<RemoteTrack>> =
        playlistDao.observeYouTubeMusicRemoteItems(localPlaylistId).map { rows -> rows.map { it.toRemoteTrack() } }
    override fun observePendingCrossSyncDownloads(playlistId: Long): Flow<List<PendingPlaylistTrack>> = combine(
        playlistDao.observePendingCrossSyncDownloads(playlistId), playlistDao.observeYouTubeMusicRemoteItems(playlistId),
    ) { pending, remote -> pending.mapNotNull { p -> remote.firstOrNull { it.remoteTrackId == p.remoteTrackId }?.let { p.toModel(it) } } }
    override suspend fun pendingCrossSyncDownloads(): List<PendingPlaylistTrack> {
        playlistDao.deleteOrphanedPendingCrossSyncDownloads()
        return playlistDao.pendingCrossSyncDownloads().mapNotNull { p -> playlistDao.crossSyncRemoteItem(p.playlistId, p.remoteTrackId)?.let { p.toModel(it) } }
    }
    override fun observeResolvedOnlineTracks(playlistId: Long): Flow<List<RemoteTrack>> =
        playlistDao.observeResolvedItems(resolvedKey(playlistId)).map { rows -> rows.map { it.toRemoteTrack() } }
    override suspend fun crossSyncLinks(): List<CrossSyncPlaylistLink> = playlistDao.youtubeMusicLinks().map { it.toModel() }

    override suspend fun recordPendingCrossSyncDownload(playlistId: Long, request: CrossSyncDownloadRequest, downloadId: String) {
        playlistDao.upsertPendingCrossSyncDownload(CrossSyncPendingDownloadEntity(playlistId, request.track.sourceId, downloadId, request.position, Clock.System.now().epochSeconds))
    }
    override suspend fun markPendingCrossSyncDownloadTerminal(downloadId: String, state: PendingCrossSyncState, errorReason: String?) {
        require(state != PendingCrossSyncState.ACTIVE)
        playlistDao.markPendingCrossSyncDownloadTerminal(downloadId, state.name, errorReason)
    }
    override suspend fun removePendingCrossSyncDownload(downloadId: String) = playlistDao.deletePendingCrossSyncDownload(downloadId)
    override suspend fun reconcilePendingCrossSyncDownloads() = playlistDao.deleteOrphanedPendingCrossSyncDownloads()
    override suspend fun addResolvedOnlineTracks(playlistId: Long, tracks: List<RemoteTrack>) {
        if (tracks.isEmpty()) return
        val key = resolvedKey(playlistId)
        val start = playlistDao.maxResolvedPosition(key) + 1
        val now = Clock.System.now().epochSeconds
        playlistDao.upsertResolvedItems(tracks.mapIndexed { index, track -> track.toEntity("RESOLVED", key, start + index, now) })
    }
    override suspend fun clearResolvedOnlineTracks(playlistId: Long) = playlistDao.deleteResolvedItems(resolvedKey(playlistId))
    override suspend fun replaceOnlineTrackWithLocal(playlistId: Long, remoteTrackId: String, localSongId: Long): Boolean =
        playlistDao.replaceOnlineTrackWithLocal(playlistId, resolvedKey(playlistId), remoteTrackId, localSongId)
    override suspend fun replacePendingCrossSyncDownload(playlistId: Long, remoteTrackId: String, localSongId: Long, downloadId: String): Boolean =
        playlistDao.replaceOnlineTrackWithLocal(playlistId, resolvedKey(playlistId), remoteTrackId, localSongId, downloadId)
    override suspend fun backfillOnlineTrackArtist(remoteTrackId: String, artist: String) = playlistDao.backfillRemoteItemArtist(remoteTrackId, artist)
    override suspend fun linkYouTubeMusicPlaylist(localPlaylistId: Long, remotePlaylistId: String, primary: CrossSyncPrimary, missingTrackPolicy: CrossSyncMissingTrackPolicy, autoLinked: Boolean) {
        val previous = playlistDao.youtubeMusicLinks().firstOrNull { it.localPlaylistId == localPlaylistId }?.remotePlaylistId
        playlistDao.upsertCrossSyncLink(CrossSyncPlaylistLinkEntity(localPlaylistId, "YOUTUBE_MUSIC", remotePlaylistId, Clock.System.now().epochSeconds, primarySource = primary.name, missingTrackPolicy = missingTrackPolicy.name, autoLinked = autoLinked))
        if (previous != null && previous != remotePlaylistId) playlistDao.deleteYouTubeMusicRemoteItems(previous)
    }
    override suspend fun unlinkYouTubeMusicPlaylist(localPlaylistId: Long) {
        val remote = playlistDao.youtubeMusicLinks().firstOrNull { it.localPlaylistId == localPlaylistId }?.remotePlaylistId
        playlistDao.deleteYouTubeMusicLink(localPlaylistId)
        if (remote != null) playlistDao.deleteYouTubeMusicRemoteItems(remote)
    }
    override suspend fun markYouTubeMusicPlaylistSynced(localPlaylistId: Long, syncedAtSec: Long) = playlistDao.markYouTubeMusicLinkSynced(localPlaylistId, syncedAtSec)
    override suspend fun recordYouTubeMusicRemoteItems(remotePlaylistId: String, tracks: List<RemoteTrack>, firstLoad: Boolean, loadedAtSec: Long) =
        playlistDao.recordYouTubeMusicRemoteItems(remotePlaylistId, tracks.mapIndexed { index, track -> track.toEntity("YOUTUBE_MUSIC", remotePlaylistId, index, loadedAtSec) }, firstLoad, loadedAtSec)

    override suspend fun importPlaylist(name: String, sourceName: String, m3uContent: String): Pair<Long, PlaylistImportLog> =
        importOrSync(name, sourceName, m3uContent, existing = false, replaceExisting = true)
    override suspend fun syncImportedPlaylist(name: String, sourceName: String, m3uContent: String, replaceExisting: Boolean): Pair<Long, PlaylistImportLog> =
        importOrSync(name, sourceName, m3uContent, existing = true, replaceExisting = replaceExisting)
    override suspend fun matchLinkedPlaylistEntry(m3uContent: String): PlaylistImportLog = toImportLog("Downloaded track", Clock.System.now().epochSeconds, DesktopM3uPlaylistImporter.match(m3uContent, songDao.getAllActive()))
    override suspend fun syncLinkedPlaylist(playlistId: Long, m3uContent: String, replaceExisting: Boolean, firstSync: Boolean, syncedAtSec: Long): PlaylistImportLog {
        val matches = DesktopM3uPlaylistImporter.match(m3uContent, songDao.getAllActive())
        playlistDao.syncLinkedPlaylistMembers(playlistId, matches.mapNotNull { it.song?.id }, replaceExisting, firstSync, syncedAtSec)
        return toImportLog("YouTube Music", syncedAtSec, matches)
    }

    private suspend fun importOrSync(name: String, sourceName: String, content: String, existing: Boolean, replaceExisting: Boolean): Pair<Long, PlaylistImportLog> {
        val now = Clock.System.now().epochSeconds
        val matches = DesktopM3uPlaylistImporter.match(content, songDao.getAllActive())
        require(matches.isNotEmpty()) { "This file does not contain playlist entries" }
        val items = matches.mapIndexed { index, match -> match.toEntity(index) }
        val prior = if (existing) playlistDao.importLogBySource(sourceName) else null
        val id = if (prior == null) {
            playlistDao.insertImportedPlaylist(PlaylistEntity(name = name, createdAtSec = now), matches.mapNotNull { it.song?.id }, sourceName, now, items)
        } else {
            val incoming = matches.mapNotNull { it.song?.id }
            val ids = if (replaceExisting) incoming else playlistDao.playlistSongIds(prior.log.playlistId) + incoming
            playlistDao.replaceImportedPlaylist(prior.log.playlistId, name, ids, prior.log.copy(importedAtSec = now), items)
            prior.log.playlistId
        }
        return id to toImportLog(sourceName, now, matches)
    }

    private fun resolvedKey(id: Long) = "local:$id"
}

private fun PlaylistEntity.toPlaylist(tracks: List<SongListRow>) = Playlist(
    id = id,
    name = name,
    createdAtSec = createdAtSec,
    isSmart = isSmart,
    trackCount = tracks.size,
    artworkUris = tracks.mapNotNull(SongListRow::artworkUri).distinct().take(4),
    customArtworkUri = customArtworkUri,
)

private fun com.tanos.inami.database.PlaylistSummaryRow.toPlaylist() = Playlist(
    id = id,
    name = name,
    createdAtSec = createdAtSec,
    isSmart = isSmart,
    trackCount = trackCount,
    artworkUris = artworkUris?.split(PLAYLIST_ARTWORK_SEPARATOR)?.filter(String::isNotBlank).orEmpty(),
    customArtworkUri = customArtworkUri,
)

private const val PLAYLIST_ARTWORK_SEPARATOR = "\u001f"

private fun SongListRow.toDesktopSong() = Song(
    id = id,
    title = title,
    artist = artist,
    album = album,
    durationMs = durationMs,
    trackNumber = trackNumber,
    year = year,
    artworkUri = artworkUri,
    sourceUri = mediaUri,
    source = SongSource.LOCAL,
    sizeBytes = sizeBytes,
    dateAddedSec = dateAddedSec,
)

private fun CrossSyncPlaylistLinkEntity.toModel() = CrossSyncPlaylistLink(
    localPlaylistId = localPlaylistId,
    remotePlaylistId = remotePlaylistId,
    createdAtSec = createdAtSec,
    lastSyncedAtSec = lastSyncedAtSec,
    primary = runCatching { CrossSyncPrimary.valueOf(primarySource) }.getOrDefault(CrossSyncPrimary.YOUTUBE_MUSIC),
    missingTrackPolicy = runCatching { CrossSyncMissingTrackPolicy.valueOf(missingTrackPolicy) }.getOrDefault(CrossSyncMissingTrackPolicy.SHOW_ONLINE),
    autoLinked = autoLinked,
)

private fun CrossSyncRemoteItemEntity.toRemoteTrack() = RemoteTrack(
    sourceId = remoteTrackId,
    sourceUrl = sourceUrl,
    title = title,
    artist = artist,
    durationMs = durationMs,
    thumbnailUrl = thumbnailUrl,
    backend = StreamSource.NEWPIPE,
)

private fun RemoteTrack.toEntity(provider: String, playlist: String, index: Int, added: Long) = CrossSyncRemoteItemEntity(
    provider = provider,
    remotePlaylistId = playlist,
    remoteTrackId = sourceId,
    position = index,
    addedAtSec = added,
    sourceUrl = sourceUrl,
    title = title,
    artist = artist,
    durationMs = durationMs,
    thumbnailUrl = thumbnailUrl,
)

private fun CrossSyncPendingDownloadEntity.toModel(remote: CrossSyncRemoteItemEntity) = PendingPlaylistTrack(
    playlistId = playlistId,
    remoteTrack = remote.toRemoteTrack(),
    downloadId = downloadId,
    position = position,
    createdAtSec = createdAtSec,
    state = terminalState?.let { runCatching { PendingCrossSyncState.valueOf(it) }.getOrNull() } ?: PendingCrossSyncState.ACTIVE,
    errorReason = errorReason,
)

private fun DesktopM3uPlaylistImporter.Match.toEntity(index: Int) = PlaylistImportItemEntity(
    importLogId = 0,
    sourceEntry = sourceEntry,
    matchedSongId = song?.id,
    matchedTitle = song?.title,
    matchedArtist = song?.artist,
    matchScore = score,
    position = index,
)

private fun toImportLog(source: String, time: Long, matches: List<DesktopM3uPlaylistImporter.Match>) = PlaylistImportLog(
    sourceName = source,
    importedAtSec = time,
    items = matches.map { PlaylistImportItem(it.sourceEntry, it.song?.id, it.song?.title, it.song?.artist, it.score) },
)

private suspend fun <T> Flow<T>.firstValue(): T? = firstOrNull()
