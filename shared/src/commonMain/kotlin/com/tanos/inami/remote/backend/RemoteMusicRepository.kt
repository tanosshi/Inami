package com.tanos.inami.remote.backend

import androidx.paging.PagingSource
import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.PagingData
import androidx.paging.map
import com.tanos.inami.data.MusicRepository
import com.tanos.inami.data.SongLibraryFilter
import com.tanos.inami.data.SongPagingRequest
import com.tanos.inami.data.SongWithMatchedLyrics
import com.tanos.inami.model.Album
import com.tanos.inami.model.Artist
import com.tanos.inami.model.Genre
import com.tanos.inami.model.Song
import com.tanos.inami.model.SongListItem
import com.tanos.inami.model.SortOrder
import com.tanos.inami.remote.cache.RemoteSongCacheEntity
import com.tanos.inami.remote.cache.RemoteSongQuery
import com.tanos.inami.remote.protocol.RemoteAlbumDto
import com.tanos.inami.remote.protocol.RemoteEntityType
import com.tanos.inami.remote.protocol.RemoteLyricsKind
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map

/**
 * Remote device library read from its cache mirror (FOCUS §24, §38-40). Paging, sorting and search
 * run against the indexed cache; nothing is written to the local InamiDatabase. Removing files is a
 * host file action the Remote protocol does not offer, so recycle/delete report `false`.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class RemoteMusicRepository(private val context: RemoteBackendContext) : MusicRepository {
    private val deviceId get() = context.deviceId
    private val cache get() = context.cache
    private val dao get() = context.dao
    private val mapper = RemoteDomainMapper(context.deviceId)

    override fun observeSongs(sortOrder: SortOrder): Flow<List<Song>> =
        songs(RemoteSongQuery(sort = sortOrder), OBSERVE_LIMIT)

    override fun observeRecentlyAddedSongs(limit: Int): Flow<List<Song>> =
        songs(RemoteSongQuery(sort = SortOrder.DATE_ADDED_DESC), limit.coerceIn(1, OBSERVE_LIMIT))

    override fun observeSongs(songIds: List<Long>): Flow<List<Song>> {
        if (songIds.isEmpty()) return flowOf(emptyList())
        val parts = songIds.distinct().chunked(RemoteBackendContext.MAX_SQL_IDS)
            .map { dao.observeSongsByCacheIds(deviceId, it) }
        return combine(parts) { lists ->
            val byId = lists.asList().flatten().associateBy { it.cacheId }
            songIds.mapNotNull { id -> byId[id]?.let(mapper::song) }
        }.flowOn(Dispatchers.Default)
    }

    override fun pagedSongs(request: SongPagingRequest): Flow<PagingData<SongListItem>> =
        libraryVisible().flatMapLatest { allowed ->
            if (!allowed) flowOf(PagingData.empty()) else flow { emit(resolveQuery(request)) }.flatMapLatest { query ->
                Pager(PagingConfig(pageSize = PAGE_SIZE, enablePlaceholders = false, maxSize = PAGE_SIZE * 10)) {
                    cache.pagedSongs(deviceId, query)
                }.flow.map { page -> page.map { row -> mapper.songListItem(row) ?: placeholderItem(row) } }
            }
        }

    /** Reconnect steps repeat the same answer; only a real change may rebuild a Pager and lose scroll position. */
    internal fun libraryVisible(): Flow<Boolean> =
        combine(context.capabilities, context.transport.connectionState) { _, _ ->
            context.canShowShared { it.libraryBrowsing }
        }.distinctUntilChanged()

    internal suspend fun resolveQuery(request: SongPagingRequest): RemoteSongQuery =
        request.toRemoteSongQuery().copy(
            albumId = request.albumId?.let { context.remoteId(RemoteEntityType.ALBUM, it) ?: "" },
            artistId = request.artistId?.let { context.remoteId(RemoteEntityType.ARTIST, it) ?: "" },
            genreId = request.genreId?.let { context.remoteId(RemoteEntityType.GENRE, it) ?: "" },
            folderId = request.folderId?.let { context.remoteId(RemoteEntityType.FOLDER, it) ?: "" },
        )

    fun pagedFolders(parentCacheId: Long?): Flow<PagingData<RemoteFolder>> =
        libraryVisible().flatMapLatest { allowed ->
            if (!allowed) flowOf(PagingData.empty()) else flow {
                emit(parentCacheId?.let { context.remoteId(RemoteEntityType.FOLDER, it) ?: "" })
            }.flatMapLatest { parentId ->
                Pager(PagingConfig(pageSize = PAGE_SIZE, enablePlaceholders = false, maxSize = PAGE_SIZE * 10)) {
                    dao.pagedFolders(deviceId, parentId)
                }.flow.map { page -> page.map { row -> remoteFolder(row) } }
            }
        }

    fun observeFolder(cacheId: Long): Flow<RemoteFolder?> =
        libraryVisible().flatMapLatest { allowed ->
            if (!allowed) flowOf(null) else dao.observeFolder(deviceId, cacheId).map { it?.let(::remoteFolder) }
        }

    private fun remoteFolder(row: com.tanos.inami.remote.cache.RemoteFolderCacheRow): RemoteFolder {
        val dto = runCatching {
            com.tanos.inami.remote.protocol.RemoteProtocol.json.decodeFromString<com.tanos.inami.remote.protocol.RemoteFolderDto>(row.folder.payload)
        }.getOrNull()
        return RemoteFolder(row.folder.cacheId, dto?.name, row.parentCacheId, row.folder.songCount, row.childCount)
    }

    /** Only an explicit Play/Shuffle action materializes a queue. Read one extra row to reject overflow. */
    suspend fun queueSongs(request: SongPagingRequest): List<Song> {
        context.requireWritable { it.libraryBrowsing && it.playback && it.queueEditing }
        val songs = collectionSongs(request)
        context.requireWritable { it.libraryBrowsing && it.playback && it.queueEditing }
        return songs
    }

    suspend fun collectionSongs(request: SongPagingRequest): List<Song> {
        if (!context.canShowShared { it.libraryBrowsing }) throw RemoteBackendException(context.deniedCode())
        val source = cache.pagedSongs(deviceId, resolveQuery(request))
        try {
            val result = source.load(PagingSource.LoadParams.Refresh(null, MAX_QUEUE_SONGS + 1, false))
            if (!context.canShowShared { it.libraryBrowsing }) throw RemoteBackendException(context.deniedCode())
            if (source.invalid) throw RemoteBackendException(com.tanos.inami.remote.protocol.RemoteErrorCode.CONFLICT)
            return when (result) {
                is PagingSource.LoadResult.Page -> {
                    require(result.data.size <= MAX_QUEUE_SONGS && result.nextKey == null) {
                        "Choose up to 10,000 songs to play."
                    }
                    result.data.map { mapper.song(it) ?: error("A song needs to sync again.") }
                }
                is PagingSource.LoadResult.Error -> throw result.throwable
                is PagingSource.LoadResult.Invalid -> throw RemoteBackendException(com.tanos.inami.remote.protocol.RemoteErrorCode.CONFLICT)
            }
        } finally {
            source.invalidate()
        }
    }

    override fun observeAlbums(sortOrder: SortOrder): Flow<List<Album>> =
        albums().map { rows -> rows.sortedWith(albumOrder(sortOrder)).map { it.second } }

    override fun observeRecentlyAddedAlbums(limit: Int): Flow<List<Album>> =
        albums().map { rows ->
            rows.sortedByDescending { it.first.dateAddedMs ?: 0L }.take(limit.coerceAtLeast(0)).map { it.second }
        }

    override fun observeArtists(sortOrder: SortOrder): Flow<List<Artist>> =
        artists().map { artists ->
            when (sortOrder) {
                SortOrder.TITLE_DESC, SortOrder.ARTIST_DESC -> artists.sortedByDescending { it.name.lowercase() }
                else -> artists.sortedBy { it.name.lowercase() }
            }
        }

    override fun observeArtists(artistIds: List<Long>): Flow<List<Artist>> =
        artists().map { artists ->
            val byId = artists.associateBy { it.id }
            artistIds.mapNotNull(byId::get)
        }

    override fun observeMostPopulatedArtists(limit: Int): Flow<List<Artist>> =
        artists().map { artists -> artists.sortedByDescending { it.trackCount }.take(limit.coerceAtLeast(0)) }

    override fun observeGenres(): Flow<List<Genre>> =
        cache.observeCollection(deviceId, RemoteEntityType.GENRE)
            .map { rows -> rows.mapNotNull(mapper::genre).sortedBy { it.name.lowercase() } }
            .flowOn(Dispatchers.Default)

    override fun observeSong(songId: Long): Flow<Song?> = observeSongs(listOf(songId)).map { it.firstOrNull() }

    override fun observeAlbumTracks(albumId: Long): Flow<List<Song>> =
        tracks(RemoteEntityType.ALBUM, albumId) { RemoteSongQuery(sort = SortOrder.TRACK_NUMBER_ASC, albumId = it) }

    override fun observeArtistTracks(artistId: Long): Flow<List<Song>> =
        tracks(RemoteEntityType.ARTIST, artistId) { RemoteSongQuery(sort = SortOrder.ALBUM_ASC, artistId = it) }

    override fun observeGenreTracks(genreId: Long): Flow<List<Song>> =
        tracks(RemoteEntityType.GENRE, genreId) { RemoteSongQuery(sort = SortOrder.TITLE_ASC, genreId = it) }

    override fun search(query: String): Flow<List<Song>> {
        val text = query.trim()
        if (text.isEmpty()) return flowOf(emptyList())
        return songs(RemoteSongQuery(search = text), SEARCH_LIMIT)
    }

    /** Searches only lyrics this device already cached; the host library is not scanned. */
    override suspend fun searchByLyrics(query: String): List<SongWithMatchedLyrics> {
        val text = query.trim()
        if (text.length < MIN_LYRICS_QUERY) return emptyList()
        val pattern = "%" + text.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%"
        val matches = dao.searchLyrics(deviceId, pattern, LYRICS_SEARCH_LIMIT).mapNotNull { row ->
            val dto = RemoteDomainMapper.lyricsDto(row.payload) ?: return@mapNotNull null
            val lines = when (dto.kind) {
                RemoteLyricsKind.PLAIN -> dto.text?.lines() ?: dto.lines.map { it.text }
                RemoteLyricsKind.SYNCED -> dto.lines.map { it.text }
                RemoteLyricsKind.NONE -> emptyList()
            }.filter { it.contains(text, ignoreCase = true) }
            if (lines.isEmpty()) null else row.songId to lines
        }
        if (matches.isEmpty()) return emptyList()
        val songs = matches.map { it.first }.chunked(RemoteBackendContext.MAX_SQL_IDS)
            .flatMap { dao.songsByRemoteIds(deviceId, it) }
            .associateBy { it.remoteId }
        return matches.mapNotNull { (songId, lines) ->
            songs[songId]?.let(mapper::song)?.let { SongWithMatchedLyrics(it, lines) }
        }
    }

    override suspend fun getSong(songId: Long): Song? = getSongs(listOf(songId)).firstOrNull()

    override suspend fun getSongs(songIds: List<Long>): List<Song> {
        val byId = songIds.distinct().chunked(RemoteBackendContext.MAX_SQL_IDS)
            .flatMap { dao.songsByCacheIds(deviceId, it) }
            .associateBy { it.cacheId }
        return songIds.mapNotNull { id -> byId[id]?.let(mapper::song) }
    }

    override suspend fun recycleSongs(songIds: List<Long>): Boolean = false

    override suspend fun deleteSongsFromDevice(songIds: List<Long>): Boolean = false

    private fun songs(query: RemoteSongQuery, limit: Int): Flow<List<Song>> =
        cache.observeSongs(deviceId, query, limit)
            .map { rows -> rows.mapNotNull(mapper::song) }
            .flowOn(Dispatchers.Default)

    private fun tracks(entity: RemoteEntityType, cacheId: Long, query: (String) -> RemoteSongQuery): Flow<List<Song>> =
        context.remoteIdFlow(entity, cacheId).flatMapLatest { remoteId ->
            if (remoteId == null) flowOf(emptyList()) else songs(query(remoteId), OBSERVE_LIMIT)
        }

    private fun albums(): Flow<List<Pair<RemoteAlbumDto, Album>>> =
        combine(
            cache.observeCollection(deviceId, RemoteEntityType.ALBUM),
            cache.observeCollection(deviceId, RemoteEntityType.ARTIST),
        ) { albums, artists ->
            val artistIds = artists.associate { it.remoteId to it.cacheId }
            albums.mapNotNull { row -> mapper.albumDto(row)?.let { it to mapper.album(row.cacheId, it, artistIds) } }
        }.flowOn(Dispatchers.Default)

    private fun artists(): Flow<List<Artist>> =
        cache.observeCollection(deviceId, RemoteEntityType.ARTIST)
            .map { rows -> rows.mapNotNull(mapper::artist) }
            .flowOn(Dispatchers.Default)

    private fun albumOrder(sortOrder: SortOrder): Comparator<Pair<RemoteAlbumDto, Album>> = when (sortOrder) {
        SortOrder.TITLE_DESC, SortOrder.ALBUM_DESC -> compareByDescending { it.second.name.lowercase() }
        SortOrder.ARTIST_ASC -> compareBy({ it.second.artistName.lowercase() }, { it.second.name.lowercase() })
        SortOrder.ARTIST_DESC -> compareByDescending<Pair<RemoteAlbumDto, Album>> { it.second.artistName.lowercase() }
            .thenBy { it.second.name.lowercase() }
        SortOrder.YEAR_ASC -> compareBy({ it.second.year ?: 0 }, { it.second.name.lowercase() })
        SortOrder.YEAR_DESC -> compareByDescending<Pair<RemoteAlbumDto, Album>> { it.second.year ?: 0 }
            .thenBy { it.second.name.lowercase() }
        SortOrder.DATE_ADDED_DESC -> compareByDescending { it.first.dateAddedMs ?: 0L }
        SortOrder.DATE_ADDED_ASC -> compareBy { it.first.dateAddedMs ?: 0L }
        else -> compareBy { it.second.name.lowercase() }
    }

    /** A row whose payload no longer decodes still keeps its paging slot; the next sync replaces it. */
    private fun placeholderItem(row: RemoteSongCacheEntity) = SongListItem(
        id = row.cacheId,
        title = RemoteDomainMapper.UNKNOWN_TITLE,
        artist = RemoteDomainMapper.UNKNOWN_ARTIST,
        album = "",
        durationMs = row.durationMs,
        artworkUri = null,
    )

    companion object {
        /** Bound for full-list flows; large libraries use [pagedSongs] (FOCUS §89). */
        const val OBSERVE_LIMIT = 2_000
        const val MAX_QUEUE_SONGS = 10_000
        const val SEARCH_LIMIT = 200
        private const val PAGE_SIZE = 60
        private const val MIN_LYRICS_QUERY = 2
        private const val LYRICS_SEARCH_LIMIT = 50
    }
}

