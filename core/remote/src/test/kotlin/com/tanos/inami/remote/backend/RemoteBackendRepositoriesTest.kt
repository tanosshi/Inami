package com.tanos.inami.remote.backend

import com.tanos.inami.common.InamiResult
import com.tanos.inami.data.HomeStats
import com.tanos.inami.data.SongLibraryFilter
import com.tanos.inami.data.SongPagingRequest
import com.tanos.inami.model.Lyrics
import com.tanos.inami.model.RemotePermission
import com.tanos.inami.model.SortOrder
import androidx.paging.PagingSource
import com.tanos.inami.remote.cache.RemotePlaylistItemCacheEntity
import com.tanos.inami.remote.cache.RoomRemoteCacheStore
import com.tanos.inami.remote.cache.createTestRemoteCacheDatabase
import com.tanos.inami.remote.host.RemoteArtworkSize
import com.tanos.inami.remote.protocol.RemoteAlbumRef
import com.tanos.inami.remote.protocol.RemoteArtistRef
import com.tanos.inami.remote.protocol.RemoteArtworkRef
import com.tanos.inami.remote.protocol.RemoteCapabilities
import com.tanos.inami.remote.protocol.RemoteEntityType
import com.tanos.inami.remote.protocol.RemoteErrorCode
import com.tanos.inami.remote.protocol.RemoteLyricsDto
import com.tanos.inami.remote.protocol.RemotePlaylistDto
import com.tanos.inami.remote.protocol.RemoteProtocol
import com.tanos.inami.remote.protocol.RemoteSongDto
import com.tanos.inami.remote.session.RemoteTarget
import com.tanos.inami.remote.sync.RemoteSyncCoordinator
import com.tanos.inami.remote.transport.FakeRemoteHost
import com.tanos.inami.remote.transport.FakeRemoteTransport
import com.tanos.inami.remote.transport.RemoteArtworkResponse
import com.tanos.inami.remote.transport.RemoteCredential
import com.tanos.inami.remote.transport.RemoteFixtureLibrary
import com.tanos.inami.remote.transport.RemoteFixtureLibrary.Companion.songId
import com.tanos.inami.remote.transport.RemotePageRequest
import com.tanos.inami.remote.transport.RemotePlaylistMutationResult
import com.tanos.inami.remote.transport.RemoteResult
import com.tanos.inami.remote.transport.RemoteTransport
import java.nio.file.Files
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class)
@org.robolectric.annotation.Config(sdk = [28])
class RemoteBackendRepositoriesTest {
    private val directory = Files.createTempDirectory("inami-remote-backend-")
    private val database = createTestRemoteCacheDatabase(directory)
    private val dao = database.remoteDao()
    private val cache = RoomRemoteCacheStore(dao)
    private val library = RemoteFixtureLibrary.generate(seed = 11, songCount = 120)
    private val host = FakeRemoteHost(library)
    private val transport = FakeRemoteTransport(host)
    private val target = RemoteTarget("192.168.1.82", 3001)
    private val capabilities = MutableStateFlow(RemoteCapabilities())
    private val deviceId: String get() = host.device.id
    private val context by lazy { RemoteBackendContext(deviceId, transport, cache, capabilities) }
    private val duplicates = RemoteFixtureLibrary.DUPLICATE_PLAYLIST_ID
    private lateinit var credential: RemoteCredential

    @After
    fun cleanup() {
        database.close()
        directory.toFile().deleteRecursively()
    }

    private fun <T> RemoteResult<T>.value(): T =
        (this as? RemoteResult.Success)?.value ?: throw AssertionError("Expected success but was $this")

    /** Connects, mirrors the host through the real sync coordinator and forgets those setup calls. */
    private suspend fun connectAndSync() {
        credential = host.issueCredential()
        val bootstrap = transport.connect(target, credential).value()
        capabilities.value = bootstrap.capabilities
        RemoteSyncCoordinator(deviceId, transport, cache, clock = { 1L }).synchronize(bootstrap).value()
        transport.calls.clear()
    }

    private suspend fun failureOf(block: suspend () -> Unit): RemoteErrorCode {
        try {
            block()
        } catch (failure: RemoteBackendException) {
            return failure.code
        }
        throw AssertionError("Expected a RemoteBackendException")
    }

    private suspend fun songCacheId(remoteId: String): Long = dao.song(deviceId, remoteId)!!.cacheId

    private suspend fun playlistCacheId(remoteId: String): Long =
        cache.row(deviceId, RemoteEntityType.PLAYLIST, remoteId)!!.cacheId

    private suspend fun cachedPlaylistRevision(remoteId: String): Long =
        RemoteProtocol.json.decodeFromString(
            RemotePlaylistDto.serializer(),
            cache.row(deviceId, RemoteEntityType.PLAYLIST, remoteId)!!.payload,
        ).revision

    private suspend fun cachedItemIds(remoteId: String): List<String> =
        dao.playlistItems(deviceId, remoteId).first().map { it.itemId }

    private suspend fun <T> Channel<T>.awaitMatching(predicate: (T) -> Boolean) {
        withTimeout(5_000) {
            while (!predicate(receive())) Unit
        }
    }

