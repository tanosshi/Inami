package com.tanos.inami.remote.host

import com.tanos.inami.data.FavoritesRepository
import com.tanos.inami.data.isOnlineMediaUri
import com.tanos.inami.database.*
import com.tanos.inami.remote.protocol.*
import com.tanos.inami.remote.server.RemoteServerException
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

/**
 * A host's catalog read from the shared [InamiDatabase], for both the Android and the Windows host. All
 * catalog pages are keyset queries with at most 500 rows. What differs per platform comes in through
 * [smart] (smart playlists) and [folderResolver] (where songs live).
 */
open class RoomRemoteLibrarySource(
    private val database: InamiDatabase,
    private val songs: SongDao,
    private val albums: AlbumDao,
    private val artists: ArtistDao,
    private val genres: GenreDao,
    private val playlists: PlaylistDao,
    private val history: PlayStatsDao,
    private val metadata: MetadataCacheDao,
    private val favorites: FavoritesRepository,
    private val playlistRevisions: RemotePlaylistRevisions,
    private val smart: RemoteHostSmartPlaylists,
    private val folderResolver: RemoteHostFolderResolver,
) : RemoteHostLibrarySource {
    private val clock = AtomicLong(System.currentTimeMillis())
    val revision: Long get() = clock.get()

    override val changes: Flow<RemoteHostChange> = merge(
        roomChanges(),
        folderResolver.keyReplaced.transform {
            folderCache.invalidate()
            emit(RemoteHostChange.Invalidated(RemoteEntityType.FOLDER))
            emit(RemoteHostChange.Invalidated(RemoteEntityType.SONG))
        },
        flow {
            var previous: Set<Long>? = null
            combine(favorites.observeFavorites(), favorites.observeFavoriteAlbums(), favorites.observeFavoritePlaylists()) { a, b, c -> Triple(a,b,c) }
                .collect { (likedSongs, _, _) ->
                    val old = previous
                    previous = likedSongs.toSet()
                    if (old != null) {
                        clock.incrementAndGet()
                        emit(RemoteHostChange.Invalidated(RemoteEntityType.FAVORITE))
                        (old union likedSongs).filter { (it in old) != (it in likedSongs) }.chunked(500).forEach {
                            emit(RemoteHostChange.Upserted(RemoteEntityType.SONG, it.map(Long::toString).toSet()))
                        }
                    }
                }
        },
    )

    private fun roomChanges(): Flow<RemoteHostChange> = flow {
        coroutineScope {
            val pending = mutableSetOf<String>()
            val signal = Channel<Unit>(Channel.CONFLATED)
            // Room emits once when its observer is registered; only then can the folder catalog be trusted.
            val watcher = launch {
                var registered = false
                database.invalidationTracker.createFlow(*RemoteHostChangePlanner.TABLES, emitInitialState = true).collect { tables ->
                    if (!registered) {
                        registered = true
                        folderCache.observerAttached()
                        return@collect
                    }
                    if ("songs" in tables) folderCache.invalidate()
                    synchronized(pending) { pending.addAll(tables) }
                    signal.trySend(Unit)
                }
            }
            try {
                val planner = RemoteHostChangePlanner()
                var historyState = history.remoteEventState()
                var metadataSince = metadata.remoteWatermark() ?: 0L
                for (ignored in signal) {
                    val tables = synchronized(pending) { pending.toSet().also { pending.clear() } }
                    clock.incrementAndGet()
                    planner.forTables(tables).forEach { emit(it) }
                    if ("play_events" in tables) {
                        val now = history.remoteEventState()
                        val added = history.remoteEventsAfter(historyState.maxId, RemoteHostChangePlanner.MAX_IDS + 1)
                        // Deletes and bulk imports have no changed-ID journal, so the song catalog is invalidated once.
                        val journaled = added.size <= RemoteHostChangePlanner.MAX_IDS &&
                            now.eventCount == historyState.eventCount + added.size
                        historyState = now
                        val smartIds = playlists.remoteSmartIds(RemoteHostChangePlanner.MAX_IDS).map { "smart:$it" }
                        planner.forPlays(if (journaled) added.map { it.songId }.toSet() else null, smartIds).forEach { emit(it) }
                    }
                    if ("metadata_cache" in tables) {
                        val rows = metadata.remoteChangesSince(metadataSince, RemoteHostChangePlanner.MAX_IDS + 1)
                        val overflow = rows.size > RemoteHostChangePlanner.MAX_IDS
                        metadataSince = if (overflow) (metadata.remoteWatermark() ?: metadataSince) + 1
                            else rows.maxOfOrNull { it.fetchedAtEpochMs } ?: metadataSince
                        planner.forMetadata(rows.take(RemoteHostChangePlanner.MAX_IDS), overflow).forEach { emit(it) }
                    }
                }
            } finally {
                watcher.cancel()
                signal.close()
                folderCache.observerDetached()
            }
        }
    }

    override suspend fun songs(cursor: String?, limit: Int): RemoteHostPage<RemoteSongDto> {
        val rows = songs.remotePage(cursorId(cursor), pageLimit(limit))
        return RemoteHostPage(songDtos(rows), next(rows, limit) { it.song.id })
    }
    override suspend fun songsByIds(ids: List<String>): List<RemoteSongDto> = songDtos(songs.remoteByIds(numericIds(ids)))

    private suspend fun songDtos(rows: List<RemoteHostSongRow>): List<RemoteSongDto> {
        if (rows.isEmpty()) return emptyList()
        val links = songs.remoteGenres(rows.map { it.song.id }).groupBy { it.songId }
        val liked = favorites.observeFavorites().first()
        val locations = folderResolver.resolve(rows.map { it.song })
        return rows.map { row ->
            val song = row.song
            val artist = song.artistId?.let { listOf(RemoteArtistRef(it.toString(), song.artist)) }.orEmpty()
            RemoteSongDto(id = song.id.toString(), title = song.title, artists = artist,
                album = song.albumId?.let { RemoteAlbumRef(it.toString(), song.album) },
                year = song.year, genres = links[song.id].orEmpty().map { RemoteGenreRef(it.genreId.toString(), it.name) },
                folderId = locations[song.id]?.let(folderResolver.tree::folderId), trackNumber = song.trackNumber, discNumber = song.discNumber,
                durationMs = song.durationMs.coerceAtLeast(0), dateAddedMs = song.dateAddedSec * 1000,
                lastPlayedMs = row.lastPlayedSec?.times(1000), playCount = row.playCount,
                favourite = song.id in liked, available = !song.isUnavailable,
                // Stored on this device, or only an online link it can download (G02); sent with the downloads right.
                downloaded = !song.mediaUri.isOnlineMediaUri(),
                artwork = song.artworkUri?.takeIf { it.isNotBlank() }?.let { RemoteArtworkRef("song", song.id.toString(), logicalHash(it, song.dateModifiedSec.toString())) },
                lookupIdentity = RemoteLookupIdentity(song.id.toString(), song.title, listOf(song.artist), song.album,
                    durationMs = song.durationMs.takeIf { it > 0 }), revision = revision)
        }
    }

    override suspend fun albums(cursor: String?, limit: Int): RemoteHostPage<RemoteAlbumDto> {
        val rows = albums.remotePage(cursorId(cursor), pageLimit(limit))
        return RemoteHostPage(rows.map(::albumDto), next(rows, limit) { it.id })
    }
    override suspend fun albumsByIds(ids: List<String>) = albums.remoteByIds(numericIds(ids)).map(::albumDto)
    private fun albumDto(row: AlbumWithCountsRow) = RemoteAlbumDto(row.id.toString(), title = row.name,
        albumArtist = row.artistName, artists = row.artistId?.let { listOf(RemoteArtistRef(it.toString(), row.artistName)) }.orEmpty(),
        year = row.year, songCount = row.trackCount,
        artwork = row.artworkUri?.let { RemoteArtworkRef("album", row.id.toString(), logicalHash(it)) },
        revision = revision)

    override suspend fun artists(cursor: String?, limit: Int): RemoteHostPage<RemoteArtistDto> {
        val rows = artists.remotePage(cursorId(cursor), pageLimit(limit))
        return RemoteHostPage(rows.map(::artistDto), next(rows, limit) { it.id })
    }
    override suspend fun artistsByIds(ids: List<String>) = artists.remoteByIds(numericIds(ids)).map(::artistDto)
    private fun artistDto(row: ArtistWithCountsRow) = RemoteArtistDto(row.id.toString(), name = row.name,
        albumCount = row.albumCount, songCount = row.trackCount,
        artwork = row.imageUri?.let { RemoteArtworkRef("artist", row.id.toString(), logicalHash(it)) },
        revision = revision)

    override suspend fun genres(cursor: String?, limit: Int): RemoteHostPage<RemoteGenreDto> {
        val rows = genres.remotePage(cursorId(cursor), pageLimit(limit))
        return RemoteHostPage(rows.map(::genreDto), next(rows, limit) { it.id })
    }
    override suspend fun genresByIds(ids: List<String>) = genres.remoteByIds(numericIds(ids)).map(::genreDto)
    private fun genreDto(row: GenreWithCountRow) = RemoteGenreDto(row.id.toString(), row.name, row.trackCount, revision = revision)

    private val folderCache = RemoteCatalogCache<List<RemoteFolderDto>>()

    private suspend fun folderCatalog(): List<RemoteFolderDto> = folderCache.get {
        val builder = folderResolver.tree.builder()
        var afterId = 0L
        do {
            val page = songs.remoteFolderSongs(afterId, 500)
            folderResolver.resolve(page).values.forEach(builder::add)
            page.lastOrNull()?.let { afterId = it.id }
        } while (page.size == 500)
        builder.build(revision)
    }

    override suspend fun folders(cursor: String?, limit: Int): RemoteHostPage<RemoteFolderDto> {
        pageLimit(limit)
        require(cursor == null || cursor.length == 64 && cursor.all { it in '0'..'9' || it in 'a'..'f' })
        val rows = folderCatalog().asSequence().filter { cursor == null || it.id > cursor }.take(limit).toList()
        return RemoteHostPage(rows, rows.lastOrNull()?.takeIf { rows.size == limit }?.id)
    }
    override suspend fun foldersByIds(ids: List<String>): List<RemoteFolderDto> {
        require(ids.size <= 500)
        val wanted = ids.toSet()
        return folderCatalog().filter { it.id in wanted }
    }

    override suspend fun playlists(cursor: String?, limit: Int): RemoteHostPage<RemotePlaylistDto> {
        pageLimit(limit)
        if (cursor?.startsWith("s:") == true) {
            val after = cursorId(cursor.removePrefix("s:"))
            val rows = smart.page(after, limit, revision)
            return RemoteHostPage(rows, rows.lastOrNull()?.takeIf { rows.size == limit }?.let { "s:${it.id.removePrefix("smart:")}" })
        }
        val rows = playlists.remotePage(cursorId(cursor?.removePrefix("n:")), limit)
        val normal = rows.map { playlistDto(it) }
        if (rows.size == limit) return RemoteHostPage(normal, "n:${rows.last().playlist.id}")
        val rest = limit - rows.size
        val intelligent = smart.page(0, rest, revision)
        return RemoteHostPage(normal + intelligent,
            intelligent.lastOrNull()?.takeIf { intelligent.size == rest }?.let { "s:${it.id.removePrefix("smart:")}" })
    }
    override suspend fun playlistsByIds(ids: List<String>): List<RemotePlaylistDto> {
        require(ids.size <= 500)
        val (intelligent, normal) = ids.partition(RemoteHostSmartPlaylists::isSmart)
        return playlists.remoteByIds(normal.map(::remoteId)).map { playlistDto(it) } + smart.byIds(intelligent, revision)
    }
    suspend fun playlistDto(row: RemoteHostPlaylistRow, forceRevision: Boolean = false): RemotePlaylistDto {
        val playlist = row.playlist
        val image = playlist.customArtworkUri ?: playlists.remoteItems(playlist.id, -1, 0, 1).firstOrNull()
            ?.let { songs.getById(it.songId)?.artworkUri }
        val version = playlistRevisions.revision(row, forceAdvance = forceRevision)
        return RemotePlaylistDto(playlist.id.toString(), name = playlist.name,
            artwork = image?.let { RemoteArtworkRef("playlist", playlist.id.toString(), logicalHash(it, version.toString())) },
            createdAtMs = playlist.createdAtSec * 1000, songCount = row.trackCount, durationMs = row.durationMs.coerceAtLeast(0),
            smart = playlist.isSmart, source = row.source, syncState = row.syncState, revision = version)
    }
    override suspend fun playlistItems(playlistId: String, cursor: String?, limit: Int): RemoteHostPage<RemotePlaylistItemDto> {
        if (RemoteHostSmartPlaylists.isSmart(playlistId)) return smart.items(playlistId, cursor, limit)
        val id = remoteId(playlistId)
        if (playlists.remoteByIds(listOf(id)).isEmpty()) throw RemoteServerException(RemoteErrorCode.NOT_FOUND)
        val parts = cursor?.split(':')
        require(parts == null || parts.size == 2)
        val position = parts?.get(0)?.toIntOrNull() ?: if (parts == null) -1 else errorCursor()
        val afterSong = parts?.get(1)?.toLongOrNull() ?: if (parts == null) 0 else errorCursor()
        val rows = playlists.remoteItems(id, position, afterSong, pageLimit(limit))
        return RemoteHostPage(rows.map { itemDto(it) },
            rows.lastOrNull()?.takeIf { rows.size == limit }?.let { "${it.position}:${it.songId}" })
    }
    fun itemDto(row: PlaylistSongEntity) = RemotePlaylistItemDto("${row.playlistId}-${row.songId}", row.songId.toString(), row.position)

    override suspend fun favorites(cursor: String?, limit: Int): RemoteHostPage<RemoteFavoriteDto> {
        pageLimit(limit)
        val rows = sequenceOf("song" to favorites.observeFavorites().first(),
            "album" to favorites.observeFavoriteAlbums().first(), "playlist" to favorites.observeFavoritePlaylists().first())
            .flatMap { (entity, ids) -> ids.asSequence().map { RemoteFavoriteDto(entity, it.toString(), true, revision) } }
            .filter { cursor == null || "${it.entity}:${it.id.padStart(20, '0')}" > cursor }
            .sortedBy { "${it.entity}:${it.id.padStart(20, '0')}" }.take(limit).toList()
        return RemoteHostPage(rows, rows.lastOrNull()?.takeIf { rows.size == limit }?.let { "${it.entity}:${it.id.padStart(20, '0')}" })
    }
    override suspend fun history(cursor: String?, limit: Int): RemoteHostPage<RemoteHistoryEntryDto> {
        val parts = cursor?.split(':')
        require(parts == null || parts.size == 2)
        val time = parts?.get(0)?.toLongOrNull() ?: if (parts == null) Long.MAX_VALUE else errorCursor()
        val id = parts?.get(1)?.toLongOrNull() ?: if (parts == null) Long.MAX_VALUE else errorCursor()
        val rows = history.remoteHistory(time, id, pageLimit(limit))
        return RemoteHostPage(rows.map { RemoteHistoryEntryDto(it.id.toString(), it.songId.toString(), it.playedAtSec * 1000, it.msPlayed, revision) },
            rows.lastOrNull()?.takeIf { rows.size == limit }?.let { "${it.playedAtSec}:${it.id}" })
    }
    override suspend fun stats(limit: Int): RemoteStatsDto {
        pageLimit(limit)
        return RemoteStatsDto(
            history.remoteRecentSongIds(limit).map(Long::toString),
            history.topSongs(limit).first().map { it.songId.toString() },
            history.topArtists(limit).first().associate { it.artistId.toString() to it.playCount.toLong() },
            history.remoteGenreCounts(limit).associate { it.genreId.toString() to it.playCount }, revision)
    }

    private fun numericIds(ids: List<String>): List<Long> { require(ids.size <= 500); return ids.map(::remoteId) }
    private fun cursorId(cursor: String?): Long = cursor?.toLongOrNull()?.takeIf { it >= 0 } ?: if (cursor == null) 0 else errorCursor()
    private fun errorCursor(): Nothing = throw IllegalArgumentException("Invalid cursor")
    private fun <T> next(rows: List<T>, limit: Int, id: (T) -> Long): String? =
        rows.lastOrNull()?.takeIf { rows.size == limit }?.let { id(it).toString() }
}
