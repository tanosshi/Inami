package com.tanos.inami.remote.android

import androidx.room.InvalidationTracker
import com.tanos.inami.data.FavoritesRepository
import com.tanos.inami.database.*
import com.tanos.inami.remote.host.*
import com.tanos.inami.remote.protocol.*
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.withLock

/** Host-only database adapter. All catalog pages are keyset queries with at most 500 rows. */
@Singleton
class AndroidRemoteLibrarySource @Inject constructor(
    private val database: InamiDatabase,
    private val songs: SongDao,
    private val albums: AlbumDao,
    private val artists: ArtistDao,
    private val genres: GenreDao,
    private val playlists: PlaylistDao,
    private val history: PlayStatsDao,
    private val favorites: FavoritesRepository,
    private val playlistRevisions: AndroidPlaylistRevisions,
    private val smart: AndroidRemoteSmartPlaylists,
    private val folderResolver: AndroidRemoteFolderResolver,
) : RemoteHostLibrarySource {
    private val clock = AtomicLong(System.currentTimeMillis())
    val revision: Long get() = clock.get()

    override val changes: Flow<RemoteHostChange> = merge(
        roomChanges(),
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
            val observer = object : InvalidationTracker.Observer("songs", "albums", "artists", "genres",
                "song_genres", "playlists", "playlist_songs", "play_events", "metadata_cache", "smart_playlists", "cross_sync_playlist_links", "playlist_import_logs") {
                override fun onInvalidated(tables: Set<String>) {
                    if ("songs" in tables) invalidateFolders()
                    synchronized(pending) { pending.addAll(tables) }
                    signal.trySend(Unit)
                }
            }
            database.invalidationTracker.addObserver(observer)
            try {
                var historyState = history.remoteEventState()
                for (ignored in signal) {
                    val tables = synchronized(pending) { pending.toSet().also { pending.clear() } }
                    clock.incrementAndGet()
                    if ("songs" in tables || "song_genres" in tables) {
                        emit(RemoteHostChange.Invalidated(RemoteEntityType.SONG))
                        emit(RemoteHostChange.Invalidated(RemoteEntityType.FOLDER))
                    }
                    if ("albums" in tables || "songs" in tables) emit(RemoteHostChange.Invalidated(RemoteEntityType.ALBUM))
                    if ("artists" in tables || "songs" in tables || "metadata_cache" in tables) emit(RemoteHostChange.Invalidated(RemoteEntityType.ARTIST))
                    if ("genres" in tables || "song_genres" in tables || "songs" in tables) emit(RemoteHostChange.Invalidated(RemoteEntityType.GENRE))
                    if (tables.any { it in setOf("playlists", "playlist_songs", "songs", "smart_playlists", "cross_sync_playlist_links", "playlist_import_logs", "play_events", "metadata_cache", "song_genres") })
                        emit(RemoteHostChange.Invalidated(RemoteEntityType.PLAYLIST))
                    if ("play_events" in tables) {
                        val now = history.remoteEventState()
                        val added = history.remoteEventsAfter(historyState.maxId, 501)
                        // Normal playback updates only its affected songs. Deletes or bulk imports
                        // have no changed-ID journal, so safely invalidate that catalog once.
                        if (added.size > 500 || now.eventCount != historyState.eventCount + added.size) {
                            emit(RemoteHostChange.Invalidated(RemoteEntityType.SONG))
                        } else if (added.isNotEmpty()) {
                            emit(RemoteHostChange.Upserted(RemoteEntityType.SONG, added.map { it.songId.toString() }.toSet()))
                        }
                        historyState = now
                        emit(RemoteHostChange.Invalidated(RemoteEntityType.HISTORY))
                        emit(RemoteHostChange.Invalidated(RemoteEntityType.STATS))
                    }
                    if ("metadata_cache" in tables) {
                        emit(RemoteHostChange.Invalidated(RemoteEntityType.LYRICS))
                        emit(RemoteHostChange.Invalidated(RemoteEntityType.ARTWORK))
                    }
                }
            } finally { database.invalidationTracker.removeObserver(observer); signal.close(); invalidateFolders() }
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

    private val folderLock = kotlinx.coroutines.sync.Mutex()
    private val folderGeneration = AtomicLong()
    @Volatile private var folderSnapshot: Pair<Long, List<RemoteFolderDto>>? = null

    private fun invalidateFolders() {
        folderGeneration.incrementAndGet()
        folderSnapshot = null
    }

    private suspend fun folderCatalog(): List<RemoteFolderDto> = folderLock.withLock {
        val generation = folderGeneration.get()
        folderSnapshot?.takeIf { it.first == generation }?.let { return@withLock it.second }
        val builder = folderResolver.tree.builder()
        var afterId = 0L
        do {
            val page = songs.remoteFolderSongs(afterId, 500)
            folderResolver.resolve(page).values.forEach(builder::add)
            page.lastOrNull()?.let { afterId = it.id }
        } while (page.size == 500)
        if (generation != folderGeneration.get())
            throw com.tanos.inami.remote.server.RemoteServerException(RemoteErrorCode.CONFLICT)
        builder.build(revision).also { folderSnapshot = generation to it }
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
        val (intelligent, normal) = ids.partition(AndroidRemoteSmartPlaylists::isSmart)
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
        if (AndroidRemoteSmartPlaylists.isSmart(playlistId)) return smart.items(playlistId, cursor, limit)
        val id = remoteId(playlistId)
        if (playlists.remoteByIds(listOf(id)).isEmpty()) throw com.tanos.inami.remote.server.RemoteServerException(RemoteErrorCode.NOT_FOUND)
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
