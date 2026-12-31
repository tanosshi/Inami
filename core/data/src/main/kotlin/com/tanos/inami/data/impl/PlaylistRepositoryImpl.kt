package com.tanos.inami.data.impl

import com.tanos.inami.model.SpotifyIds
import com.tanos.inami.database.cameFromOnline
import com.tanos.inami.data.PlaylistRowId
import com.tanos.inami.common.DistributionFeatures
import android.content.Context
import com.tanos.inami.data.AutoPlaylistRepository
import dagger.Lazy
import dagger.hilt.android.qualifiers.ApplicationContext
import com.tanos.inami.common.PlaybackHaptics
import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.data.PlaylistRepository
import com.tanos.inami.data.CrossSyncPlaylistLink
import com.tanos.inami.data.PlaylistChange
import com.tanos.inami.data.PlaylistChangeKind
import com.tanos.inami.data.PlaylistOnlineRow
import com.tanos.inami.common.UserFacingException
import com.tanos.inami.data.CrossSyncMissingTrackPolicy
import com.tanos.inami.data.CrossSyncDownloadRequest
import com.tanos.inami.data.PendingCrossSyncState
import com.tanos.inami.data.PendingPlaylistTrack
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.database.PlaylistDao
import com.tanos.inami.database.PlaylistEntity
import com.tanos.inami.database.PlaylistMemberArtworkRow
import com.tanos.inami.database.PlaylistImportItemEntity
import com.tanos.inami.database.PlaylistImportLogWithItems
import com.tanos.inami.database.CrossSyncOutgoingEntity
import com.tanos.inami.database.OutgoingKind
import com.tanos.inami.database.CrossSyncPlaylistLinkEntity
import com.tanos.inami.database.CrossSyncRemoteItemEntity
import com.tanos.inami.database.SpotifyPlaylistLinkEntity
import com.tanos.inami.database.CrossSyncPendingDownloadEntity
import com.tanos.inami.database.SongDao
import com.tanos.inami.database.SongEntity
import com.tanos.inami.model.Playlist
import com.tanos.inami.model.PlaylistImportItem
import com.tanos.inami.model.PlaylistImportLog
import com.tanos.inami.data.internal.toSong
import com.tanos.inami.data.internal.withLibraryStream
import com.tanos.inami.model.Song
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.SpotifyPlaylistLink
import com.tanos.inami.model.StreamSource
import com.tanos.inami.model.SongSource
import com.tanos.inami.model.uploaderArtistOrNull
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.time.Instant
import com.tanos.inami.data.PlaylistShelfStore
import com.tanos.inami.model.PlaylistShelf
import com.tanos.inami.model.playlistShelfKey
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.serialization.json.Json
import com.tanos.inami.data.SongLinks

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
@Singleton
internal class PlaylistRepositoryImpl @Inject constructor(
    @ApplicationContext private val context: Context,
    private val playlistDao: PlaylistDao,
    private val songDao: SongDao,
    private val settingsRepository: SettingsRepository,
    private val autoPlaylists: Lazy<AutoPlaylistRepository>,
    private val features: DistributionFeatures,
    private val linkedPlaylists: LinkedPlaylistStore,
    private val shelfStore: PlaylistShelfStore,
    private val songLinks: SongLinks,
    @Dispatcher(InamiDispatcher.IO) private val ioDispatcher: CoroutineDispatcher,
) : PlaylistRepository {

    /** Without online music an unmatched entry could never play, so only library songs are imported. */
    private suspend fun matchImport(m3uContent: String): List<M3uPlaylistImporter.Match> {
        val matches = M3uPlaylistImporter.match(m3uContent, songDao.getAllActive())
        if (features.onlineMusic || matches.isEmpty()) return matches
        return matches.filter { it.song != null }
            .ifEmpty { throw IllegalArgumentException("None of these songs are in your library") }
    }

    override fun observePlaylists(): Flow<List<Playlist>> =
        combine(
            playlistDao.observePlaylists(),
            playlistDao.observeYouTubeMusicLinks(),
        ) { entities, links ->
            val hidden = links.filter { it.autoLinked }.mapTo(hashSetOf()) { it.localPlaylistId }
            entities.filterNot { it.id in hidden }
        }.distinctUntilChanged().flatMapLatest { entities ->
            if (entities.isEmpty()) {
                flowOf(emptyList())
            } else {
                // One light membership query for every playlist; per-playlist track queries re-ran their
                // play-count subqueries for each playlist on every library write.
                val localMembers = playlistDao.observePlaylistMemberArtwork()
                    .map(::localPlaylistMembers)
                    .distinctUntilChanged()
                    .flowOn(ioDispatcher)
                val onlineMembers = combine(
                    entities.map { entity -> playlistDao.observeUnbackedYouTubeMusicItems(entity.id) },
                ) { rows -> rows.toList() }
                val resolvedMembers = combine(
                    playlistDao.observeResolvedItemCounts(),
                    playlistDao.observeResolvedItemArtwork().map(::collageArtwork),
                ) { counts, artwork -> counts to artwork }
                    .distinctUntilChanged()
                    .flowOn(ioDispatcher)
                combine(
                    localMembers,
                    onlineMembers,
                    resolvedMembers,
                    settingsRepository.observeSettings().map { it.streamingEnabled }.distinctUntilChanged(),
                ) { local, online, (resolved, resolvedArtwork), streamingEnabled ->
                    val resolvedById = resolved.associate { it.playlistId to it.count }
                    entities.mapIndexed { index, entity ->
                        playlistSummary(
                            entity = entity,
                            localMembers = local[entity.id] ?: LocalPlaylistMembers.EMPTY,
                            onlineTracks = online[index],
                            onlineVisible = streamingEnabled,
                            resolvedCount = if (streamingEnabled) resolvedById[entity.id] ?: 0 else 0,
                            resolvedArtwork = if (streamingEnabled) resolvedArtwork[entity.id].orEmpty() else emptyList(),
                        )
                    }
                }
            }
        }

    override fun observePlaylistOpens(): Flow<Map<Long, Pair<Int, Long>>> =
        playlistDao.observePlaylistOpens()
            .map { rows -> rows.associate { it.playlistId to (it.openCount to it.lastOpenedAtSec) } }
            .distinctUntilChanged()

    override suspend fun recordPlaylistOpened(playlistId: Long) = withContext(ioDispatcher) {
        playlistDao.recordPlaylistOpened(playlistId, System.currentTimeMillis() / 1_000)
    }

    override fun observePlaylistShelf(): Flow<PlaylistShelf> = shelfStore.shelf

    override suspend fun recordPlaylistPlayed(playlistId: String) =
        shelfStore.recordPlay(playlistShelfKey(playlistId), System.currentTimeMillis() / 1_000)

    override suspend fun setPlaylistPinned(keys: List<String>, pinned: Boolean) = shelfStore.setPinned(keys, pinned)

    override fun observeUnavailableSongIds(playlistId: Long): Flow<Set<Long>> =
        playlistDao.observeUnavailablePlaylistSongIds(playlistId)
            .map { ids -> ids.toSet() }
            .distinctUntilChanged()

    override suspend fun replaceMissingSong(missingSongId: Long, replacementSongId: Long): Int =
        withContext(ioDispatcher) {
            songLinks.move(fromId = missingSongId, toId = replacementSongId)
        }

    override fun observePlaylist(playlistId: Long): Flow<Playlist?> =
        combine(
            playlistDao.observePlaylist(playlistId),
            playlistDao.observePlaylistTracks(playlistId),
            playlistDao.observeImportLog(playlistId),
        ) { entity, tracks, importLog ->
            entity?.toPlaylist(
                trackCount = tracks.size,
                artworkUris = tracks.mapNotNull { it.artworkUri }.distinct().take(4),
                importLog = importLog?.toModel(),
            )
        }

    override fun observePlaylistTracks(playlistId: Long): Flow<List<Song>> =
        playlistDao.observePlaylistTracks(playlistId).map { rows -> rows.map { it.toSong() } }

    override fun observePlaylistsWith(songId: Long): Flow<Set<Long>> =
        playlistDao.observePlaylistIdsContaining(songId).map(List<Long>::toSet).distinctUntilChanged()

    override fun observeCrossSyncLinks(): Flow<List<CrossSyncPlaylistLink>> =
        playlistDao.observeYouTubeMusicLinks().map { links -> links.map { it.toModel() } }

    override fun observeCrossSyncOnlineTracks(localPlaylistId: Long): Flow<List<RemoteTrack>> =
        playlistDao.observeYouTubeMusicRemoteItems(localPlaylistId).map { items ->
            items.map { it.toRemoteTrack() }
        }

    override fun observeOnlineRows(playlistId: Long): Flow<List<PlaylistOnlineRow>> =
        playlistDao.observeOnlineItems(playlistId).map { items ->
            items.distinctBy { it.remoteTrackId }.map { item ->
                PlaylistOnlineRow(
                    track = item.toRemoteTrack(),
                    localSongId = item.localSongId,
                    linked = item.provider == LINKED_PROVIDER,
                )
            }
        }.distinctUntilChanged()

    override fun observePlaylistChanges(): Flow<List<PlaylistChange>> =
        playlistDao.observeAllOutgoing().map { items -> items.mapNotNull { it.toModel() } }.distinctUntilChanged()

    override suspend fun removeOnlineTracks(playlistId: Long, remoteTrackIds: Set<String>): Unit =
        withContext(ioDispatcher) {
            if (remoteTrackIds.isEmpty()) return@withContext
            playlistDao.removeOnlineItems(playlistId, remoteTrackIds, Instant.now().epochSecond)
        }

    override fun observeAllPendingCrossSyncDownloads(): Flow<List<PendingPlaylistTrack>> =
        playlistDao.observeAllPendingCrossSyncDownloads().map { it.withTracks() }

    private suspend fun List<CrossSyncPendingDownloadEntity>.withTracks(): List<PendingPlaylistTrack> {
        val items = map { it.playlistId }.distinct()
            .associateWith { id -> playlistDao.onlineItems(id).associateBy { it.remoteTrackId } }
        return mapNotNull { pending ->
            items[pending.playlistId]?.get(pending.remoteTrackId)?.let { pending.toModel(it) }
        }
    }

    override suspend fun markPendingCrossSyncDownloadActive(downloadId: String): Unit = withContext(ioDispatcher) {
        playlistDao.markPendingCrossSyncDownloadTerminal(downloadId, terminalState = null, errorReason = null)
    }

    override fun observePendingCrossSyncDownloads(playlistId: Long): Flow<List<PendingPlaylistTrack>> =
        combine(
            playlistDao.observePendingCrossSyncDownloads(playlistId),
            playlistDao.observeOnlineItems(playlistId),
        ) { pending, remoteItems ->
            val remoteById = remoteItems.associateBy { it.remoteTrackId }
            pending.mapNotNull { association ->
                remoteById[association.remoteTrackId]?.let { remote -> association.toModel(remote) }
            }
        }

    override suspend fun pendingCrossSyncDownloads(): List<PendingPlaylistTrack> = withContext(ioDispatcher) {
        playlistDao.deleteOrphanedPendingCrossSyncDownloads()
        playlistDao.pendingCrossSyncDownloads().withTracks()
    }

    override suspend fun recordPendingCrossSyncDownload(
        playlistId: Long,
        request: CrossSyncDownloadRequest,
        downloadId: String,
    ): Unit = withContext(ioDispatcher) {
        playlistDao.upsertPendingCrossSyncDownload(
            CrossSyncPendingDownloadEntity(
                playlistId = playlistId,
                remoteTrackId = request.track.sourceId,
                downloadId = downloadId,
                position = request.position,
                createdAtSec = Instant.now().epochSecond,
                replacementJson = request.replacement?.let { PendingReplacementJson.encodeToString(RemoteTrack.serializer(), it) },
            ),
        )
    }

    override suspend fun markPendingCrossSyncDownloadTerminal(
        downloadId: String,
        state: PendingCrossSyncState,
        errorReason: String?,
    ): Unit = withContext(ioDispatcher) {
        require(state != PendingCrossSyncState.ACTIVE)
        playlistDao.markPendingCrossSyncDownloadTerminal(downloadId, state.name, errorReason)
    }

    override suspend fun removePendingCrossSyncDownload(downloadId: String): Unit = withContext(ioDispatcher) {
        playlistDao.deletePendingCrossSyncDownload(downloadId)
    }

    override suspend fun reconcilePendingCrossSyncDownloads(): Unit = withContext(ioDispatcher) {
        playlistDao.deleteOrphanedPendingCrossSyncDownloads()
    }

    override fun observeResolvedOnlineTracks(playlistId: Long): Flow<List<RemoteTrack>> =
        playlistDao.observeResolvedItems(resolvedKey(playlistId)).map { items ->
            items.map { it.toRemoteTrack() }
        }

    override suspend fun addResolvedOnlineTracks(
        playlistId: Long,
        tracks: List<RemoteTrack>,
    ): Unit = withContext(ioDispatcher) {
        if (tracks.isEmpty()) return@withContext
        val nowSec = Instant.now().epochSecond
        val service = playlistDao.youtubeMusicLink(playlistId)?.service
        playlistDao.addOwnOnlineItems(
            playlistId = playlistId,
            uploadable = tracks.filter { service != null && it.canGoTo(service) }.mapTo(HashSet()) { it.sourceId },
            nowSec = nowSec,
            items = tracks.distinctBy { it.sourceId }.map { it.toResolvedItem(playlistId, nowSec) },
        )
    }

    override suspend fun replaceOnlineTrack(playlistId: Long, remoteTrackId: String, replacement: RemoteTrack): Unit =
        withContext(ioDispatcher) {
            val nowSec = Instant.now().epochSecond
            val service = playlistDao.youtubeMusicLink(playlistId)?.service
            playlistDao.replaceOwnOnlineItem(
                playlistId = playlistId,
                remoteTrackId = remoteTrackId,
                item = replacement.toResolvedItem(playlistId, nowSec),
                uploadable = service != null && replacement.canGoTo(service),
                nowSec = nowSec,
            )
        }

    private fun RemoteTrack.toResolvedItem(playlistId: Long, nowSec: Long) = CrossSyncRemoteItemEntity(
        provider = RESOLVED_PROVIDER,
        remotePlaylistId = resolvedKey(playlistId),
        remoteTrackId = sourceId,
        position = 0,
        addedAtSec = nowSec,
        sourceUrl = sourceUrl,
        title = title,
        artist = artist?.uploaderArtistOrNull(),
        durationMs = durationMs,
        thumbnailUrl = thumbnailUrl,
    )

    override suspend fun clearResolvedOnlineTracks(playlistId: Long): Unit = withContext(ioDispatcher) {
        playlistDao.deleteResolvedItems(resolvedKey(playlistId))
    }

    override suspend fun spotifyPlaylistLink(spotifyPlaylistId: String): SpotifyPlaylistLink? =
        withContext(ioDispatcher) { playlistDao.spotifyPlaylistLink(spotifyPlaylistId)?.toModel() }

    override fun observeSpotifyPlaylistLink(localPlaylistId: Long): Flow<SpotifyPlaylistLink?> =
        playlistDao.observeSpotifyPlaylistLink(localPlaylistId).map { it?.toModel() }.distinctUntilChanged()

    override suspend fun saveSpotifyPlaylistLink(link: SpotifyPlaylistLink): Unit = withContext(ioDispatcher) {
        playlistDao.upsertSpotifyPlaylistLink(
            SpotifyPlaylistLinkEntity(
                spotifyPlaylistId = link.spotifyPlaylistId,
                localPlaylistId = link.localPlaylistId,
                owner = link.owner,
                totalSongs = link.totalSongs,
                matchedSongs = link.matchedSongs,
                matchedTrackUris = link.matchedTrackUris.joinToString("\n"),
                syncedAtSec = link.syncedAtSec,
            ),
        )
    }

    override suspend fun replaceOnlineTrackWithLocal(
        playlistId: Long,
        remoteTrackId: String,
        localSongId: Long,
    ): Boolean = withContext(ioDispatcher) {
        if (remoteTrackId.isBlank()) return@withContext false
        if (playlistDao.onlineItems(playlistId).none { it.remoteTrackId == remoteTrackId }) return@withContext false
        playlistDao.backOnlineItems(playlistId, mapOf(remoteTrackId to localSongId), Instant.now().epochSecond)
        true
    }

    override suspend fun replacePendingCrossSyncDownload(
        playlistId: Long,
        remoteTrackId: String,
        localSongId: Long,
        downloadId: String,
    ): Boolean = withContext(ioDispatcher) {
        if (remoteTrackId.isBlank() || downloadId.isBlank()) return@withContext false
        playlistDao.backPendingDownload(
            playlistId = playlistId,
            remoteTrackId = remoteTrackId,
            localSongId = localSongId,
            downloadId = downloadId,
            addedAtSec = Instant.now().epochSecond,
        )
    }

    override suspend fun backfillOnlineTrackArtist(remoteTrackId: String, artist: String): Unit =
        withContext(ioDispatcher) {
            if (remoteTrackId.isBlank() || artist.isBlank()) return@withContext
            playlistDao.backfillRemoteItemArtist(remoteTrackId, artist)
        }

    override suspend fun backfillOnlineTrackArtwork(remoteTrackId: String, thumbnailUrl: String): Unit =
        withContext(ioDispatcher) {
            if (remoteTrackId.isBlank() || thumbnailUrl.isBlank()) return@withContext
            playlistDao.backfillRemoteItemArtwork(remoteTrackId, thumbnailUrl)
        }

    private fun resolvedKey(playlistId: Long): String = "local:$playlistId"

    private companion object {
        const val RESOLVED_PROVIDER = "RESOLVED"
        const val LINKED_PROVIDER = "YOUTUBE_MUSIC"
    }

    override suspend fun crossSyncLinks(): List<CrossSyncPlaylistLink> = withContext(ioDispatcher) {
        playlistDao.youtubeMusicLinks().map { it.toModel() }
    }

    override suspend fun linkYouTubeMusicPlaylist(
        localPlaylistId: Long,
        remotePlaylistId: String,
        missingTrackPolicy: CrossSyncMissingTrackPolicy,
        autoLinked: Boolean,
        followOnly: Boolean,
        fromYouTubeMusic: Boolean,
    ) = withContext(ioDispatcher) {
        val links = playlistDao.youtubeMusicLinks()
        val remoteKey = remotePlaylistId.removePrefix("VL")
        val taken = links.firstOrNull {
            it.localPlaylistId != localPlaylistId && it.remotePlaylistId.removePrefix("VL") == remoteKey
        }
        if (taken != null) {
            // An opened online playlist keeps a hidden stand-in; the user's own playlist takes over from it.
            if (!taken.autoLinked) throw UserFacingException("That online playlist already syncs with another playlist.")
            playlistDao.deleteYouTubeMusicRemoteItems(taken.remotePlaylistId)
            playlistDao.observePlaylist(taken.localPlaylistId).firstOrNull()?.let { playlistDao.deletePlaylist(it) }
        }
        val current = links.firstOrNull { it.localPlaylistId == localPlaylistId }
        val same = current?.takeIf { it.remotePlaylistId.removePrefix("VL") == remoteKey }
        if (current != null && same == null) playlistDao.unlinkKeepingOnlineItems(localPlaylistId)
        val copyOfSame = playlistDao.onlineCopies()
            .any { it.localPlaylistId == localPlaylistId && it.remotePlaylistId.removePrefix("VL") == remoteKey }
        playlistDao.deleteOnlineCopy(localPlaylistId)
        CrossSyncLog.step(
            "link playlist=$localPlaylistId online=$remotePlaylistId policy=$missingTrackPolicy auto=$autoLinked " +
                "followOnly=$followOnly new=${same == null}",
        )
        playlistDao.upsertCrossSyncLink(
            same?.copy(
                missingTrackPolicy = missingTrackPolicy.name,
                autoLinked = autoLinked,
                followOnly = followOnly,
                onlineOrigin = same.cameFromOnline || fromYouTubeMusic,
                // The user's own choice for this playlist outlives a download switch that had claimed it.
                autoDownloadOwner = null,
                autoDownloadCreatedPlaylist = false,
                restorePrimarySource = null,
                restoreMissingTrackPolicy = null,
                restoreAutoLinked = false,
            ) ?: CrossSyncPlaylistLinkEntity(
                localPlaylistId = localPlaylistId,
                provider = LINKED_PROVIDER,
                remotePlaylistId = remotePlaylistId,
                createdAtSec = Instant.now().epochSecond,
                primarySource = LINKED_PROVIDER,
                missingTrackPolicy = missingTrackPolicy.name,
                autoLinked = autoLinked,
                followOnly = followOnly,
                onlineOrigin = autoLinked || fromYouTubeMusic || copyOfSame,
            ),
        )
    }

    override fun observeOnlineCopies(): Flow<Map<Long, String>> =
        playlistDao.observeOnlineCopies().map { copies -> copies.associate { it.localPlaylistId to it.remotePlaylistId } }

    override suspend fun reorderRows(playlistId: Long, shown: List<PlaylistRowId>) = withContext(ioDispatcher) {
        playlistDao.reorderRows(playlistId, shown, System.currentTimeMillis())
    }

    override suspend fun unlinkYouTubeMusicPlaylist(localPlaylistId: Long) = withContext(ioDispatcher) {
        CrossSyncLog.step("unlink playlist=$localPlaylistId")
        playlistDao.unlinkKeepingOnlineItems(localPlaylistId)
    }

    override suspend fun markYouTubeMusicPlaylistSynced(
        localPlaylistId: Long,
        syncedAtSec: Long,
    ) = withContext(ioDispatcher) {
        playlistDao.markYouTubeMusicLinkSynced(localPlaylistId, syncedAtSec)
    }

    override suspend fun recordYouTubeMusicRemoteItems(
        remotePlaylistId: String,
        tracks: List<RemoteTrack>,
        firstLoad: Boolean,
        loadedAtSec: Long,
    ): Unit = withContext(ioDispatcher) {
        val known = playlistDao.youtubeMusicRemoteItems(remotePlaylistId).mapTo(HashSet()) { it.remoteTrackId }
        linkedPlaylists.recordListing(remotePlaylistId, tracks, firstLoad, loadedAtSec)
        // Opened online playlists are only looked through when they are synced or downloaded.
        val link = playlistDao.youtubeMusicLinks().firstOrNull { it.remotePlaylistId == remotePlaylistId && !it.autoLinked }
        val fresh = tracks.mapNotNullTo(HashSet()) { track -> track.sourceId.takeIf { it !in known } }
        if (link != null && fresh.isNotEmpty()) {
            linkedPlaylists.backOwnedSongs(link.localPlaylistId, linkedPlaylists.libraryMatcher(), fresh)
        }
    }

    override suspend fun createPlaylist(name: String): Long = withContext(ioDispatcher) {
        playlistDao.insertPlaylist(
            PlaylistEntity(name = name, createdAtSec = Instant.now().epochSecond, isSmart = false),
        )
    }

    override suspend fun importPlaylist(
        name: String,
        sourceName: String,
        m3uContent: String,
    ): Pair<Long, PlaylistImportLog> = withContext(ioDispatcher) {
        val importedAt = Instant.now().epochSecond
        val matches = matchImport(m3uContent)
        require(matches.isNotEmpty()) { "This file does not contain any playlist entries" }
        val items = matches.mapIndexed { index, match ->
            PlaylistImportItemEntity(
                importLogId = 0,
                sourceEntry = match.sourceEntry,
                matchedSongId = match.song?.id,
                matchedTitle = match.song?.title,
                matchedArtist = match.song?.artist,
                matchScore = match.score,
                position = index,
            )
        }
        val id = playlistDao.insertImportedPlaylist(
            playlist = PlaylistEntity(name = name, createdAtSec = importedAt, isSmart = false),
            songIds = matches.mapNotNull { it.song?.id },
            sourceName = sourceName,
            importedAtSec = importedAt,
            items = items,
        )
        id to PlaylistImportLog(
            sourceName = sourceName,
            importedAtSec = importedAt,
            items = items.map {
                PlaylistImportItem(
                    sourceEntry = it.sourceEntry,
                    matchedSongId = it.matchedSongId,
                    matchedTitle = it.matchedTitle,
                    matchedArtist = it.matchedArtist,
                    matchScore = it.matchScore,
                )
            },
        )
    }

    override suspend fun syncImportedPlaylist(
        name: String,
        sourceName: String,
        m3uContent: String,
        replaceExisting: Boolean,
    ): Pair<Long, PlaylistImportLog> = withContext(ioDispatcher) {
        val importedAt = Instant.now().epochSecond
        val matches = matchImport(m3uContent)
        val items = matches.mapIndexed { index, match ->
            PlaylistImportItemEntity(
                importLogId = 0,
                sourceEntry = match.sourceEntry,
                matchedSongId = match.song?.id,
                matchedTitle = match.song?.title,
                matchedArtist = match.song?.artist,
                matchScore = match.score,
                position = index,
            )
        }
        val existing = playlistDao.importLogBySource(sourceName)
        val playlistId = if (existing == null) {
            playlistDao.insertImportedPlaylist(
                playlist = PlaylistEntity(name = name, createdAtSec = importedAt, isSmart = false),
                songIds = matches.mapNotNull { it.song?.id },
                sourceName = sourceName,
                importedAtSec = importedAt,
                items = items,
            )
        } else {
            val matchedSongIds = matches.mapNotNull { it.song?.id }
            val songIds = if (replaceExisting) {
                matchedSongIds
            } else {
                playlistDao.playlistSongIds(existing.log.playlistId) + matchedSongIds
            }
            playlistDao.replaceImportedPlaylist(
                playlistId = existing.log.playlistId,
                songIds = songIds,
                log = existing.log.copy(importedAtSec = importedAt),
                items = items,
            )
            existing.log.playlistId
        }
        playlistId to PlaylistImportLog(
            sourceName = sourceName,
            importedAtSec = importedAt,
            items = items.map {
                PlaylistImportItem(
                    sourceEntry = it.sourceEntry,
                    matchedSongId = it.matchedSongId,
                    matchedTitle = it.matchedTitle,
                    matchedArtist = it.matchedArtist,
                    matchScore = it.matchScore,
                )
            },
        )
    }

    override suspend fun matchLinkedPlaylistEntry(m3uContent: String): PlaylistImportLog =
        withContext(ioDispatcher) {
            PlaylistImportLog(
                sourceName = "Downloaded track",
                importedAtSec = Instant.now().epochSecond,
                items = M3uPlaylistImporter.match(m3uContent, songDao.getAllActive()).map { match ->
                    PlaylistImportItem(
                        sourceEntry = match.sourceEntry,
                        matchedSongId = match.song?.id,
                        matchedTitle = match.song?.title,
                        matchedArtist = match.song?.artist,
                        matchScore = match.score,
                    )
                },
            )
        }

    override suspend fun syncLinkedPlaylist(
        playlistId: Long,
        m3uContent: String,
        replaceExisting: Boolean,
        firstSync: Boolean,
        syncedAtSec: Long,
    ): PlaylistImportLog = withContext(ioDispatcher) {
        val matches = matchImport(m3uContent)
        val matchedSongIds = matches.mapNotNull { it.song?.id }
        playlistDao.syncLinkedPlaylistMembers(
            playlistId = playlistId,
            matchedSongIds = matchedSongIds,
            replaceExisting = replaceExisting,
            firstSync = firstSync,
            syncedAtSec = syncedAtSec,
        )
        PlaylistImportLog(
            sourceName = "YouTube Music",
            importedAtSec = syncedAtSec,
            items = matches.map { match ->
                PlaylistImportItem(
                    sourceEntry = match.sourceEntry,
                    matchedSongId = match.song?.id,
                    matchedTitle = match.song?.title,
                    matchedArtist = match.song?.artist,
                    matchScore = match.score,
                )
            },
        )
    }

    override suspend fun setPlaylistCover(playlistId: Long, uri: String?) = withContext(ioDispatcher) {
        playlistDao.setCustomArtwork(playlistId, uri)
    }

    override suspend fun renamePlaylist(playlistId: Long, name: String) = withContext(ioDispatcher) {
        playlistDao.renameByUser(playlistId, name, System.currentTimeMillis())
    }

    override suspend fun deletePlaylist(playlistId: Long) = withContext(ioDispatcher) {
        // Deleting an auto playlist switches it off; otherwise the next refresh would bring it back.
        autoPlaylists.get().kindFor(playlistId)?.let { kind ->
            autoPlaylists.get().setEnabled(kind, enabled = false)
            return@withContext
        }
        val existing = playlistDao.observePlaylist(playlistId).firstOrNull() ?: return@withContext
        shelfStore.forget(playlistId.toString())
        // No FK cascade covers online rows — remove them with their playlist.
        playlistDao.youtubeMusicLink(playlistId)?.let { playlistDao.deleteYouTubeMusicRemoteItems(it.remotePlaylistId) }
        playlistDao.deleteResolvedItems(resolvedKey(playlistId))
        playlistDao.deletePlaylist(existing)
    }

    override suspend fun addToPlaylist(playlistId: Long, songIds: List<Long>) = withContext(ioDispatcher) {
        if (songIds.isEmpty()) return@withContext
        val songs = songIds.distinct().chunked(SONG_LOOKUP_CHUNK).flatMap { songDao.getByIds(it) }.associateBy { it.id }
        playlistDao.addMembers(playlistId, songIds.distinct().mapNotNull(songs::get), Instant.now().epochSecond)
        PlaybackHaptics.playAddLibrary(context)
    }

    override suspend fun removeFromPlaylist(playlistId: Long, songId: Long) = withContext(ioDispatcher) {
        playlistDao.removeSongAndItsOnlineItem(playlistId, songId, Instant.now().epochSecond)
        PlaybackHaptics.playDeleteItem(context)
    }

    override suspend fun reorder(playlistId: Long, orderedSongIds: List<Long>) = withContext(ioDispatcher) {
        playlistDao.reorder(playlistId, orderedSongIds)
    }
}

