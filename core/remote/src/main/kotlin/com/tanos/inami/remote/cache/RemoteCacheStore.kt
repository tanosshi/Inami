package com.tanos.inami.remote.cache

import androidx.paging.PagingSource
import androidx.room.RoomRawQuery
import com.tanos.inami.model.ReleaseYears
import com.tanos.inami.model.SortOrder
import com.tanos.inami.model.excludeUnknownArtistSql
import com.tanos.inami.remote.protocol.*
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.encodeToString

data class RemoteSongQuery(
    val sort: SortOrder = SortOrder.TITLE_ASC,
    val search: String? = null,
    val albumId: String? = null,
    val artistId: String? = null,
    val genreId: String? = null,
    val folderId: String? = null,
    val favoritesOnly: Boolean = false,
    val downloadedOnly: Boolean = false,
    val neverPlayedOnly: Boolean = false,
    /** Songs sharing title, artist and album with another cached song (local "Duplicates" filter). */
    val duplicatesOnly: Boolean = false,
    val addedSinceMs: Long? = null,
    /** Combine favourites/downloaded/never-played/added-since with OR instead of AND, like the local library. */
    val matchAnyFilter: Boolean = false,
    /** Hide songs whose artist is the local "<unknown>" placeholder; redacted (null) artists stay visible. */
    val excludeUnknownArtist: Boolean = false,
    val shuffleSeed: Long = 1,
    val releaseYears: ReleaseYears = ReleaseYears(),
)

data class RemoteSongYearRow(val year: Int, val songs: Int)

interface RemoteCacheStore {
    val dao: RemoteCacheDao
    suspend fun putSongs(deviceId: String, songs: List<RemoteSongDto>)
    suspend fun putAlbums(deviceId: String, rows: List<RemoteAlbumDto>)
    suspend fun putArtists(deviceId: String, rows: List<RemoteArtistDto>)
    suspend fun putGenres(deviceId: String, rows: List<RemoteGenreDto>)
    suspend fun putFolders(deviceId: String, rows: List<RemoteFolderDto>)
    suspend fun putPlaylists(deviceId: String, rows: List<RemotePlaylistDto>)
    suspend fun putPlaylistItems(deviceId: String, playlistId: String, rows: List<RemotePlaylistItemDto>)
    /** Stores an authoritative playlist and its complete item list together, so revision and content never diverge. */
    suspend fun replacePlaylist(deviceId: String, playlist: RemotePlaylistDto, items: List<RemotePlaylistItemDto>)
    suspend fun putFavorites(deviceId: String, rows: List<RemoteFavoriteDto>)
    suspend fun putHistory(deviceId: String, rows: List<RemoteHistoryEntryDto>)
    suspend fun putStats(deviceId: String, value: RemoteStatsDto)
    suspend fun putLyrics(deviceId: String, value: RemoteLyricsDto)
    fun pagedSongs(deviceId: String, query: RemoteSongQuery = RemoteSongQuery()): PagingSource<Int, RemoteSongCacheEntity>
    fun observeSongs(deviceId: String, query: RemoteSongQuery = RemoteSongQuery(), limit: Int = 500): Flow<List<RemoteSongCacheEntity>>
    suspend fun search(deviceId: String, query: String, limit: Int = 100): List<RemoteSongCacheEntity>
    fun observeCollection(deviceId: String, entity: RemoteEntityType, limit: Int = 10_000): Flow<List<RemoteCachedRow>>
    /** Albums or artists in [order], sorted by SQL on indexed columns; payloads are decoded only for display. */
    fun observeOrdered(deviceId: String, entity: RemoteEntityType, order: RemoteCatalogOrder, limit: Int = MAX_ORDERED): Flow<List<RemoteCachedRow>>
    suspend fun row(deviceId: String, entity: RemoteEntityType, remoteId: String): RemoteCachedRow?
    suspend fun rowByCacheId(deviceId: String, entity: RemoteEntityType, cacheId: Long): RemoteCachedRow?
    /** Returns artwork file names for platform cleanup; never touches host or local library files. */
    suspend fun clearDevice(deviceId: String): List<String>
}