    private fun InamiResult<*>.errorCode(): RemoteErrorCode =
        ((this as InamiResult.Error).throwable as RemoteBackendException).code

    @Test
    fun scopedPagingCrossesOldCutoffAndExplicitQueuesRejectOverflow() = runBlocking<Unit> {
        connectAndSync()
        cache.putAlbums(deviceId, listOf(com.tanos.inami.remote.protocol.RemoteAlbumDto("bulk-album", title = "Bulk")))
        cache.putArtists(deviceId, listOf(com.tanos.inami.remote.protocol.RemoteArtistDto("bulk-artist", name = "Bulk artist")))
        cache.putGenres(deviceId, listOf(com.tanos.inami.remote.protocol.RemoteGenreDto("bulk-genre", name = "Bulk genre")))
        val rows = (1..10_001).map { n ->
            RemoteSongDto(
                id = "bulk-$n", title = "Bulk " + n.toString().padStart(5, '0'),
                album = RemoteAlbumRef("bulk-album", "Bulk"),
                artists = listOf(RemoteArtistRef("bulk-artist", "Bulk artist")),
                genres = listOf(com.tanos.inami.remote.protocol.RemoteGenreRef("bulk-genre", "Bulk genre")),
            )
        }
        rows.chunked(500).forEach { cache.putSongs(deviceId, it) }
        val repository = RemoteMusicRepository(context)
        val album = cache.row(deviceId, RemoteEntityType.ALBUM, "bulk-album")!!.cacheId
        val artist = cache.row(deviceId, RemoteEntityType.ARTIST, "bulk-artist")!!.cacheId
        val genre = cache.row(deviceId, RemoteEntityType.GENRE, "bulk-genre")!!.cacheId
        val requests = listOf(
            SongPagingRequest(query = "Bulk"),
            SongPagingRequest(albumId = album),
            SongPagingRequest(artistId = artist),
            SongPagingRequest(genreId = genre),
        )
        for (request in requests) {
            val source = cache.pagedSongs(deviceId, repository.resolveQuery(request))
            try {
                // A bounded indexed page far beyond both legacy search(200) and songs(2,000).
                val result = source.load(PagingSource.LoadParams.Refresh(2_100, 60, false))
                    as PagingSource.LoadResult.Page
                assertEquals(60, result.data.size)
                assertEquals("bulk-2101", result.data.first().remoteId)
                assertEquals("bulk-2160", result.data.last().remoteId)
            } finally { source.invalidate() }
        }
        try {
            repository.queueSongs(SongPagingRequest(albumId = album))
            throw AssertionError("An oversized queue must be refused")
        } catch (_: IllegalArgumentException) { }
        assertTrue("Queue building only reads the cache", transport.calls.isEmpty())
        val bounded = repository.queueSongs(SongPagingRequest(query = "Bulk 000"))
        assertEquals(99, bounded.size)
        assertEquals("Bulk 00001", bounded.first().title)
        assertEquals("Bulk 00099", bounded.last().title)
        assertEquals(emptyList<com.tanos.inami.model.Song>(),
            repository.queueSongs(SongPagingRequest(albumId = -999)))
        capabilities.value = capabilities.value.copy(playback = false)
        assertEquals(RemoteErrorCode.PERMISSION_DENIED, failureOf { repository.queueSongs(SongPagingRequest()) })
    }

    @Test
    fun reconnectStepsNeverRebuildLibraryPages() = runBlocking<Unit> {
        connectAndSync()
        val music = RemoteMusicRepository(context)
        val seen = java.util.Collections.synchronizedList(mutableListOf<Boolean>())
        val watcher = launch(kotlinx.coroutines.Dispatchers.Default) { music.libraryVisible().collect { seen += it } }
        withTimeout(5_000) { while (seen.isEmpty()) kotlinx.coroutines.delay(10) }
        transport.hostLost(RemoteErrorCode.HOST_OFFLINE)
        kotlinx.coroutines.delay(50)
        transport.connect(target, credential).value()
        kotlinx.coroutines.delay(50)
        capabilities.value = capabilities.value.copy(libraryBrowsing = false)
        withTimeout(5_000) { while (seen.size < 2) kotlinx.coroutines.delay(10) }
        kotlinx.coroutines.delay(50)
        watcher.cancel()
        assertEquals(listOf(true, false), seen.toList())
    }