private fun CrossSyncPlaylistLinkEntity.toModel() = CrossSyncPlaylistLink(
    localPlaylistId = localPlaylistId,
    remotePlaylistId = remotePlaylistId,
    createdAtSec = createdAtSec,
    lastSyncedAtSec = lastSyncedAtSec,
    missingTrackPolicy = runCatching { CrossSyncMissingTrackPolicy.valueOf(missingTrackPolicy) }
        .getOrDefault(CrossSyncMissingTrackPolicy.SHOW_ONLINE),
    autoLinked = autoLinked,
    autoDownloadCopy = autoDownloadOwner != null && (autoDownloadCreatedPlaylist || restoreAutoLinked),
    followOnly = followOnly,
    fromYouTubeMusic = cameFromOnline,
)

private fun CrossSyncOutgoingEntity.toModel(): PlaylistChange? {
    val shown = when (runCatching { OutgoingKind.valueOf(kind) }.getOrNull()) {
        OutgoingKind.ADD -> PlaylistChangeKind.UPLOADING
        OutgoingKind.ADD_FAILED -> PlaylistChangeKind.UPLOAD_FAILED
        OutgoingKind.NO_MATCH -> PlaylistChangeKind.NOT_FOUND_ONLINE
        OutgoingKind.REMOVE -> PlaylistChangeKind.REMOVING
        OutgoingKind.REMOVED_ONLINE -> PlaylistChangeKind.REMOVED_ONLINE
        OutgoingKind.KEPT_LOCAL, OutgoingKind.HIDDEN, null -> return null
    }
    return PlaylistChange(
        playlistId = playlistId,
        key = itemKey,
        songId = songId,
        kind = shown,
        title = title,
        artist = artist,
        errorReason = errorReason,
    )
}

