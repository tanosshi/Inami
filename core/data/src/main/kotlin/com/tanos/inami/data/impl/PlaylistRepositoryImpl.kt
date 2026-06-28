package com.tanos.inami.data.impl

import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.data.PlaylistRepository
import com.tanos.inami.data.internal.toPlaylist
import com.tanos.inami.data.internal.toModel
import com.tanos.inami.data.internal.toSong
import com.tanos.inami.database.PlaylistDao
import com.tanos.inami.database.PlaylistEntity
import com.tanos.inami.database.PlaylistImportItemEntity
import com.tanos.inami.database.PlaylistSongEntity
import com.tanos.inami.database.SongDao
import com.tanos.inami.model.Playlist
import com.tanos.inami.model.PlaylistImportItem
import com.tanos.inami.model.PlaylistImportLog
import com.tanos.inami.model.Song
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
@Singleton
internal class PlaylistRepositoryImpl @Inject constructor(
    private val playlistDao: PlaylistDao,
    private val songDao: SongDao,
    @Dispatcher(InamiDispatcher.IO) private val ioDispatcher: CoroutineDispatcher,
) : PlaylistRepository {

    override fun observePlaylists(): Flow<List<Playlist>> =
        playlistDao.observePlaylists().flatMapLatest { entities ->
            if (entities.isEmpty()) {
                flowOf(emptyList())
            } else {
                combine(entities.map { entity -> playlistDao.observePlaylistTracks(entity.id) }) { trackLists ->
                    entities.mapIndexed { index, entity ->
                        val tracks = trackLists[index]
                        entity.toPlaylist(
                            trackCount = tracks.size,
                            artworkUris = tracks.mapNotNull { it.artworkUri }.distinct().take(4),
                        )
                    }
                }
            }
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
        val matches = M3uPlaylistImporter.match(m3uContent, songDao.getAllActive())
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

    override suspend fun renamePlaylist(playlistId: Long, name: String) = withContext(ioDispatcher) {
        val existing = playlistDao.observePlaylist(playlistId).firstOrNull() ?: return@withContext
        playlistDao.updatePlaylist(existing.copy(name = name))
    }

    override suspend fun deletePlaylist(playlistId: Long) = withContext(ioDispatcher) {
        val existing = playlistDao.observePlaylist(playlistId).firstOrNull() ?: return@withContext
        playlistDao.deletePlaylist(existing)
    }

    override suspend fun addToPlaylist(playlistId: Long, songIds: List<Long>) = withContext(ioDispatcher) {
        if (songIds.isEmpty()) return@withContext
        val start = playlistDao.maxPosition(playlistId) + 1
        playlistDao.insertMembers(
            songIds.mapIndexed { offset, songId ->
                PlaylistSongEntity(playlistId = playlistId, songId = songId, position = start + offset)
            },
        )
    }

    override suspend fun removeFromPlaylist(playlistId: Long, songId: Long) = withContext(ioDispatcher) {
        playlistDao.removeMember(playlistId, songId)
    }

    override suspend fun reorder(playlistId: Long, orderedSongIds: List<Long>) = withContext(ioDispatcher) {
        playlistDao.reorder(playlistId, orderedSongIds)
    }
}