    @Test
    fun songsMapWithLogicalUrisAndStayOutOfTheLocalDatabase() = runBlocking<Unit> {
        connectAndSync()
        val music = RemoteMusicRepository(context)

        assertEquals(120, music.observeSongs(SortOrder.TITLE_ASC).first().size)
        val song = music.getSong(songCacheId(songId(5)))!!
        assertEquals("Song 5", song.title)
        assertEquals("inami-remote://host-galaxy-s24/song/s000005", song.sourceUri)
        assertEquals(deviceId to songId(5), RemoteUris.parseSong(song.sourceUri))
        assertTrue(RemoteUris.isRemote(song.artworkUri))
        assertEquals("夜に駆ける", music.getSong(songCacheId(songId(1)))!!.title)
        assertTrue(music.search("song 1").first().isNotEmpty())
        assertEquals(listOf(song), music.observeSongs(listOf(song.id)).first())

        val odd = RemoteUris.song("dev ice", "a/b é?")
        assertEquals("dev ice" to "a/b é?", RemoteUris.parseSong(odd))
        assertFalse(odd.substringAfter("://").contains(' '))

        // Remote repositories hold Remote state only: no local database types anywhere.
        listOf(
            RemoteMusicRepository::class, RemotePlaylistRepository::class, RemoteFavoritesRepository::class,
            RemoteLyricsRepository::class, RemoteHomeStatsRepository::class, RemoteArtworkRepository::class,
            RemoteBackendContext::class,
        ).forEach { type ->
            type.java.declaredFields.forEach { field ->
                assertFalse("${type.simpleName}.${field.name}", field.type.name.startsWith("com.tanos.inami.database"))
            }
        }
        assertTrue(transport.calls.isEmpty())
    }

    @Test
    fun pagingRequestMapsOntoTheCacheQuery() {
        val request = SongPagingRequest(
            sortOrder = SortOrder.PLAY_COUNT_DESC,
            filters = setOf(SongLibraryFilter.LIKED, SongLibraryFilter.ADDED_TODAY, SongLibraryFilter.ADDED_THIS_WEEK,
                SongLibraryFilter.DUPLICATES),
            excludeUnknownArtist = true,
            nowEpochSeconds = 1_000_000,
            shuffleSeed = 42,
        )
        val startOfToday = 1_000_000L - 1_000_000L % 86_400L

        val all = request.toRemoteSongQuery()
        assertEquals(SortOrder.PLAY_COUNT_DESC, all.sort)
        assertTrue(all.favoritesOnly && all.duplicatesOnly && all.excludeUnknownArtist)
        assertFalse(all.downloadedOnly || all.matchAnyFilter)
        assertEquals(startOfToday * 1_000, all.addedSinceMs)
        assertEquals(42L, all.shuffleSeed)

        // OR keeps the wider "this week" bound, matching the local query.
        val any = request.copy(matchAllFilters = false).toRemoteSongQuery()
        assertTrue(any.matchAnyFilter)
        assertEquals((startOfToday - 6 * 86_400L) * 1_000, any.addedSinceMs)
    }

    @Test
    fun pagedSongsFollowTheLocalFilterSemantics() = runBlocking<Unit> {
        connectAndSync()
        cache.putSongs(deviceId, listOf(
            RemoteSongDto("dup-a", title = "Twin", artists = listOf(RemoteArtistRef("arx", "Pair")), album = RemoteAlbumRef("alx", "Same")),
            RemoteSongDto("dup-b", title = "Twin ", artists = listOf(RemoteArtistRef("arx", "Pair")), album = RemoteAlbumRef("alx", "Same")),
            RemoteSongDto("unknown", title = "Mystery", artists = listOf(RemoteArtistRef("aru", "<unknown>"))),
            RemoteSongDto("redacted"),
        ))
        val liked = library.songs.filter { it.favourite == true }.map { it.id }.toSet()
        assertTrue(liked.isNotEmpty())

        suspend fun ids(request: SongPagingRequest): Set<String> {
            val page = cache.pagedSongs(deviceId, request.toRemoteSongQuery())
                .load(PagingSource.LoadParams.Refresh(key = null, loadSize = 1_000, placeholdersEnabled = false))
            return (page as PagingSource.LoadResult.Page).data.map { it.remoteId }.toSet()
        }

        val filters = setOf(SongLibraryFilter.LIKED, SongLibraryFilter.DUPLICATES)
        assertEquals(liked + setOf("dup-a", "dup-b"), ids(SongPagingRequest(filters = filters, matchAllFilters = false)))
        assertEquals(emptySet<String>(), ids(SongPagingRequest(filters = filters, matchAllFilters = true)))
        assertEquals(setOf("dup-a", "dup-b"), ids(SongPagingRequest(filters = setOf(SongLibraryFilter.DUPLICATES))))

        val minimal = ids(SongPagingRequest(excludeUnknownArtist = true))
        assertFalse("unknown" in minimal)
        assertTrue("redacted" in minimal && "dup-a" in minimal)
        assertEquals(library.songs.size + 4, ids(SongPagingRequest()).size)
    }

    @Test
    fun openPlaylistFollowsSongMetadataAndLateSongs() = runBlocking<Unit> {
        connectAndSync()
        val playlists = RemotePlaylistRepository(context)
        val playlistId = playlistCacheId(duplicates)
        val emissions = Channel<List<String>>(Channel.UNLIMITED)
        val collector = launch { playlists.observePlaylistTracks(playlistId).collect { songs -> emissions.send(songs.map { it.title }) } }
        try {
            emissions.awaitMatching { it.size == 3 }

            // Sync updates a song's metadata without touching playlist membership.
            cache.putSongs(deviceId, listOf(host.song(songId(1))!!.copy(title = "Renamed")))
            emissions.awaitMatching { titles -> "Renamed" in titles && titles.size == 3 }

            // An item whose song only arrives later in the sync.
            dao.putPlaylistItems(listOf(RemotePlaylistItemCacheEntity(deviceId, duplicates, "late-item", "late-song", 3)))
            cache.putSongs(deviceId, listOf(RemoteSongDto("late-song", title = "Late")))
            emissions.awaitMatching { titles -> titles.size == 4 && titles.last() == "Late" }
        } finally {
            collector.cancel()
        }
    }