private const val SONG_LOOKUP_CHUNK = 500

internal data class LocalPlaylistMembers(
    val count: Int,
    val artworkUris: List<String>,
    val leadArtists: List<String> = emptyList(),
    val artistCount: Int = 0,
) {
    companion object {
        val EMPTY = LocalPlaylistMembers(0, emptyList())
    }
}

internal fun localPlaylistMembers(rows: List<PlaylistMemberArtworkRow>): Map<Long, LocalPlaylistMembers> {
    val counts = HashMap<Long, Int>()
    val artwork = HashMap<Long, LinkedHashSet<String>>()
    val artists = HashMap<Long, LinkedHashMap<String, Int>>()
    rows.forEach { row ->
        counts[row.playlistId] = (counts[row.playlistId] ?: 0) + 1
        row.artworkUri?.let { uri ->
            val uris = artwork.getOrPut(row.playlistId) { LinkedHashSet() }
            if (uris.size < PLAYLIST_COLLAGE_SIZE) uris += uri
        }
        row.artist?.leadArtistName()?.let { name ->
            val tally = artists.getOrPut(row.playlistId) { LinkedHashMap() }
            tally[name] = (tally[name] ?: 0) + 1
        }
    }
    return counts.mapValues { (id, count) ->
        val tally = artists[id]
        LocalPlaylistMembers(
            count = count,
            artworkUris = artwork[id]?.toList().orEmpty(),
            // Stable sort keeps first appearance as the tie-break, so equal counts follow playlist order.
            leadArtists = tally?.entries?.sortedByDescending { it.value }?.take(PLAYLIST_LEAD_ARTISTS)?.map { it.key }.orEmpty(),
            artistCount = tally?.size ?: 0,
        )
    }
}