class RoomRemoteCacheStore(override val dao: RemoteCacheDao) : RemoteCacheStore {
    override suspend fun putSongs(deviceId: String, songs: List<RemoteSongDto>) {
        require(deviceId.isNotBlank())
        val rows = songs.map { song ->
            // Without shared metadata the lookup identity still names the song, so it sorts and searches.
            val lookup = song.lookupIdentity
            val title = song.title ?: lookup?.lookupTitle
            val artists = song.artists.mapNotNull { it.name }.ifEmpty { lookup?.lookupArtists.orEmpty() }
            RemoteSongCacheEntity(remoteDeviceId = deviceId, remoteId = song.id, revision = song.revision,
                payload = RemoteProtocol.json.encodeToString(song),
                title = title?.lowercase(), artist = artists.joinToString(" / ").lowercase().takeIf { it.isNotEmpty() },
                album = (song.album?.title ?: lookup?.lookupAlbum)?.lowercase(), albumId = song.album?.id, folderId = song.folderId,
                matchKey = RemoteMatchKey.of(title, artists.firstOrNull()),
                lookupDurationMs = lookup?.durationMs ?: song.durationMs.takeIf { it > 0 },
                year = song.year, durationMs = song.durationMs, trackNumber = song.trackNumber, discNumber = song.discNumber,
                dateAddedMs = song.dateAddedMs, playCount = song.playCount, lastPlayedMs = song.lastPlayedMs,
                favourite = song.favourite, downloaded = song.downloaded, available = song.available)
        }
        val relations = songs.flatMap { song ->
            song.artists.map { RemoteSongRelation(deviceId, song.id, "artist", it.id) } +
                song.genres.map { RemoteSongRelation(deviceId, song.id, "genre", it.id) }
        }.distinct()
        dao.putSongs(rows, relations)
    }
    override suspend fun putAlbums(deviceId: String, rows: List<RemoteAlbumDto>) {
        dao.putAlbums(rows.map { RemoteAlbumCacheEntity(remoteDeviceId = deviceId, remoteId = it.id,
            name = it.title?.lowercase(), revision = it.revision, payload = RemoteProtocol.json.encodeToString(it),
            artistName = (it.albumArtist ?: it.artists.firstOrNull()?.name)?.lowercase(), year = it.year, dateAddedMs = it.dateAddedMs) })
    }
    override suspend fun putArtists(deviceId: String, rows: List<RemoteArtistDto>) {
        dao.putArtists(rows.map { RemoteArtistCacheEntity(remoteDeviceId = deviceId, remoteId = it.id,
            name = it.name?.lowercase(), revision = it.revision, payload = RemoteProtocol.json.encodeToString(it),
            songCount = it.songCount) })
    }
    override suspend fun putGenres(deviceId: String, rows: List<RemoteGenreDto>) {
        dao.putGenres(rows.map { RemoteGenreCacheEntity(remoteDeviceId = deviceId, remoteId = it.id,
            name = it.name?.lowercase(), revision = it.revision, payload = RemoteProtocol.json.encodeToString(it)) })
    }
    override suspend fun putFolders(deviceId: String, rows: List<RemoteFolderDto>) {
        dao.putFolders(rows.map { RemoteFolderCacheEntity(remoteDeviceId = deviceId, remoteId = it.id,
            name = it.name?.lowercase(), revision = it.revision, payload = RemoteProtocol.json.encodeToString(it),
            parentId = it.parentId, songCount = it.songCount) })
    }
    override suspend fun putPlaylists(deviceId: String, rows: List<RemotePlaylistDto>) {
        dao.putPlaylists(rows.map { playlistEntity(deviceId, it) })
    }