    @Test
    fun failedMultiStepReorderKeepsCachedRevisionAndItemsTogether() = runBlocking<Unit> {
        connectAndSync()
        var moves = 0
        val flaky = object : RemoteTransport by transport {
            override suspend fun movePlaylistItem(
                playlistId: String,
                itemId: String,
                toIndex: Int,
                expectedRevision: Long,
            ): RemoteResult<RemotePlaylistMutationResult> =
                if (++moves == 2) RemoteResult.Failure(RemoteErrorCode.HOST_OFFLINE, retryable = true)
                else transport.movePlaylistItem(playlistId, itemId, toIndex, expectedRevision)
        }
        val playlists = RemotePlaylistRepository(RemoteBackendContext(deviceId, flaky, cache, capabilities))
        val (a, b, c) = listOf(3, 4, 5).map { songCacheId(songId(it)) }
        val playlistId = playlists.createPlaylist("Three")
        playlists.addToPlaylist(playlistId, listOf(a, b, c))
        val remoteId = cache.rowByCacheId(deviceId, RemoteEntityType.PLAYLIST, playlistId)!!.remoteId

        // Reversing needs two moves; the second fails after the first succeeded on the host.
        assertEquals(RemoteErrorCode.HOST_OFFLINE, failureOf { playlists.reorder(playlistId, listOf(c, b, a)) })
        assertEquals(2, moves)

        val hostItems = transport.playlistItems(remoteId, RemotePageRequest(limit = 500)).value().items.map { it.itemId }
        val hostRevision = transport.playlists(RemotePageRequest(limit = 500)).value().items.single { it.id == remoteId }.revision
        assertEquals(hostItems, cachedItemIds(remoteId))
        assertEquals(hostRevision, cachedPlaylistRevision(remoteId))
    }

    @Test
    fun cachedLyricsAndArtworkHideWhenSharingStopsOrAccessIsDenied() = runBlocking<Unit> {
        connectAndSync()
        val lyrics = RemoteLyricsRepository(context)
        val store = MemoryArtworkStore()
        val artwork = RemoteArtworkRepository(context, store)
        val song = songCacheId(songId(0))
        val ref = RemoteArtworkRef("song", songId(1), "r1")
        assertTrue(lyrics.load(song, "", "", "") is InamiResult.Success)
        assertNotNull(artwork.load(ref, RemoteArtworkSize.SMALL))
        transport.calls.clear()

        // Sharing switched off: cached copies disappear at once, without host requests.
        capabilities.value = capabilities.value.copy(lyrics = false, artwork = false)
        assertEquals(Lyrics.None, lyrics.observeLyrics(song).first())
        assertEquals(RemoteErrorCode.PERMISSION_DENIED, lyrics.load(song, "", "", "").errorCode())
        assertNull(artwork.load(ref, RemoteArtworkSize.SMALL))
        assertTrue(transport.calls.isEmpty())

        // Sharing back on: the permitted cache is used again.
        capabilities.value = capabilities.value.copy(lyrics = true, artwork = true)
        assertTrue(lyrics.observeLyrics(song).first() is Lyrics.Plain)
        assertNotNull(artwork.load(ref, RemoteArtworkSize.SMALL))

        // The host denies revalidation of stale copies: they are not served.
        val denying = object : RemoteTransport by transport {
            override suspend fun lyrics(songId: String): RemoteResult<RemoteLyricsDto> =
                RemoteResult.Failure(RemoteErrorCode.PERMISSION_DENIED, 403)

            override suspend fun artwork(
                ref: RemoteArtworkRef,
                maxDimensionPx: Int,
                ifNoneMatch: String?,
            ): RemoteResult<RemoteArtworkResponse> = RemoteResult.Failure(RemoteErrorCode.PERMISSION_DENIED, 403)
        }
        val deniedContext = RemoteBackendContext(deviceId, denying, cache, capabilities)
        dao.putLyrics(dao.lyrics(deviceId, songId(0)).first()!!.copy(revision = -1))
        val entry = dao.artworkEntry(deviceId, "song", songId(1), RemoteArtworkSize.SMALL.maxDimensionPx)!!
        dao.putArtwork(entry.copy(revision = "", etag = null))
        assertEquals(RemoteErrorCode.PERMISSION_DENIED, RemoteLyricsRepository(deniedContext).load(song, "", "", "").errorCode())
        assertNull(RemoteArtworkRepository(deniedContext, store).load(ref, RemoteArtworkSize.SMALL))

        // Revoked: nothing cached is shown, although the connection is gone.
        host.revoke(credential)
        dao.putArtwork(entry)
        assertEquals(Lyrics.None, lyrics.observeLyrics(song).first())
        assertEquals(RemoteErrorCode.AUTH_REVOKED, lyrics.load(song, "", "", "").errorCode())
        assertNull(artwork.load(ref, RemoteArtworkSize.SMALL))
    }