private val LeadArtistSeparators = Regex("""\s*(?:,|;|\s+(?:feat\.?|ft\.?|featuring|x|with)\s+)\s*""", RegexOption.IGNORE_CASE)

private fun String.leadArtistName(): String? =
    split(LeadArtistSeparators, limit = 2).first().trim()
        .takeUnless { it.isEmpty() || it.equals("Unknown Artist", ignoreCase = true) || it == "<unknown>" }

internal fun playlistSummary(
    entity: PlaylistEntity,
    localMembers: LocalPlaylistMembers,
    onlineTracks: List<CrossSyncRemoteItemEntity>,
    onlineVisible: Boolean = true,
    resolvedCount: Int = 0,
    resolvedArtwork: List<String> = emptyList(),
): Playlist = entity.toPlaylist(
    trackCount = localMembers.count + resolvedCount + if (onlineVisible) onlineTracks.size else 0,
    onlineTrackCount = resolvedCount + if (onlineVisible) onlineTracks.size else 0,
    // Hidden linked rows are not counted above, so their artwork must not stand in for the cover either.
    artworkUris = (
        localMembers.artworkUris +
            (if (onlineVisible) onlineTracks.mapNotNull { it.thumbnailUrl } else emptyList()) +
            resolvedArtwork
        ).distinct().take(PLAYLIST_COLLAGE_SIZE),
    leadArtists = localMembers.leadArtists,
    artistCount = localMembers.artistCount,
)