    override suspend fun putPlaylistItems(deviceId: String, playlistId: String, rows: List<RemotePlaylistItemDto>) {
        dao.putPlaylistItems(rows.map { RemotePlaylistItemCacheEntity(deviceId, playlistId, it.itemId, it.songId, it.position) })
    }
    override suspend fun replacePlaylist(deviceId: String, playlist: RemotePlaylistDto, items: List<RemotePlaylistItemDto>) {
        dao.replacePlaylist(playlistEntity(deviceId, playlist),
            items.map { RemotePlaylistItemCacheEntity(deviceId, playlist.id, it.itemId, it.songId, it.position) })
    }
    private fun playlistEntity(deviceId: String, playlist: RemotePlaylistDto) = RemotePlaylistCacheEntity(
        remoteDeviceId = deviceId, remoteId = playlist.id, name = playlist.name?.lowercase(), revision = playlist.revision,
        payload = RemoteProtocol.json.encodeToString(playlist))
    override suspend fun putFavorites(deviceId: String, rows: List<RemoteFavoriteDto>) {
        dao.putFavorites(rows.map { RemoteFavoriteCacheEntity(deviceId, it.entity, it.id, it.favorite, it.revision) })
    }
    override suspend fun putHistory(deviceId: String, rows: List<RemoteHistoryEntryDto>) {
        dao.putHistory(rows.map { RemoteHistoryCacheEntity(deviceId, it.id, it.songId, it.playedAtMs,
            it.revision, RemoteProtocol.json.encodeToString(it)) })
    }
    override suspend fun putStats(deviceId: String, value: RemoteStatsDto) {
        dao.putStats(RemoteStatsCacheEntity(deviceId, value.revision, RemoteProtocol.json.encodeToString(value)))
    }
    override suspend fun putLyrics(deviceId: String, value: RemoteLyricsDto) {
        dao.putLyrics(RemoteLyricsCacheEntity(deviceId, value.songId, value.revision, RemoteProtocol.json.encodeToString(value)))
    }

    override fun pagedSongs(deviceId: String, query: RemoteSongQuery): PagingSource<Int, RemoteSongCacheEntity> =
        dao.pagedSongs(songQuery(deviceId, query))
    override fun observeSongs(deviceId: String, query: RemoteSongQuery, limit: Int): Flow<List<RemoteSongCacheEntity>> =
        dao.observeSongs(songQuery(deviceId, query, limit))
    override suspend fun search(deviceId: String, query: String, limit: Int): List<RemoteSongCacheEntity> =
        dao.querySongs(songQuery(deviceId, RemoteSongQuery(search = query), limit))
    override fun observeOrdered(deviceId: String, entity: RemoteEntityType, order: RemoteCatalogOrder, limit: Int): Flow<List<RemoteCachedRow>> {
        require(limit in 1..MAX_ORDERED)
        require(entity == RemoteEntityType.ALBUM && order.albums || entity == RemoteEntityType.ARTIST && order.artists ||
            entity == RemoteEntityType.GENRE && order == RemoteCatalogOrder.NAME_ASC) { "$order does not apply to $entity" }
        return dao.observeRows(sql("SELECT cacheId, remoteId, payload FROM ${table(entity)} WHERE remoteDeviceId = ? " +
            "ORDER BY ${order.sql}, cacheId LIMIT ?", listOf(deviceId, limit.toLong())))
    }

    override fun observeCollection(deviceId: String, entity: RemoteEntityType, limit: Int): Flow<List<RemoteCachedRow>> {
        require(limit in 1..10_000)
        return dao.observeRows(sql("SELECT cacheId, remoteId, payload FROM ${table(entity)} WHERE remoteDeviceId = ? ORDER BY ${if (entity == RemoteEntityType.SONG) "title" else "name"}, cacheId LIMIT ?",
            listOf(deviceId, limit.toLong())))
    }
    override suspend fun row(deviceId: String, entity: RemoteEntityType, remoteId: String): RemoteCachedRow? =
        dao.queryRows(sql("SELECT cacheId, remoteId, payload FROM ${table(entity)} WHERE remoteDeviceId = ? AND remoteId = ?",
            listOf(deviceId, remoteId))).singleOrNull()
    override suspend fun rowByCacheId(deviceId: String, entity: RemoteEntityType, cacheId: Long): RemoteCachedRow? =
        dao.queryRows(sql("SELECT cacheId, remoteId, payload FROM ${table(entity)} WHERE remoteDeviceId = ? AND cacheId = ?",
            listOf(deviceId, cacheId))).singleOrNull()
    override suspend fun clearDevice(deviceId: String): List<String> {
        val files = dao.artwork(deviceId).map { it.file }
        dao.clearDevice(deviceId)
        return files
    }

    private fun table(entity: RemoteEntityType): String = when (entity) {
        RemoteEntityType.SONG -> "remote_songs"
        RemoteEntityType.ALBUM -> "remote_albums"
        RemoteEntityType.ARTIST -> "remote_artists"
        RemoteEntityType.GENRE -> "remote_genres"
        RemoteEntityType.FOLDER -> "remote_folders"
        RemoteEntityType.PLAYLIST -> "remote_playlists"
        else -> error("Entity has no domain row ID")
    }