    @Test
    fun playlistReorderSendsExpectedRevisionAndRefreshesOnConflict() = runBlocking<Unit> {
        connectAndSync()
        val playlists = RemotePlaylistRepository(context)
        val playlistId = playlistCacheId(duplicates)
        val first = songCacheId(songId(0))
        val second = songCacheId(songId(1))
        assertEquals(listOf(first, second, first), playlists.observePlaylistTracks(playlistId).first().map { it.id })

        playlists.reorder(playlistId, listOf(second, first, first))

        assertEquals(listOf("movePlaylistItem"), transport.calls)
        assertEquals(listOf("$duplicates-i1", "$duplicates-i0", "$duplicates-i2"), cachedItemIds(duplicates))
        assertEquals(2L, cachedPlaylistRevision(duplicates))
        assertEquals(listOf(second, first, first), playlists.observePlaylistTracks(playlistId).first().map { it.id })

        // Another controller edits the playlist; this cache still holds revision 2.
        transport.movePlaylistItem(duplicates, "$duplicates-i2", 0, expectedRevision = 2).value()
        transport.calls.clear()

        assertEquals(RemoteErrorCode.CONFLICT, failureOf { playlists.reorder(playlistId, listOf(first, second, first)) })
        assertEquals(listOf("movePlaylistItem", "playlists", "playlistItems"), transport.calls)
        assertEquals(listOf("$duplicates-i2", "$duplicates-i1", "$duplicates-i0"), cachedItemIds(duplicates))
        assertEquals(3L, cachedPlaylistRevision(duplicates))
    }

    @Test
    fun playlistItemEditsUseStableItemIdsAndHostResponses() = runBlocking<Unit> {
        connectAndSync()
        val playlists = RemotePlaylistRepository(context)
        val playlistId = playlistCacheId(duplicates)
        val first = songCacheId(songId(0))
        val second = songCacheId(songId(1))
        val added = songCacheId(songId(5))

        playlists.addToPlaylist(playlistId, listOf(added))
        assertEquals(listOf(first, second, first, added), playlists.observePlaylistTracks(playlistId).first().map { it.id })

        // Removing a duplicated song removes every occurrence by item ID.
        playlists.removeFromPlaylist(playlistId, first)
        assertEquals(listOf(second, added), playlists.observePlaylistTracks(playlistId).first().map { it.id })
        assertEquals(listOf("addPlaylistItems", "removePlaylistItems"), transport.calls)
        assertEquals(3L, cachedPlaylistRevision(duplicates))

        val created = playlists.createPlaylist("  Road trip ")
        assertEquals("Road trip", playlists.observePlaylist(created).first()!!.name)
        playlists.renamePlaylist(created, "Night drive")
        assertEquals("Night drive", playlists.observePlaylist(created).first()!!.name)
        playlists.deletePlaylist(created)
        assertNull(playlists.observePlaylist(created).first())
    }

    @Test
    fun recyclingMovesSongsToTheHostsBinOnlyWhenItAllowsFileActions() = runBlocking<Unit> {
        host.permissions = host.permissions + RemotePermission.FILE_ACTIONS
        host.capabilities = host.capabilities.copy(fileActions = true)
        connectAndSync()
        val music = RemoteMusicRepository(context)
        val ids = listOf(songCacheId(songId(3)), songCacheId(songId(4)))

        assertTrue(music.recycleSongs(ids + ids.first()))
        assertEquals(listOf("recycleSongs"), transport.calls)
        assertTrue(host.isRecycled(songId(3)) && host.isRecycled(songId(4)))
        assertNull(host.song(songId(3)))

        // Taken back mid-session: the next attempt is refused before anything is sent.
        capabilities.value = capabilities.value.copy(fileActions = false)
        assertEquals(RemoteErrorCode.PERMISSION_DENIED, failureOf { music.recycleSongs(listOf(songCacheId(songId(5)))) })
        assertEquals(listOf("recycleSongs"), transport.calls)
    }

    @Test
    fun songInfoEditsAreSavedByTheHostAndShowUpHereAtOnce() = runBlocking<Unit> {
        host.permissions = host.permissions + RemotePermission.METADATA_EDIT
        host.capabilities = host.capabilities.copy(metadataEditing = true)
        connectAndSync()
        val metadata = RemoteMetadataRepository(context)
        val id = songCacheId(songId(3))

        val request = com.tanos.inami.remote.protocol.RemoteMetadataEditRequest(title = "Renamed", year = 2001)
        assertEquals(com.tanos.inami.remote.protocol.RemoteMetadataEditOutcome.SAVED, metadata.edit(id, request))
        assertEquals("Renamed", host.song(songId(3))!!.title)
        // The mirror has the saved song before any sync runs.
        assertEquals(listOf("editSongMetadata"), transport.calls)
        assertEquals("Renamed", RemoteMusicRepository(context).getSong(id)!!.title)

        host.metadataOutcome = com.tanos.inami.remote.protocol.RemoteMetadataEditOutcome.NEEDS_HOST_ACCESS
        assertEquals(com.tanos.inami.remote.protocol.RemoteMetadataEditOutcome.NEEDS_HOST_ACCESS,
            metadata.edit(id, request.copy(title = "Again")))
        assertEquals("Renamed", RemoteMusicRepository(context).getSong(id)!!.title)

        capabilities.value = capabilities.value.copy(metadataEditing = false)
        assertEquals(RemoteErrorCode.PERMISSION_DENIED, failureOf { metadata.edit(id, request) })
    }