internal fun collageArtwork(rows: List<PlaylistMemberArtworkRow>): Map<Long, List<String>> {
    val artwork = HashMap<Long, LinkedHashSet<String>>()
    rows.forEach { row ->
        val uri = row.artworkUri ?: return@forEach
        val uris = artwork.getOrPut(row.playlistId) { LinkedHashSet() }
        if (uris.size < PLAYLIST_COLLAGE_SIZE) uris += uri
    }
    return artwork.mapValues { it.value.toList() }
}

private const val PLAYLIST_COLLAGE_SIZE = 4
private const val PLAYLIST_LEAD_ARTISTS = 2

private fun PlaylistEntity.toPlaylist(
    trackCount: Int = 0,
    artworkUris: List<String> = emptyList(),
    importLog: PlaylistImportLog? = null,
    onlineTrackCount: Int = 0,
    leadArtists: List<String> = emptyList(),
    artistCount: Int = 0,
): Playlist = Playlist(
    id = id,
    name = name,
    createdAtSec = createdAtSec,
    isSmart = isSmart,
    trackCount = trackCount,
    artworkUris = artworkUris,
    customArtworkUri = customArtworkUri,
    importLog = importLog,
    onlineTrackCount = onlineTrackCount,
    leadArtists = leadArtists,
    artistCount = artistCount,
)