    internal fun songQuery(deviceId: String, query: RemoteSongQuery, limit: Int? = null): RoomRawQuery {
        require(deviceId.isNotBlank())
        require(limit == null || limit in 1..10_000)
        val args = mutableListOf<Any>(deviceId)
        val filters = mutableListOf("s.remoteDeviceId = ?")
        fun filter(condition: String, value: Any) { filters += condition; args += value }
        query.search?.takeIf { it.isNotBlank() }?.let {
            val pattern = "%" + it.lowercase().replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%"
            filters += "(s.title LIKE ? ESCAPE '\\' OR s.artist LIKE ? ESCAPE '\\' OR s.album LIKE ? ESCAPE '\\')"
            args.addAll(listOf(pattern, pattern, pattern))
        }
        query.albumId?.let { filter("s.albumId = ?", it) }
        query.folderId?.let { filter("s.folderId = ?", it) }
        query.artistId?.let { filter("EXISTS (SELECT 1 FROM remote_song_relations r WHERE r.remoteDeviceId=s.remoteDeviceId AND r.songId=s.remoteId AND r.kind='artist' AND r.targetId=?)", it) }
        query.genreId?.let { filter("EXISTS (SELECT 1 FROM remote_song_relations r WHERE r.remoteDeviceId=s.remoteDeviceId AND r.songId=s.remoteId AND r.kind='genre' AND r.targetId=?)", it) }
        // Library quick filters combine with AND, or with OR when matchAnyFilter is set (local semantics).
        val quickFilters = mutableListOf<String>()
        if (query.favoritesOnly) quickFilters += "COALESCE((SELECT favorite FROM remote_favorites f WHERE f.remoteDeviceId=s.remoteDeviceId AND f.entity='song' AND f.remoteId=s.remoteId), s.favourite, 0) = 1"
        if (query.downloadedOnly) quickFilters += "s.downloaded = 1"
        if (query.neverPlayedOnly) quickFilters += "s.playCount = 0"
        // Index columns are lower-cased already; redacted (null) metadata never counts as a duplicate.
        if (query.duplicatesOnly) quickFilters += "EXISTS (SELECT 1 FROM remote_songs d WHERE d.remoteDeviceId = s.remoteDeviceId AND d.cacheId <> s.cacheId AND TRIM(d.title) = TRIM(s.title) AND TRIM(d.artist) = TRIM(s.artist) AND TRIM(d.album) = TRIM(s.album))"
        query.addedSinceMs?.let { quickFilters += "s.dateAddedMs >= ?"; args += it }
        if (quickFilters.isNotEmpty()) filters += quickFilters.joinToString(if (query.matchAnyFilter) " OR " else " AND ", "(", ")")
        if (query.excludeUnknownArtist) filters += "(s.artist IS NULL OR ${excludeUnknownArtistSql("s.artist")})"
        query.releaseYears.sql("s.year")?.let { filters += it }
        val order = when (query.sort) {
            SortOrder.TITLE_ASC -> "s.title ASC"
            SortOrder.TITLE_DESC -> "s.title DESC"
            SortOrder.ARTIST_ASC -> "s.artist ASC"
            SortOrder.ARTIST_DESC -> "s.artist DESC"
            SortOrder.ALBUM_ASC -> "s.album ASC"
            SortOrder.ALBUM_DESC -> "s.album DESC"
            SortOrder.DATE_ADDED_ASC -> "s.dateAddedMs ASC"
            SortOrder.DATE_ADDED_DESC -> "s.dateAddedMs DESC"
            SortOrder.YEAR_ASC -> "(COALESCE(s.year, 0) <= 0) ASC, s.year ASC"
            SortOrder.YEAR_DESC -> "s.year DESC"
            SortOrder.DURATION_ASC -> "s.durationMs ASC"
            SortOrder.DURATION_DESC -> "s.durationMs DESC"
            SortOrder.TRACK_NUMBER_ASC -> "s.discNumber ASC, s.trackNumber ASC"
            SortOrder.TRACK_NUMBER_DESC -> "s.discNumber DESC, s.trackNumber DESC"
            SortOrder.PLAY_COUNT_ASC -> "s.playCount ASC"
            SortOrder.PLAY_COUNT_DESC -> "s.playCount DESC"
            SortOrder.LAST_PLAYED_ASC -> "s.lastPlayedMs ASC"
            SortOrder.LAST_PLAYED_DESC -> "s.lastPlayedMs DESC"
            // File size is deliberately absent from the wire; these options retain stable ID order.
            SortOrder.FILE_SIZE_ASC -> "s.cacheId ASC"
            SortOrder.FILE_SIZE_DESC -> "s.cacheId DESC"
            // Another device's listening history never reaches this cache; its play counts are the closest signal.
            SortOrder.USUALLY_PLAYED_NOW -> "s.playCount DESC, s.lastPlayedMs DESC"
            SortOrder.SKIP_RATE_ASC -> "s.cacheId ASC"
            SortOrder.SKIP_RATE_DESC -> "s.cacheId DESC"
            SortOrder.SHUFFLED -> {
                args += (query.shuffleSeed and 0x7fffffff)
                "((s.cacheId * 1103515245 + ?) % 2147483647)"
            }
        }
        val tail = if (limit != null) { args += limit.toLong(); " LIMIT ?" } else ""
        return sql("SELECT s.* FROM remote_songs s WHERE ${filters.joinToString(" AND ")} ORDER BY $order, s.cacheId ASC$tail", args)
    }