    @Test
    fun downloadsHappenOnTheHostOnlyForSongsItDoesNotStore() = runBlocking<Unit> {
        host.permissions = host.permissions + RemotePermission.DOWNLOADS
        host.capabilities = host.capabilities.copy(downloads = true)
        host.upsertSong(host.song(songId(4))!!.copy(downloaded = false))
        host.upsertSong(host.song(songId(5))!!.copy(downloaded = true))
        connectAndSync()
        val downloads = RemoteDownloadsRepository(context)

        val result = downloads.download(listOf(songCacheId(songId(4)), songCacheId(songId(5))))
        assertEquals(listOf(songId(4)), result.songIds)
        assertEquals(listOf(songId(4)), downloads.downloads().map { it.id.removePrefix("d-") })

        host.downloadFolderChosen = false
        assertTrue(downloads.download(listOf(songCacheId(songId(4)))).destinationMissing)

        capabilities.value = capabilities.value.copy(downloads = false)
        assertEquals(RemoteErrorCode.PERMISSION_DENIED, failureOf { downloads.download(listOf(songCacheId(songId(4)))) })
    }

    @Test
    fun remoteMutationsAndReadsNeverTouchLocalAndroidStorage() = runBlocking<Unit> {
        connectAndSync()
        val localDatabase = com.tanos.inami.database.createTestInamiDatabase(directory.resolve("local.db").toString())
        val preferences = org.robolectric.RuntimeEnvironment.getApplication()
            .getSharedPreferences("local-sentinel", android.content.Context.MODE_PRIVATE)
        val file = directory.resolve("local-song.mp3")
        file.toFile().writeText("local sentinel")
        try {
            preferences.edit().putStringSet("favorites", setOf(Long.MAX_VALUE.toString())).commit()
            val localPlaylists = localDatabase.playlistDao()
            localPlaylists.insertPlaylist(com.tanos.inami.database.PlaylistEntity(name = "Local sentinel", createdAtSec = 1))
            val before = localPlaylists.observePlaylists().first()
            val id = songCacheId(songId(3))
            RemoteFavoritesRepository(context).setFavorite(id, true)
            RemotePlaylistRepository(context).createPlaylist("Remote only")
            val music = RemoteMusicRepository(context)
            // The host doesn't allow file actions here, and deleting another device's files is never offered.
            assertEquals(RemoteErrorCode.PERMISSION_DENIED, failureOf { music.recycleSongs(listOf(id)) })
            assertFalse(music.deleteSongsFromDevice(listOf(id)))
            assertEquals("local sentinel", file.toFile().readText())
            assertEquals(setOf(Long.MAX_VALUE.toString()), preferences.getStringSet("favorites", emptySet()))
            assertEquals(before, localPlaylists.observePlaylists().first())
            assertEquals(0, localDatabase.songDao().activeCount())
            assertEquals(120, dao.songCount(deviceId))
        } finally {
            localDatabase.close()
            preferences.edit().clear().commit()
        }
    }

    @Test
    fun favoriteGoesToHostAndUpdatesCache() = runBlocking<Unit> {
        connectAndSync()
        val favorites = RemoteFavoritesRepository(context)
        val songIdToFavour = songCacheId(library.songs.first { it.favourite != true }.id)
        assertFalse(favorites.isFavorite(songIdToFavour))

        favorites.setFavorite(songIdToFavour, true)
        assertEquals(listOf("setFavorite"), transport.calls)
        assertTrue(songIdToFavour in favorites.observeFavorites().first())

        favorites.setFavorite(songIdToFavour, false)
        assertFalse(favorites.isFavorite(songIdToFavour))

        val albumId = cache.row(deviceId, RemoteEntityType.ALBUM, library.albums.first().id)!!.cacheId
        favorites.setAlbumFavorite(albumId, true)
        assertEquals(setOf(albumId), favorites.observeFavoriteAlbums().first())
    }