private fun SongEntity.toSong(): Song = Song(
    id = id,
    title = title,
    artist = artist,
    album = album,
    durationMs = durationMs,
    trackNumber = trackNumber ?: 0,
    year = year ?: 0,
    artworkUri = artworkUri,
    sourceUri = mediaUri,
    source = SongSource.LOCAL,
    trackGainDb = trackGainDb,
    albumGainDb = albumGainDb,
    mimeType = mimeType.takeIf { it.isNotBlank() },
    sizeBytes = sizeBytes,
    bitrate = bitrate,
    sampleRate = sampleRate,
    discNumber = discNumber ?: 0,
    dateAddedSec = dateAddedSec,
).withLibraryStream()

private fun PlaylistImportLogWithItems.toModel(): PlaylistImportLog = PlaylistImportLog(
    sourceName = log.sourceName,
    importedAtSec = log.importedAtSec,
    items = items.sortedBy { it.position }.map {
        PlaylistImportItem(
            sourceEntry = it.sourceEntry,
            matchedSongId = it.matchedSongId,
            matchedTitle = it.matchedTitle,
            matchedArtist = it.matchedArtist,
            matchScore = it.matchScore,
        )
    },
)

private fun CrossSyncPendingDownloadEntity.toModel(remote: CrossSyncRemoteItemEntity): PendingPlaylistTrack =
    PendingPlaylistTrack(
        playlistId = playlistId,
        remoteTrack = remote.toRemoteTrack(),
        downloadId = downloadId,
        position = position,
        createdAtSec = createdAtSec,
        state = terminalState
            ?.let { value -> runCatching { PendingCrossSyncState.valueOf(value) }.getOrNull() }
            ?: PendingCrossSyncState.ACTIVE,
        errorReason = errorReason,
        replacement = replacementJson?.let { json ->
            runCatching { PendingReplacementJson.decodeFromString(RemoteTrack.serializer(), json) }.getOrNull()
        },
    )

