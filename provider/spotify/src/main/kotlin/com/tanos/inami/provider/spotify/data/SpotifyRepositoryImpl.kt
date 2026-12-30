package com.tanos.inami.provider.spotify.data

import java.util.concurrent.atomic.AtomicBoolean
import android.util.Log
import com.tanos.inami.common.ListMove
import com.tanos.inami.common.TrackMatching
import com.tanos.inami.common.UserFacingException
import com.tanos.inami.common.movesTo
import com.tanos.inami.common.reorderedLike
import com.tanos.inami.common.toUserMessage
import com.tanos.inami.data.SpotifyRepository
import com.tanos.inami.data.YouTubeMusicConnection
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.SpotifyIds
import com.tanos.inami.model.YouTubeMusicLibrary
import com.tanos.inami.model.YouTubeMusicPlaylist
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import java.io.IOException
import java.net.URLEncoder
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
internal class SpotifyRepositoryImpl @Inject constructor(
    private val client: SpotifyClient,
    private val store: SpotifyAccountStore,
) : SpotifyRepository {
    private val _connection = MutableStateFlow(savedConnection())
    override val connection: StateFlow<YouTubeMusicConnection> = _connection.asStateFlow()

    private val libraryLock = Mutex()
    private val songLists = object : LinkedHashMap<String, List<RemoteTrack>>(SONG_LISTS_KEPT, 0.75f, true) {
        override fun removeEldestEntry(eldest: Map.Entry<String, List<RemoteTrack>>): Boolean = size > SONG_LISTS_KEPT
    }

    override suspend fun connect(cookieText: String): Result<YouTubeMusicLibrary> = attempt("connect") {
        val session = sessionIn(cookieText) ?: throw UserFacingException("That isn't a Spotify login. Sign in to Spotify and try again.")
        if (session != store.session) {
            store.clearAccount()
            forgetSongLists()
            client.forgetToken()
            store.session = session
        }
        loadLibrary(freshEnoughMs = 0L)
    }.onFailure { error ->
        // Without a connection the login may still be good, so only one that Spotify refused is forgotten.
        if (error is SpotifyLoginExpiredException) store.clearAccount()
        _connection.value = YouTubeMusicConnection.Error(error.toUserMessage("Couldn't connect Spotify. Try again."))
    }

    override suspend fun refreshLibrary(): Result<YouTubeMusicLibrary> = attempt("refreshLibrary") {
        loadLibrary(freshEnoughMs = LIBRARY_FRESH_MS)
    }

    private suspend fun loadLibrary(freshEnoughMs: Long): YouTubeMusicLibrary = libraryLock.withLock {
        val session = store.session ?: throw UserFacingException("Connect Spotify first.")
        val saved = store.library
        if (saved != null && System.currentTimeMillis() - saved.savedAtMs in 0 until freshEnoughMs) {
            showSaved(saved)
            return saved.library
        }
        _connection.value = saved?.connected(isRefreshing = true) ?: YouTubeMusicConnection.Loading
        val loaded = try {
            val username = SpotifyParser.username(client.query(SpotifyQueries.PROFILE, repeatable = true, buildJsonObject {}))
            store.username = username
            countSongs(readLibrary(username), saved)
        } catch (cancelled: CancellationException) {
            showSaved(saved)
            throw cancelled
        } catch (error: Exception) {
            val message = error.toUserMessage("Couldn't load your Spotify playlists.")
            if (store.session != null) {
                _connection.value = saved?.connected(refreshError = message) ?: YouTubeMusicConnection.Error(message)
            }
            throw error
        }
        // The user may have disconnected while this loaded; a renewed session belongs to the same account.
        if (store.session == null) throw UserFacingException("Connect Spotify first.")
        if (store.session != session) Log.i(TAG, "session renewed")
        save(loaded)
        val library = loaded.library
        Log.i(TAG, "library loaded: ${library.playlists.size} playlists")
        library
    }

    private suspend fun readLibrary(username: String): List<SpotifyLibraryEntry> =
        readPages(LIBRARY_PAGE) { offset ->
            val data = client.query(SpotifyQueries.LIBRARY, repeatable = true, buildJsonObject {
                putJsonArray("filters") { add(JsonPrimitive("Playlists")) }
                put("order", JsonNull)
                put("textFilter", JsonNull)
                putJsonArray("features") { add(JsonPrimitive("LIKED_SONGS")) }
                put("limit", LIBRARY_PAGE)
                put("offset", offset)
                put("flatten", true)
                put("folderUri", JsonNull)
                put("includeFoldersWhenFlattening", false)
            })
            SpotifyParser.playlists(data, username)
        }.distinctBy { it.playlist.id }.sortedByDescending { it.playlist.isLikedSongs }

    /**
     * Spotify lists playlists without their song counts, so each one is asked for. Only playlists edited since the last
     * count are, and the list shows in the meantime. A count that can't be read leaves the last known one.
     */
    private suspend fun countSongs(entries: List<SpotifyLibraryEntry>, saved: SavedLibrary?): SavedLibrary = coroutineScope {
        val known = saved?.library?.playlists.orEmpty().associate { it.id to it.trackCount }
        val playlists = entries.map { it.playlist.copy(trackCount = it.playlist.trackCount ?: known[it.playlist.id]) }
        if (store.session != null) {
            _connection.value = SavedLibrary(YouTubeMusicLibrary(playlists), saved?.savedAtMs ?: 0L).connected(isRefreshing = true)
        }

        val gate = Semaphore(PARALLEL_PAGES)
        val refused = AtomicBoolean(false)
        val counted = entries.filter { entry ->
            val id = entry.playlist.id
            id != SpotifyIds.LIKED_SONGS &&
                (known[id] == null || entry.revision == null || saved?.countedRevisions?.get(id) != entry.revision)
        }.map { entry ->
            async {
                gate.withPermit {
                    if (refused.get()) return@withPermit null
                    songCount(entry.playlist.id)
                        // Asked to slow down or signed out: the rest would fail the same way.
                        .onFailure { if (it is UserFacingException) refused.set(true) }
                        .getOrNull()?.let { entry.playlist.id to it }
                }
            }
        }.awaitAll().filterNotNull().toMap()

        SavedLibrary(
            library = YouTubeMusicLibrary(playlists.map { it.copy(trackCount = counted[it.id] ?: it.trackCount) }),
            savedAtMs = System.currentTimeMillis(),
            countedRevisions = entries.mapNotNull { entry ->
                val id = entry.playlist.id
                (if (id in counted) entry.revision else saved?.countedRevisions?.get(id))?.let { id to it }
            }.toMap(),
        )
    }

    private suspend fun songCount(playlistId: String): Result<Int> = attempt("count songs") {
        SpotifyParser.songCount(songsPage(playlistId, offset = 0, limit = 0))
    }

    override suspend fun playlistTracks(playlistId: String, preferCache: Boolean): Result<List<RemoteTrack>> {
        val cached = synchronized(songLists) { songLists[playlistId] }
        if (preferCache && cached != null) return Result.success(cached)
        return currentPlaylistTracks(playlistId).recoverCatching { cached ?: throw it }
    }

    override suspend fun currentPlaylistTracks(playlistId: String): Result<List<RemoteTrack>> = attempt("read playlist") {
        val songs = if (playlistId == SpotifyIds.LIKED_SONGS) {
            readPages(LIKED_PAGE) { offset ->
                val data = client.query(SpotifyQueries.LIKED_SONGS, repeatable = true, buildJsonObject {
                    put("offset", offset)
                    put("limit", LIKED_PAGE)
                })
                SpotifyParser.likedSongs(data)
            }
        } else {
            entries(playlistId).map { it.track }
        }.distinctBy { it.sourceId }
        Log.i(TAG, "playlist=$playlistId read: ${songs.size} songs")
        synchronized(songLists) { songLists[playlistId] = songs }
        songs
    }

    private suspend fun entries(playlistId: String): List<SpotifyEntry> = readPages(SONGS_PAGE) { offset ->
        SpotifyParser.playlistSongs(songsPage(playlistId, offset, SONGS_PAGE))
    }

    private suspend fun songsPage(playlistId: String, offset: Int, limit: Int): JsonObject =
        client.query(SpotifyQueries.PLAYLIST_SONGS, repeatable = true, buildJsonObject {
            put("uri", playlistId)
            put("offset", offset)
            put("limit", limit)
            put("includeEpisodeContentRatingsV2", false)
        })

    override suspend fun playlistMetadata(playlistId: String): Result<YouTubeMusicPlaylist> = attempt("read playlist details") {
        listed(playlistId) ?: SpotifyParser.playlist(
            client.query(SpotifyQueries.PLAYLIST, repeatable = true, buildJsonObject {
                put("uri", playlistId)
                put("offset", 0)
                put("limit", 1)
                put("enableWatchFeedEntrypoint", false)
            }),
            playlistId,
        ) ?: throw UserFacingException("This playlist isn't on Spotify anymore.")
    }

    override suspend fun addToPlaylist(remotePlaylistId: String, trackIds: List<String>): Result<Map<String, String>> = attempt("add songs") {
        trackIds.distinct().chunked(EDIT_LIMIT).forEach { chunk ->
            try {
                add(remotePlaylistId, chunk)
            } catch (error: IOException) {
                // The answer got lost, not always the edit: look before adding again, or the songs are in there twice.
                val present = entries(remotePlaylistId).mapTo(HashSet()) { it.track.sourceId }
                val missing = chunk.filterNot { it in present }
                Log.w(TAG, "adding ${chunk.size} songs failed (${error.javaClass.simpleName}), ${missing.size} are missing")
                if (missing.isNotEmpty()) add(remotePlaylistId, missing)
            }
        }
        forgetSongs(remotePlaylistId)
        changeSongCount(remotePlaylistId, by = trackIds.distinct().size)
        Log.i(TAG, "playlist=$remotePlaylistId added ${trackIds.size} songs")
        trackIds.associateWith { it }
    }

    private suspend fun add(playlistId: String, trackIds: List<String>) = edit(SpotifyQueries.ADD, playlistId) {
        putTexts("playlistItemUris", trackIds)
        putJsonObject("newPosition") {
            put("moveType", "BOTTOM_OF_PLAYLIST")
            put("fromUid", JsonNull)
        }
        put("interactionId", JsonNull)
    }

    override suspend fun removeFromPlaylist(remotePlaylistId: String, trackIds: Set<String>): Result<Unit> = attempt("remove songs") {
        if (trackIds.isEmpty()) return@attempt
        val uids = entries(remotePlaylistId).filter { it.track.sourceId in trackIds }.map { it.uid }
        uids.chunked(EDIT_LIMIT).forEach { chunk -> edit(SpotifyQueries.REMOVE, remotePlaylistId) { putTexts("uids", chunk) } }
        forgetSongs(remotePlaylistId)
        changeSongCount(remotePlaylistId, by = -uids.size)
        Log.i(TAG, "playlist=$remotePlaylistId removed ${uids.size} of ${trackIds.size} songs")
    }

    override suspend fun reorderPlaylist(remotePlaylistId: String, trackIds: List<String>): Result<Unit> = attempt("reorder songs") {
        val entries = entries(remotePlaylistId)
        val moves = planMoves(entries, trackIds)
        moves.forEach { move ->
            edit(SpotifyQueries.MOVE, remotePlaylistId) {
                putTexts("uids", move.item)
                putJsonObject("newPosition") {
                    put("moveType", if (move.before == null) "BOTTOM_OF_PLAYLIST" else "BEFORE_UID")
                    put("fromUid", move.before?.first())
                }
            }
        }
        forgetSongs(remotePlaylistId)
        Log.i(TAG, "playlist=$remotePlaylistId reordered ${entries.size} songs in ${moves.size} moves")
    }

    private suspend fun edit(operation: String, playlistId: String, variables: JsonObjectBuilder.() -> Unit) {
        client.query(operation, repeatable = false, buildJsonObject {
            put("playlistUri", playlistId)
            variables()
        })
    }

    override suspend fun createPlaylist(title: String): Result<YouTubeMusicPlaylist> = attempt("create playlist") {
        val name = title.trim().take(NAME_LIMIT).ifBlank { "Inami playlist" }
        val username = username()
        val made = client.changePlaylists("/playlist?base-permission=BLOCKED", buildJsonObject {
            putJsonArray("ops") { add(nameChange(name)) }
        }).text("uri") ?: throw UserFacingException("Spotify didn't create the playlist.")
        // A new playlist belongs to nobody's list until it is put there.
        changeAccountList(username, buildJsonObject {
            put("kind", "ADD")
            putJsonObject("add") {
                put("addLast", true)
                putJsonArray("items") {
                    addJsonObject {
                        put("uri", made)
                        putJsonObject("attributes") { put("timestamp", System.currentTimeMillis().toString()) }
                    }
                }
            }
        })
        Log.i(TAG, "playlist=$made created")
        YouTubeMusicPlaylist(id = made, title = name, trackCount = 0).also { created ->
            changeSavedLibrary { playlists -> playlists.filter { it.isLikedSongs } + created + playlists.filterNot { it.isLikedSongs } }
        }
    }

    override suspend fun renamePlaylist(remotePlaylistId: String, title: String): Result<Unit> = attempt("rename playlist") {
        val name = title.trim().take(NAME_LIMIT).ifBlank { throw UserFacingException("The playlist needs a name.") }
        client.changePlaylists("/playlist/${remotePlaylistId.substringAfterLast(':')}/changes", changes(nameChange(name)))
        changeSavedLibrary { playlists -> playlists.map { if (it.id == remotePlaylistId) it.copy(title = name) else it } }
        Log.i(TAG, "playlist=$remotePlaylistId renamed")
    }

    override suspend fun deletePlaylist(remotePlaylistId: String): Result<Unit> = attempt("delete playlist") {
        if (remotePlaylistId == SpotifyIds.LIKED_SONGS) throw UserFacingException("Spotify doesn't let you delete Liked Songs.")
        changeAccountList(username(), buildJsonObject {
            put("kind", "REM")
            putJsonObject("rem") {
                put("itemsAsKey", true)
                putJsonArray("items") { addJsonObject { put("uri", remotePlaylistId) } }
            }
        })
        changeSavedLibrary { playlists -> playlists.filterNot { it.id == remotePlaylistId } }
        forgetSongs(remotePlaylistId)
        Log.i(TAG, "playlist=$remotePlaylistId deleted")
    }

    private suspend fun changeAccountList(username: String, operation: JsonObject) {
        val user = URLEncoder.encode(username, "UTF-8").replace("+", "%20")
        client.changePlaylists("/user/$user/rootlist/changes", changes(operation))
    }

    private suspend fun username(): String = store.username
        ?: SpotifyParser.username(client.query(SpotifyQueries.PROFILE, repeatable = true, buildJsonObject {})).also { store.username = it }

    override suspend fun findRecording(title: String, artist: String, durationMs: Long): Result<RemoteTrack?> = attempt("search") {
        val data = client.query(SpotifyQueries.SEARCH, repeatable = true, buildJsonObject {
            put("searchTerm", listOf(artist, title).filter(String::isNotBlank).joinToString(" "))
            put("offset", 0)
            put("limit", SEARCH_RESULTS)
            put("numberOfTopResults", SEARCH_RESULTS)
            put("includeAudiobooks", false)
            put("includeArtistHasConcertsField", false)
            put("includePreReleases", false)
            put("includeAuthors", false)
        })
        TrackMatching.best(
            targetTitle = title,
            targetArtist = artist,
            targetDurationMs = durationMs,
            candidates = SpotifyParser.searchResults(data),
            title = RemoteTrack::title,
            artist = RemoteTrack::artist,
            durationMs = RemoteTrack::durationMs,
            minimum = TrackMatching.SameRecording,
        )
    }

    override suspend fun exportSession(): String? = store.session

    override suspend fun disconnect() {
        store.clearAccount()
        client.forgetToken()
        forgetSongLists()
        _connection.value = YouTubeMusicConnection.Disconnected
    }

    /** Reads every page or fails: a sync would take the songs missing from half a list for removed ones. */
    private suspend fun <T> readPages(pageSize: Int, read: suspend (Int) -> SpotifyPage<T>): List<T> = coroutineScope {
        val first = read(0)
        val gate = Semaphore(PARALLEL_PAGES)
        val rest = (pageSize until first.total step pageSize).map { offset ->
            async { gate.withPermit { read(offset) } }
        }.awaitAll()
        if (rest.any { it.total != first.total || it.listed == 0 } || first.listed == 0 && first.total > 0) {
            throw UserFacingException("The list changed on Spotify while it loaded. Try again.")
        }
        first.items + rest.flatMap { it.items }
    }

    private fun savedConnection(): YouTubeMusicConnection = when {
        store.session == null -> YouTubeMusicConnection.Disconnected
        else -> store.library?.connected() ?: YouTubeMusicConnection.Loading
    }

    private fun showSaved(saved: SavedLibrary?) {
        _connection.value = if (store.session == null) YouTubeMusicConnection.Disconnected
        else saved?.connected() ?: YouTubeMusicConnection.Error("Your Spotify playlists aren't loaded yet.")
    }

    private fun SavedLibrary.connected(isRefreshing: Boolean = false, refreshError: String? = null) =
        YouTubeMusicConnection.Connected(library, isRefreshing, refreshError, lastSuccessfulUpdateMillis = savedAtMs)

    private fun save(saved: SavedLibrary) {
        store.library = saved
        _connection.value = saved.connected()
    }

    /** Spotify's own list lags behind an edit, so the edit goes in here. */
    private suspend fun changeSavedLibrary(change: (List<YouTubeMusicPlaylist>) -> List<YouTubeMusicPlaylist>) = libraryLock.withLock {
        val saved = store.library ?: return@withLock
        save(saved.copy(library = saved.library.copy(playlists = change(saved.library.playlists)), savedAtMs = System.currentTimeMillis()))
    }

    private suspend fun changeSongCount(playlistId: String, by: Int) = changeSavedLibrary { playlists ->
        playlists.map { playlist ->
            if (playlist.id == playlistId) playlist.copy(trackCount = playlist.trackCount?.plus(by)?.coerceAtLeast(0)) else playlist
        }
    }

    private fun listed(playlistId: String): YouTubeMusicPlaylist? =
        (_connection.value as? YouTubeMusicConnection.Connected)?.library?.playlists?.firstOrNull { it.id == playlistId }

    private fun forgetSongs(playlistId: String) {
        synchronized(songLists) { songLists.remove(playlistId) }
    }

    private fun forgetSongLists() = synchronized(songLists) { songLists.clear() }

    private suspend fun <T> attempt(action: String, block: suspend () -> T): Result<T> = try {
        Result.success(block())
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (error: Exception) {
        Log.w(TAG, "$action failed: ${error.javaClass.simpleName} ${error.message}")
        Result.failure(error)
    }

    private companion object {
        const val TAG = "SpotifyRepository"
        const val LIBRARY_PAGE = 50
        const val LIKED_PAGE = 50
        const val SONGS_PAGE = 100
        const val PARALLEL_PAGES = 4
        const val EDIT_LIMIT = 100
        const val NAME_LIMIT = 100
        const val SEARCH_RESULTS = 10
        const val SONG_LISTS_KEPT = 12
        const val LIBRARY_FRESH_MS = 3 * 60_000L
    }
}

private val SESSION_COOKIE = Regex("""\bsp_dc[=\s"':]+([^;\s"']+)""")
private val BARE_SESSION = Regex("""[A-Za-z0-9_-]{80,}""")

/** The session in a cookie header, a cookies.txt file or the bare value. */
internal fun sessionIn(text: String): String? =
    SESSION_COOKIE.find(text)?.groupValues?.get(1) ?: text.trim().takeIf(BARE_SESSION::matches)

/**
 * The moves that bring [entries] into the order of [trackIds]. Neighbours go together where they can: Spotify keeps
 * the order songs have in the playlist when it moves several, so only songs in the right order already share a move.
 */
internal fun planMoves(entries: List<SpotifyEntry>, trackIds: List<String>): List<ListMove<List<String>>> {
    val uids = entries.map { it.uid }
    val firstUid = HashMap<String, String>()
    entries.forEach { firstUid.putIfAbsent(it.track.sourceId, it.uid) }
    val indexNow = uids.withIndex().associate { (index, uid) -> uid to index }
    val moves = ArrayList<ListMove<List<String>>>()
    uids.movesTo(uids.reorderedLike(trackIds.mapNotNull(firstUid::get))).forEach { (uid, before) ->
        val behind = moves.lastOrNull()
        val joins = behind != null && behind.item.first() == before && behind.item.size < MOVE_LIMIT &&
            indexNow.getValue(uid) < indexNow.getValue(before)
        if (joins) moves[moves.lastIndex] = behind!!.copy(item = listOf(uid) + behind.item)
        else moves += ListMove(listOf(uid), before?.let(::listOf))
    }
    return moves
}

private const val MOVE_LIMIT = 100

private fun nameChange(name: String): JsonObject = buildJsonObject {
    put("kind", "UPDATE_LIST_ATTRIBUTES")
    putJsonObject("updateListAttributes") {
        putJsonObject("newAttributes") { putJsonObject("values") { put("name", name) } }
    }
}

private fun changes(operation: JsonObject): JsonObject = buildJsonObject {
    putJsonArray("deltas") {
        addJsonObject {
            putJsonArray("ops") { add(operation) }
            putJsonObject("info") { putJsonObject("source") { put("client", "WEBPLAYER") } }
        }
    }
}

private fun JsonObjectBuilder.putTexts(key: String, values: List<String>) {
    put(key, JsonArray(values.map(::JsonPrimitive)))
}