    @Test
    fun deniedAndOfflineMutationsAreRejectedWithoutHostCalls() = runBlocking<Unit> {
        connectAndSync()
        val playlists = RemotePlaylistRepository(context)
        val favorites = RemoteFavoritesRepository(context)
        val playlistId = playlistCacheId(duplicates)
        val song = songCacheId(songId(3))

        capabilities.value = capabilities.value.copy(playlistEditing = false, favoritesEditing = false)
        assertEquals(RemoteErrorCode.PERMISSION_DENIED, failureOf { playlists.createPlaylist("New") })
        assertEquals(RemoteErrorCode.PERMISSION_DENIED, failureOf { playlists.addToPlaylist(playlistId, listOf(song)) })
        assertEquals(RemoteErrorCode.PERMISSION_DENIED, failureOf { favorites.setFavorite(song, true) })
        assertTrue(transport.calls.isEmpty())

        capabilities.value = capabilities.value.copy(playlistEditing = true, favoritesEditing = true)
        transport.disconnect()
        transport.calls.clear()
        assertEquals(RemoteErrorCode.HOST_OFFLINE, failureOf { favorites.setFavorite(song, true) })
        assertEquals(RemoteErrorCode.HOST_OFFLINE, failureOf { playlists.reorder(playlistId, listOf(song)) })
        assertEquals(RemoteErrorCode.HOST_OFFLINE, failureOf { playlists.createPlaylist("New") })
        assertTrue(transport.calls.isEmpty())

        // Reads keep working from the cache while offline.
        assertEquals(3, playlists.observePlaylistTracks(playlistId).first().size)
    }

    @Test
    fun homeStatsFollowTheHostHistoryPermission() = runBlocking<Unit> {
        connectAndSync()
        val stats = RemoteHomeStatsRepository(context)
        try {
            val shown = withTimeout(5_000) { stats.state.first { it.topSongIds.isNotEmpty() } }
            assertTrue(shown.recentSongIds.isNotEmpty())
            assertTrue(shown.recentSongIds.all { id -> dao.songsByCacheIds(deviceId, listOf(id)).isNotEmpty() })

            capabilities.value = capabilities.value.copy(history = false)
            withTimeout(5_000) { stats.state.first { it == HomeStats() } }
        } finally {
            stats.close()
        }
    }

    @Test
    fun historyDeniedByTheHostLeavesStatsEmptyWithoutCrashing() = runBlocking<Unit> {
        host.permissions = host.permissions - RemotePermission.LISTENING_HISTORY
        connectAndSync()
        assertNull(dao.stats(deviceId).first())

        val stats = RemoteHomeStatsRepository(context)
        try {
            assertEquals(HomeStats(), withTimeout(5_000) { stats.state.first() })
        } finally {
            stats.close()
        }
    }

    @Test
    fun artworkIsKeyedByDeviceRevisionAndSizeAndRevalidated() = runBlocking<Unit> {
        val ref = RemoteArtworkRef("song", songId(1), "r1")
        val base = RemoteArtworkRepository.fileName("device-a", ref, RemoteArtworkSize.SMALL)
        assertTrue(RemoteArtworkRepository.isCacheFileName(base))
        assertNotEquals(base, RemoteArtworkRepository.fileName("device-b", ref, RemoteArtworkSize.SMALL))
        assertNotEquals(base, RemoteArtworkRepository.fileName("device-a", ref.copy(revision = "r2"), RemoteArtworkSize.SMALL))
        assertNotEquals(base, RemoteArtworkRepository.fileName("device-a", ref, RemoteArtworkSize.MEDIUM))
        assertNotEquals(base, RemoteArtworkRepository.fileName("device-a", ref.copy(id = songId(2)), RemoteArtworkSize.SMALL))

        connectAndSync()
        val store = MemoryArtworkStore()
        val artwork = RemoteArtworkRepository(context, store)
        val name = RemoteArtworkRepository.fileName(deviceId, ref, RemoteArtworkSize.SMALL)

        val loaded = artwork.load(ref, RemoteArtworkSize.SMALL)
        assertEquals("memory:$name", loaded)
        assertEquals(listOf("artwork"), transport.calls)
        assertEquals(loaded, artwork.load(ref, RemoteArtworkSize.SMALL))
        val uri = RemoteMusicRepository(context).getSong(songCacheId(songId(1)))!!.artworkUri!!
        assertEquals(loaded, artwork.resolve(uri, RemoteArtworkSize.SMALL))
        assertEquals(1, transport.calls.size)

        // The cached revision differs but the image did not change: If-None-Match -> 304 reuses the file.
        val entry = dao.artworkEntry(deviceId, "song", songId(1), RemoteArtworkSize.SMALL.maxDimensionPx)!!
        dao.putArtwork(entry.copy(revision = "r0"))
        assertEquals(loaded, artwork.load(ref, RemoteArtworkSize.SMALL))
        assertEquals(2, transport.calls.size)
        assertEquals(1, store.writes)
        assertEquals("r1", dao.artworkEntry(deviceId, "song", songId(1), RemoteArtworkSize.SMALL.maxDimensionPx)!!.revision)

        // Sync invalidation (empty revision, no ETag) forces a fresh download.
        dao.putArtwork(entry.copy(revision = "", etag = null))
        assertEquals(loaded, artwork.load(ref, RemoteArtworkSize.SMALL))
        assertEquals(2, store.writes)

        // Each size is cached separately.
        artwork.load(ref, RemoteArtworkSize.MEDIUM)
        assertEquals(3, store.writes)

        // Offline: cached artwork is reused, missing artwork resolves to the placeholder.
        transport.disconnect()
        transport.calls.clear()
        assertEquals(loaded, artwork.load(ref, RemoteArtworkSize.SMALL))
        assertNull(artwork.load(RemoteArtworkRef("song", songId(2), "r1"), RemoteArtworkSize.SMALL))
        assertTrue(transport.calls.isEmpty())

        // Only files this repository creates are ever deleted.
        artwork.deleteFiles(listOf("../outside.img", "notes.txt", name))
        assertFalse(name in store.files)
        assertEquals(1, store.files.size)
        assertEquals(listOf(name), store.deleted)
    }