private val PendingReplacementJson = Json { ignoreUnknownKeys = true }

internal fun CrossSyncRemoteItemEntity.toRemoteTrack(): RemoteTrack {
    val safeSourceId = remoteTrackId.ifBlank {
        sourceUrl.substringAfter("watch?v=", missingDelimiterValue = "")
            .substringBefore("&")
            .ifBlank { sourceUrl.substringAfterLast('/').substringBefore('?') }
    }
    val safeSourceUrl = sourceUrl.ifBlank {
        if (safeSourceId.isNotBlank()) "https://music.youtube.com/watch?v=$safeSourceId" else ""
    }
    return RemoteTrack(
        sourceId = safeSourceId,
        sourceUrl = safeSourceUrl,
        title = title.ifBlank { "Unknown song" },
        // Rows saved before uploader names were cleaned can still read "Artist - Topic".
        artist = artist?.uploaderArtistOrNull(),
        durationMs = durationMs,
        thumbnailUrl = thumbnailUrl,
        backend = StreamSource.NEWPIPE,
        namedByCatalog = SpotifyIds.trackUriIn(safeSourceUrl) != null,
    )
}

private fun SpotifyPlaylistLinkEntity.toModel() = SpotifyPlaylistLink(
    spotifyPlaylistId = spotifyPlaylistId,
    localPlaylistId = localPlaylistId,
    owner = owner,
    totalSongs = totalSongs,
    matchedSongs = matchedSongs,
    matchedTrackUris = matchedTrackUris.split('\n').filterTo(HashSet()) { it.isNotBlank() },
    syncedAtSec = syncedAtSec,
)