/**
 * Maps the shared paging request onto the cache query with the local library's semantics: quick
 * filters combine with AND or OR ([SongPagingRequest.matchAllFilters]) and the minimal mode hides the
 * unknown artist. Favourites come from the host-owned favourites mirror, not local favourite IDs;
 * duplicates are songs sharing title, artist and album, and "today" starts at the same day boundary
 * as the local query.
 */
internal fun SongPagingRequest.toRemoteSongQuery(): RemoteSongQuery {
    val startOfTodaySec = nowEpochSeconds - nowEpochSeconds.mod(SECONDS_PER_DAY)
    val today = SongLibraryFilter.ADDED_TODAY in filters
    val week = SongLibraryFilter.ADDED_THIS_WEEK in filters
    // Both "added" filters collapse into one bound: the narrower under AND, the wider under OR.
    val addedSinceSec = when {
        today && (matchAllFilters || !week) -> startOfTodaySec
        week -> startOfTodaySec - 6 * SECONDS_PER_DAY
        else -> null
    }
    return RemoteSongQuery(
        sort = sortOrder,
        search = query,
        favoritesOnly = SongLibraryFilter.LIKED in filters,
        downloadedOnly = SongLibraryFilter.DOWNLOADED in filters,
        neverPlayedOnly = SongLibraryFilter.NEVER_PLAYED in filters,
        duplicatesOnly = SongLibraryFilter.DUPLICATES in filters,
        addedSinceMs = addedSinceSec?.times(1_000),
        matchAnyFilter = !matchAllFilters,
        excludeUnknownArtist = excludeUnknownArtist,
        shuffleSeed = shuffleSeed,
    )
}

private const val SECONDS_PER_DAY = 86_400L