    private fun sql(query: String, args: List<Any>): RoomRawQuery = RoomRawQuery(query) { statement ->
        args.forEachIndexed { index, value ->
            when (value) {
                is String -> statement.bindText(index + 1, value)
                is Long -> statement.bindLong(index + 1, value)
                else -> error("Unsupported cache bind type")
            }
        }
    }
}

/** Case, accent-free and punctuation-free "title|artist", so "Don't Stop (Remastered)" matches "dont stop". */
object RemoteMatchKey {
    fun of(title: String?, artist: String?): String? {
        val t = normalize(title) ?: return null
        return t + "|" + (normalize(artist) ?: "")
    }

    fun normalize(value: String?): String? {
        val text = value?.lowercase()?.replace(BRACKETS, " ") ?: return null
        val folded = buildString(text.length) {
            for (c in text) when {
                c.isLetterOrDigit() -> append(FOLD[c] ?: c)
                c == '\'' || c == '\u2019' -> Unit
                else -> append(' ')
            }
        }
        return folded.trim().replace(SPACES, " ").ifEmpty { null }
    }

    private val BRACKETS = Regex("[(\\[][^)\\]]*[)\\]]")
    private val SPACES = Regex("\\s+")
    private val FOLD = mapOf(
        'à' to 'a', 'á' to 'a', 'â' to 'a', 'ã' to 'a', 'ä' to 'a', 'å' to 'a', 'ç' to 'c',
        'è' to 'e', 'é' to 'e', 'ê' to 'e', 'ë' to 'e', 'ì' to 'i', 'í' to 'i', 'î' to 'i', 'ï' to 'i',
        'ñ' to 'n', 'ò' to 'o', 'ó' to 'o', 'ô' to 'o', 'õ' to 'o', 'ö' to 'o', 'ù' to 'u', 'ú' to 'u',
        'û' to 'u', 'ü' to 'u', 'ý' to 'y', 'ÿ' to 'y',
    )
}

/** Orders for catalog lists; each maps to indexed columns. Null keys sort last, like the local library. */
enum class RemoteCatalogOrder(internal val sql: String, internal val albums: Boolean, internal val artists: Boolean) {
    NAME_ASC("name IS NULL, name", true, true),
    NAME_DESC("name IS NULL, name DESC", true, true),
    ARTIST_ASC("artistName IS NULL, artistName, name", true, false),
    ARTIST_DESC("artistName IS NULL, artistName DESC, name", true, false),
    YEAR_ASC("year IS NULL, year, name", true, false),
    YEAR_DESC("year IS NULL, year DESC, name", true, false),
    ADDED_ASC("dateAddedMs IS NULL, dateAddedMs", true, false),
    ADDED_DESC("dateAddedMs IS NULL, dateAddedMs DESC", true, false),
    SONGS_DESC("songCount DESC, name", false, true),
}

/** Lists larger than this are paged by the screens that show them. */
const val MAX_ORDERED = 50_000