    @Test
    fun lyricsAreFetchedOncePerRevisionAndKeptOffline() = runBlocking<Unit> {
        connectAndSync()
        val lyrics = RemoteLyricsRepository(context)
        val plainSong = songCacheId(songId(0))
        val syncedSong = songCacheId(songId(1))
        val plain = Lyrics.Plain("Plain lyric\nSecond line")

        assertEquals(plain, (lyrics.load(plainSong, "", "", "") as InamiResult.Success).data)
        assertEquals(listOf("lyrics"), transport.calls)
        lyrics.load(plainSong, "", "", "")
        assertEquals(1, transport.calls.size)
        assertEquals(plain, lyrics.observeLyrics(plainSong).first())

        // Sync marked the cached document stale: it is fetched again.
        val row = dao.lyrics(deviceId, songId(0)).first()!!
        dao.putLyrics(row.copy(revision = -1))
        lyrics.load(plainSong, "", "", "")
        assertEquals(2, transport.calls.size)

        val synced = (lyrics.load(syncedSong, "", "", "") as InamiResult.Success).data
        assertTrue(synced is Lyrics.Synced && synced.lines.size == 2)

        transport.disconnect()
        transport.calls.clear()
        assertEquals(synced, (lyrics.load(syncedSong, "", "", "") as InamiResult.Success).data)
        assertTrue(transport.calls.isEmpty())
        assertTrue(lyrics.translate(syncedSong, "", "") is InamiResult.Error)

        val matches = RemoteMusicRepository(context).searchByLyrics("second")
        assertEquals(setOf(plainSong, syncedSong), matches.map { it.song.id }.toSet())
    }

    @Test
    fun accessWithdrawnDuringALoadNeverReturnsOrStoresSharedContent() = runBlocking<Unit> {
        connectAndSync()
        val requested = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val slow = object : RemoteTransport by transport {
            override suspend fun lyrics(songId: String): RemoteResult<RemoteLyricsDto> {
                requested.complete(Unit)
                release.await()
                return transport.lyrics(songId)
            }
        }
        val lyrics = RemoteLyricsRepository(RemoteBackendContext(deviceId, slow, cache, capabilities))

        // The host answers after lyrics sharing was switched off: nothing is returned or cached.
        val pending = async { lyrics.load(songCacheId(songId(0)), "", "", "") }
        requested.await()
        capabilities.value = capabilities.value.copy(lyrics = false)
        release.complete(Unit)
        assertEquals(RemoteErrorCode.PERMISSION_DENIED, pending.await().errorCode())
        assertNull(dao.lyrics(deviceId, songId(0)).first())
    }

    @Test
    fun artworkLoadsWaitingOnTheSameImageRecheckAccess() = runBlocking<Unit> {
        connectAndSync()
        val requested = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val slow = object : RemoteTransport by transport {
            override suspend fun artwork(
                ref: RemoteArtworkRef,
                maxDimensionPx: Int,
                ifNoneMatch: String?,
            ): RemoteResult<RemoteArtworkResponse> {
                requested.complete(Unit)
                release.await()
                return transport.artwork(ref, maxDimensionPx, ifNoneMatch)
            }
        }
        val store = MemoryArtworkStore()
        val artwork = RemoteArtworkRepository(RemoteBackendContext(deviceId, slow, cache, capabilities), store)
        val ref = RemoteArtworkRef("song", songId(1), "r1")

        val first = async { artwork.load(ref, RemoteArtworkSize.SMALL) }
        requested.await()
        // Passes the entry check, then waits for the first load of the same image.
        val second = async(start = CoroutineStart.UNDISPATCHED) { artwork.load(ref, RemoteArtworkSize.SMALL) }
        capabilities.value = capabilities.value.copy(artwork = false)
        release.complete(Unit)

        assertNull(first.await())
        assertNull(second.await())
        assertNull(dao.artworkEntry(deviceId, "song", songId(1), RemoteArtworkSize.SMALL.maxDimensionPx))
        assertTrue(store.files.isEmpty())
    }

    private class MemoryArtworkStore : RemoteArtworkFileStore {
        val files = mutableMapOf<String, ByteArray>()
        val deleted = mutableListOf<String>()
        var writes = 0

        override suspend fun exists(name: String): Boolean = name in files

        override suspend fun write(name: String, bytes: ByteArray) {
            writes++
            files[name] = bytes
        }

        override suspend fun delete(name: String) {
            deleted += name
            files.remove(name)
        }

        override fun uri(name: String): String = "memory:$name"
    }
}
