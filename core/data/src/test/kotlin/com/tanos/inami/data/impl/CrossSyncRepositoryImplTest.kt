package com.tanos.inami.data.impl

import com.tanos.inami.data.SpotifyRepository
import com.tanos.inami.data.PlaylistAccount
import com.tanos.inami.data.OnlineAccounts
import com.tanos.inami.data.PlaylistRowId
import com.tanos.inami.data.servers.MusicServerStore
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import androidx.room.Room
import com.tanos.inami.common.DistributionFeatures
import com.tanos.inami.data.CrossSyncDownloadRequest
import com.tanos.inami.data.CrossSyncMissingTrackPolicy
import com.tanos.inami.data.CrossSyncRetry
import com.tanos.inami.data.CrossSyncTrackDownloader
import com.tanos.inami.data.PendingPlaylistTrack
import com.tanos.inami.data.PlaylistChangeKind
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.YouTubeMusicConnection
import com.tanos.inami.data.YouTubeMusicRepository
import com.tanos.inami.database.InamiDatabase
import com.tanos.inami.database.SongEntity
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.StreamSource
import com.tanos.inami.model.YouTubeMusicLibrary
import com.tanos.inami.model.YouTubeMusicPlaylist
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class CrossSyncRepositoryImplTest {
    private val db = Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), InamiDatabase::class.java)
        .allowMainThreadQueries()
        .build()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val settings = MutableStateFlow(AppSettings(crossSyncEnabled = true))
    private val online = FakeYouTubeMusic()
    private val spotify = FakeSpotify()
    private val accounts = OnlineAccounts(online, spotify)
    private val downloader = FakeDownloader()
    private val settingsRepository = mockk<SettingsRepository> { every { observeSettings() } returns settings }
    private val musicServers = mockk<MusicServerStore> { every { connections } returns MutableStateFlow(emptyList()) }
    private val store = LinkedPlaylistStore(db.playlistDao(), db.songDao(), musicServers, Dispatchers.Default)
    private val playlists = PlaylistRepositoryImpl(
        context = RuntimeEnvironment.getApplication(),
        playlistDao = db.playlistDao(),
        songDao = db.songDao(),
        settingsRepository = settingsRepository,
        autoPlaylists = { mockk(relaxed = true) },
        features = DistributionFeatures(onlineMusic = true),
        linkedPlaylists = store,
        shelfStore = mockk(relaxed = true),
        songLinks = mockk(relaxed = true),
        ioDispatcher = Dispatchers.IO,
    )
    private val pusher = PlaylistChangePusher(accounts, db.playlistDao(), db.songDao(), settingsRepository, store, scope)
    private val sync = CrossSyncRepositoryImpl(
        accounts = accounts,
        playlistRepository = playlists,
        trackDownloader = downloader,
        linkedPlaylists = store,
        pusher = pusher,
        playlistDao = db.playlistDao(),
        songDao = db.songDao(),
        appScope = scope,
        ioDispatcher = Dispatchers.IO,
    )

    private val offline = PlaylistOfflineControllerImpl(
        playlistRepository = playlists,
        accounts = accounts,
        crossSyncRepository = sync,
        downloader = downloader,
        linkedPlaylists = store,
        appScope = scope,
        ioDispatcher = Dispatchers.IO,
    )

    @After
    fun tearDown() {
        // The pusher may be inside a transaction, which fails loudly once the database is closed under it.
        runBlocking { scope.coroutineContext.job.cancelAndJoin() }
        db.close()
    }

    @Test
    fun `the first sync merges both sides and removes nothing`() = run {
        val mine = song("Only Here")
        val shared = song("Shared")
        online.tracks["PL1"] = mutableListOf(track("shared00001", "Shared"), track("online00001", "Only Online"))
        online.findable += track("found000001", "Only Here")
        val playlist = linked(mine, shared)

        val report = sync.syncYouTubeMusicPlaylist(playlist).getOrThrow()

        assertEquals(listOf("shared00001", "online00001", "found000001"), online.ids("PL1"))
        assertEquals(setOf(mine, shared), memberIds(playlist).toSet())
        assertEquals(1, report.tracksPushed)
        assertEquals(mapOf("shared00001" to shared, "online00001" to null, "found000001" to mine), backing(playlist))
        assertTrue(changes(playlist).isEmpty())
    }

    @Test
    fun `songs of a removed server are not downloaded`() = run {
        val address = "inami-server://gone/song/1"
        val gone = track("online00001", "Gone").copy(sourceId = address, sourceUrl = address, backend = StreamSource.SERVER)
        val requests = listOf(CrossSyncDownloadRequest(gone, 0), CrossSyncDownloadRequest(track("online00002", "Here"), 1))
        assertEquals(listOf("online00002"), store.withoutRemovedServers(requests).map { it.track.sourceId })

        val playlist = playlists.createPlaylist("Mix")
        playlists.addResolvedOnlineTracks(playlist, listOf(gone))
        val message = scope.async(start = CoroutineStart.UNDISPATCHED) { offline.messages.first() }
        offline.setKeepOffline(playlist, enabled = true)
        assertEquals("The songs that aren't on this phone are from a server you removed.", withTimeout(5_000) { message.await() })
    }

    @Test
    fun `an added song is here at once and is appended online once`() = run {
        online.tracks["PL1"] = mutableListOf(track("online00001", "Only Online"))
        val playlist = linked()
        sync.syncYouTubeMusicPlaylist(playlist).getOrThrow()
        val added = song("New Song")
        online.findable += track("found000001", "New Song")

        playlists.addToPlaylist(playlist, listOf(added))
        assertEquals(listOf(added), memberIds(playlist))

        eventually { online.ids("PL1") == listOf("online00001", "found000001") && changes(playlist).isEmpty() }
        assertEquals(added, backing(playlist)["found000001"])
        sync.syncYouTubeMusicPlaylist(playlist).getOrThrow()
        assertEquals(listOf("online00001", "found000001"), online.ids("PL1"))
    }

    @Test
    fun `a song that exists online only as a video is found, and one that doesn't is reported`() = run {
        val playlist = linked()
        sync.syncYouTubeMusicPlaylist(playlist).getOrThrow()
        online.findable += track("video000001", "Only A Video")
        online.videoOnly += "video000001"

        playlists.addToPlaylist(playlist, listOf(song("Only A Video"), song("Nowhere")))

        eventually { online.ids("PL1") == listOf("video000001") && changes(playlist).size == 1 }
        assertEquals(PlaylistChangeKind.NOT_FOUND_ONLINE, changes(playlist).single().kind)
    }

    @Test
    fun `a failed upload says why and a retry sends it`() = run {
        val playlist = linked()
        sync.syncYouTubeMusicPlaylist(playlist).getOrThrow()
        online.findable += track("found000001", "New Song")
        online.addFailure = "No connection"
        playlists.addToPlaylist(playlist, listOf(song("New Song")))
        eventually { changes(playlist).singleOrNull()?.kind == PlaylistChangeKind.UPLOAD_FAILED }
        assertTrue(changes(playlist).single().errorReason != null)

        online.addFailure = null
        sync.retryChanges(playlist)

        eventually { online.ids("PL1") == listOf("found000001") && changes(playlist).isEmpty() }
    }

    @Test
    fun `changes wait while sync is off and go out when it is on again`() = run {
        val playlist = linked()
        sync.syncYouTubeMusicPlaylist(playlist).getOrThrow()
        settings.value = settings.value.copy(crossSyncEnabled = false)
        online.findable += track("found000001", "New Song")
        playlists.addToPlaylist(playlist, listOf(song("New Song")))
        kotlinx.coroutines.delay(1_000)
        assertTrue(online.ids("PL1").isEmpty())

        settings.value = settings.value.copy(crossSyncEnabled = true)

        eventually { online.ids("PL1") == listOf("found000001") }
    }

    @Test
    fun `a song removed online stays here until the user decides`() = run {
        val shared = song("Shared")
        online.tracks["PL1"] = mutableListOf(track("shared00001", "Shared"))
        val playlist = linked(shared)
        sync.syncYouTubeMusicPlaylist(playlist).getOrThrow()

        online.tracks.getValue("PL1").clear()
        sync.syncYouTubeMusicPlaylist(playlist).getOrThrow()
        assertEquals(listOf(shared), memberIds(playlist))
        assertEquals(PlaylistChangeKind.REMOVED_ONLINE, changes(playlist).single().kind)
        assertTrue(online.ids("PL1").isEmpty())

        sync.settleRemovedOnline(playlist, removeHere = true)
        eventually { memberIds(playlist).isEmpty() && changes(playlist).isEmpty() }
    }

    @Test
    fun `keeping a song that was removed online never uploads it again`() = run {
        val shared = song("Shared")
        online.findable += track("shared00001", "Shared")
        online.tracks["PL1"] = mutableListOf(track("shared00001", "Shared"))
        val playlist = linked(shared)
        sync.syncYouTubeMusicPlaylist(playlist).getOrThrow()
        online.tracks.getValue("PL1").clear()
        sync.syncYouTubeMusicPlaylist(playlist).getOrThrow()

        assertEquals(PlaylistChangeKind.REMOVED_ONLINE, changes(playlist).single().kind)
        sync.settleRemovedOnline(playlist, removeHere = false)
        eventually { changes(playlist).isEmpty() }
        sync.syncYouTubeMusicPlaylist(playlist).getOrThrow()

        assertEquals(listOf(shared), memberIds(playlist))
        assertTrue(online.ids("PL1").isEmpty())
    }

    @Test
    fun `removing a synced song removes it online too`() = run {
        val shared = song("Shared")
        online.tracks["PL1"] = mutableListOf(track("shared00001", "Shared"), track("online00001", "Only Online"))
        val playlist = linked(shared)
        sync.syncYouTubeMusicPlaylist(playlist).getOrThrow()

        playlists.removeFromPlaylist(playlist, shared)

        eventually { online.ids("PL1") == listOf("online00001") && changes(playlist).isEmpty() }
        assertEquals(setOf("online00001"), backing(playlist).keys)
    }

    @Test
    fun `an online list that lags behind changes nothing here`() = run {
        val kept = track("shared00001", "Shared")
        online.tracks["PL1"] = mutableListOf(kept)
        val playlist = linked(song("Shared"))
        sync.syncYouTubeMusicPlaylist(playlist).getOrThrow()
        val added = song("New Song")
        online.findable += track("found000001", "New Song")
        playlists.addToPlaylist(playlist, listOf(added))
        playlists.removeOnlineTracks(playlist, setOf("shared00001"))
        eventually { online.ids("PL1") == listOf("found000001") && changes(playlist).isEmpty() }

        online.tracks["PL1"] = mutableListOf(kept)
        sync.syncYouTubeMusicPlaylist(playlist).getOrThrow()

        assertEquals(listOf(added), memberIds(playlist))
        assertEquals(mapOf<String, Long?>("found000001" to added), backing(playlist))
        assertTrue(changes(playlist).isEmpty())
    }

    @Test
    fun `keeping offline queues only songs without a file`() = run {
        val owned = song("Shared")
        online.tracks["PL1"] = mutableListOf(track("shared00001", "Shared"), track("online00001", "Only Online"))
        val playlist = linked(policy = CrossSyncMissingTrackPolicy.DOWNLOAD_AND_ADD)

        val report = sync.syncYouTubeMusicPlaylist(playlist).getOrThrow()

        assertEquals(listOf("online00001"), downloader.queued)
        assertEquals(1, report.downloadsQueued)
        assertEquals(1, report.tracksMatched)
        assertEquals(listOf(owned), memberIds(playlist))
    }

    @Test
    fun `a blocked download pauses with its reason`() = run {
        online.tracks["PL1"] = mutableListOf(track("online00001", "Only Online"))
        downloader.blocked = "Choose a download folder"
        val playlist = linked(policy = CrossSyncMissingTrackPolicy.DOWNLOAD_AND_ADD)

        val report = sync.syncYouTubeMusicPlaylist(playlist).getOrThrow()

        assertTrue(downloader.queued.isEmpty())
        assertEquals(1, report.downloadsPaused)
        assertEquals("Choose a download folder", report.downloadsPausedReason)
    }

    @Test
    fun `a downloaded song is linked to its online row and becomes online again without its file`() = run {
        online.tracks["PL1"] = mutableListOf(track("online00001", "Only Online"))
        val playlist = linked()
        sync.syncYouTubeMusicPlaylist(playlist).getOrThrow()
        val file = song("Only Online")
        playlists.recordPendingCrossSyncDownload(playlist, CrossSyncDownloadRequest(track("online00001", "Only Online"), 0), "d1")

        assertTrue(playlists.replacePendingCrossSyncDownload(playlist, "online00001", file, "d1"))
        assertEquals(file, backing(playlist)["online00001"])
        assertTrue(store.missingFiles(playlist).isEmpty())

        db.songDao().update(db.songDao().getByIds(listOf(file)).single().copy(isUnavailable = true))
        assertEquals(setOf(file), playlists.observeUnavailableSongIds(playlist).first())
        assertEquals(listOf("online00001"), store.missingFiles(playlist).map { it.track.sourceId })
        assertEquals(listOf("online00001"), online.ids("PL1"))
    }

    @Test
    fun `a playlist of someone else only comes in`() = run {
        online.library = YouTubeMusicLibrary(emptyList())
        online.tracks["PL1"] = mutableListOf(track("online00001", "Only Online"))
        online.findable += track("found000001", "Only Here")
        val playlist = linked(song("Only Here"))

        sync.syncYouTubeMusicPlaylist(playlist).getOrThrow()

        assertEquals(listOf("online00001"), online.ids("PL1"))
        assertTrue(playlists.crossSyncLinks().single().followOnly)
        assertTrue(changes(playlist).isEmpty())
    }

    @Test
    fun `unlinking keeps the online songs`() = run {
        online.tracks["PL1"] = mutableListOf(track("online00001", "Only Online"))
        val playlist = linked()
        sync.syncYouTubeMusicPlaylist(playlist).getOrThrow()

        playlists.unlinkYouTubeMusicPlaylist(playlist)

        assertEquals(setOf("online00001"), backing(playlist).keys)
        assertTrue(playlists.crossSyncLinks().isEmpty())
    }

    @Test
    fun `a playlist that cannot load keeps its songs and reports why`() = run {
        val mine = song("Only Here")
        val playlist = linked(mine)
        online.loadFailure = "offline"

        assertTrue(sync.syncYouTubeMusicPlaylist(playlist).isFailure)

        assertTrue(playlist in sync.status.value.failures)
        assertEquals(listOf(mine), memberIds(playlist))
        online.loadFailure = null
        sync.syncYouTubeMusicPlaylist(playlist).getOrThrow()
        assertNull(sync.status.value.failures[playlist])
    }

    @Test
    fun `an online playlist becomes a local one that downloads what is missing`() = run {
        val owned = song("Shared")
        online.tracks["PL1"] = mutableListOf(track("shared00001", "Shared"), track("online00001", "Only Online"))

        offline.keepOffline(YouTubeMusicPlaylist(id = "PL1", title = "Online"))
        eventually { downloader.queued == listOf("online00001") }

        val link = playlists.crossSyncLinks().single()
        assertTrue(link.keepsOffline && !link.autoLinked)
        assertEquals(listOf(owned), memberIds(link.localPlaylistId))
        assertEquals(listOf("shared00001", "online00001"), online.ids("PL1"))
    }

    @Test
    fun `one download from an online playlist leaves the rest online`() = run {
        val tracks = listOf(track("online00001", "First"), track("online00002", "Second"))
        online.tracks["PL1"] = tracks.toMutableList()

        offline.download(YouTubeMusicPlaylist(id = "PL1", title = "Online"), tracks.take(1))
        eventually { downloader.queued == listOf("online00001") }

        val link = playlists.crossSyncLinks().single()
        assertTrue(link.autoLinked && !link.keepsOffline)
        assertEquals(mapOf("online00001" to null, "online00002" to null), backing(link.localPlaylistId))
    }

    @Test
    fun `nothing is created when downloads can't start`() = run {
        downloader.blocked = "Choose a download folder"
        val said = scope.async(start = CoroutineStart.UNDISPATCHED) { offline.messages.first() }

        offline.keepOffline(YouTubeMusicPlaylist(id = "PL1", title = "Online"))

        assertEquals("Choose a download folder", said.await())
        assertTrue(playlists.crossSyncLinks().isEmpty())
    }

    @Test
    fun `a synced online playlist follows every change made online without asking`() = run {
        listOf("First", "Second", "Third").forEach { song(it) }
        online.tracks["PL1"] = mutableListOf(track("id000000001", "First"), track("id000000002", "Second"), track("id000000003", "Third"))
        val id = offline.keepSynced(YouTubeMusicPlaylist(id = "PL1", title = "Online")).getOrThrow()
        eventually { memberIds(id).size == 3 && id !in sync.status.value.syncing }
        assertTrue(playlists.crossSyncLinks().single().let { it.synced && it.fromYouTubeMusic && it.editsOnline })

        val before = memberIds(id)
        online.tracks["PL1"] = mutableListOf(track("id000000003", "Third"), track("id000000001", "First"))
        online.library = YouTubeMusicLibrary(listOf(YouTubeMusicPlaylist(id = "PL1", title = "New name")))
        sync.syncYouTubeMusicPlaylist(id).getOrThrow()

        assertEquals(listOf(before[2], before[0]), memberIds(id))
        assertTrue(changes(id).isEmpty())
        assertEquals("New name", playlists.observePlaylist(id).first()?.name)
    }

    @Test
    fun `a new name and order go online and a lagging list does not undo them`() = run {
        val first = song("First")
        val stale = mutableListOf(track("id000000001", "First"), track("id000000002", "Second"), track("id000000003", "Third"))
        online.tracks["PL1"] = stale.toMutableList()
        val id = offline.keepSynced(YouTubeMusicPlaylist(id = "PL1", title = "Online")).getOrThrow()
        eventually { backing(id)["id000000001"] == first && id !in sync.status.value.syncing }

        playlists.renamePlaylist(id, "Mine now")
        playlists.reorderRows(
            id,
            listOf(PlaylistRowId(trackId = "id000000003"), PlaylistRowId(songId = first), PlaylistRowId(trackId = "id000000002")),
        )
        val wanted = listOf("id000000003", "id000000001", "id000000002")
        eventually { online.ids("PL1") == wanted && online.names["PL1"] == "Mine now" }
        eventually { db.playlistDao().youtubeMusicLink(id)!!.let { it.orderChangedAtMs == 0L && it.nameChangedAtMs == 0L } }

        online.tracks["PL1"] = stale
        sync.syncYouTubeMusicPlaylist(id).getOrThrow()

        assertEquals(wanted, backing(id).keys.toList())
        assertEquals("Mine now", playlists.observePlaylist(id).first()?.name)
    }

    @Test
    fun `a local copy keeps its songs, forgets the online playlist and can sync again`() = run {
        online.tracks["PL1"] = mutableListOf(track("id000000001", "First"), track("id000000002", "Second"))
        val id = offline.makeLocalCopy(YouTubeMusicPlaylist(id = "PL1", title = "Online")).getOrThrow()

        assertTrue(playlists.crossSyncLinks().isEmpty())
        assertEquals(2, backing(id).size)
        assertEquals(mapOf(id to "PL1"), playlists.observeOnlineCopies().first())

        playlists.linkYouTubeMusicPlaylist(id, "PL1", CrossSyncMissingTrackPolicy.SHOW_ONLINE)
        assertTrue(playlists.crossSyncLinks().single().fromYouTubeMusic)
        assertTrue(playlists.observeOnlineCopies().first().isEmpty())
    }

    @Test
    fun `a local copy plays the songs that are on the phone from their files`() = run {
        val mine = song("Shared")
        spotify.tracks[SPOTIFY_PLAYLIST] = mutableListOf(spotifyTrack("a", "Shared"), spotifyTrack("b", "Only Online"))

        val id = offline.makeLocalCopy(YouTubeMusicPlaylist(id = SPOTIFY_PLAYLIST, title = "Online")).getOrThrow()

        assertEquals(mapOf("spotify:track:a" to mine, "spotify:track:b" to null), backing(id))
    }

    @Test
    fun `downloading keeps a synced playlist the YouTube Music one until syncing stops`() = run {
        online.tracks["PL1"] = mutableListOf(track("id000000001", "First"))
        val id = offline.keepSynced(YouTubeMusicPlaylist(id = "PL1", title = "Online")).getOrThrow()

        offline.setKeepOffline(id, enabled = true)
        eventually { downloader.queued.isNotEmpty() }
        assertTrue(playlists.crossSyncLinks().single().let { it.fromYouTubeMusic && it.synced && it.keepsOffline })

        playlists.unlinkYouTubeMusicPlaylist(id)
        assertTrue(playlists.crossSyncLinks().isEmpty())
        assertEquals(setOf(id), playlists.observeOnlineCopies().first().keys)
    }

    @Test
    fun `an online playlist that cannot load leaves nothing behind`() = run {
        online.loadFailure = "offline"
        assertTrue(offline.makeLocalCopy(YouTubeMusicPlaylist(id = "PL1", title = "Online")).isFailure)
        assertTrue(playlists.observePlaylists().first().isEmpty())
    }

    @Test
    fun `a playlist syncs with Spotify the same way and asks only that account`() = run {
        val mine = song("Only Here")
        spotify.tracks[SPOTIFY_PLAYLIST] = mutableListOf(spotifyTrack("a", "Shared"))
        spotify.findable += spotifyTrack("b", "Only Here")
        online.findable += track("found000001", "Only Here")
        val shared = song("Shared")
        val playlist = linked(mine, shared, remote = SPOTIFY_PLAYLIST)

        sync.syncYouTubeMusic().getOrThrow()

        assertEquals(listOf("spotify:track:a", "spotify:track:b"), spotify.ids(SPOTIFY_PLAYLIST))
        assertEquals(mapOf("spotify:track:a" to shared, "spotify:track:b" to mine), backing(playlist))
        assertEquals(0, online.refreshes)
        assertTrue(online.ids("PL1").isEmpty())
    }

    @Test
    fun `a song from the other service goes online as its own recording there`() = run {
        val toSpotify = linked(remote = SPOTIFY_PLAYLIST)
        sync.syncYouTubeMusicPlaylist(toSpotify).getOrThrow()
        spotify.findable += spotifyTrack("b", "New Song")

        playlists.addResolvedOnlineTracks(toSpotify, listOf(track("video000001", "New Song")))
        eventually { spotify.ids(SPOTIFY_PLAYLIST) == listOf("spotify:track:b") && changes(toSpotify).isEmpty() }
        assertEquals(setOf("spotify:track:b"), backing(toSpotify).keys)

        val toYouTube = linked()
        sync.syncYouTubeMusicPlaylist(toYouTube).getOrThrow()
        online.findable += track("found000001", "Second Song")
        playlists.addResolvedOnlineTracks(toYouTube, listOf(spotifyTrack("c", "Second Song")))
        eventually { online.ids("PL1") == listOf("found000001") && changes(toYouTube).isEmpty() }
        assertEquals(setOf("found000001"), backing(toYouTube).keys)
    }

    @Test
    fun `a shared playlist takes songs, and a new name for it stays on this phone`() = run {
        spotify.library = YouTubeMusicLibrary(listOf(YouTubeMusicPlaylist(SPOTIFY_PLAYLIST, "Theirs", isOwn = false)))
        spotify.tracks[SPOTIFY_PLAYLIST] = mutableListOf(spotifyTrack("a", "First"))
        val id = offline.keepSynced(spotify.library.playlists.single()).getOrThrow()
        eventually { backing(id).size == 1 && id !in sync.status.value.syncing }

        playlists.renamePlaylist(id, "Mine")
        eventually { db.playlistDao().youtubeMusicLink(id)!!.nameChangedAtMs == 0L }
        sync.syncYouTubeMusicPlaylist(id).getOrThrow()

        assertTrue(spotify.names.isEmpty())
        assertEquals("Mine", playlists.observePlaylist(id).first()?.name)
    }

    @Test
    fun `a Spotify playlist that may not be edited only comes in`() = run {
        spotify.library = YouTubeMusicLibrary(listOf(YouTubeMusicPlaylist(SPOTIFY_PLAYLIST, "Theirs", canEdit = false, isOwn = false)))
        spotify.tracks[SPOTIFY_PLAYLIST] = mutableListOf(spotifyTrack("a", "First"))
        val id = linked(song("Only Here"), remote = SPOTIFY_PLAYLIST)
        spotify.findable += spotifyTrack("b", "Only Here")
        sync.syncYouTubeMusicPlaylist(id).getOrThrow()
        assertEquals(listOf("spotify:track:a"), spotify.ids(SPOTIFY_PLAYLIST))
    }

    private fun run(block: suspend () -> Unit) = runBlocking { withTimeout(20_000) { block() } }

    private suspend fun eventually(condition: suspend () -> Boolean) = withTimeout(8_000) {
        while (!condition()) kotlinx.coroutines.delay(25)
    }

    private suspend fun linked(
        vararg songs: Long,
        policy: CrossSyncMissingTrackPolicy = CrossSyncMissingTrackPolicy.SHOW_ONLINE,
        remote: String = "PL1",
    ): Long {
        val id = playlists.createPlaylist("Mine")
        playlists.addToPlaylist(id, songs.toList())
        playlists.linkYouTubeMusicPlaylist(id, remote, policy)
        return id
    }

    private suspend fun song(title: String): Long = db.songDao().insert(
        SongEntity(
            mediaUri = "content://music/$title.mp3",
            displayName = "$title.mp3",
            title = title,
            artist = "Artist",
            album = "Album",
            durationMs = 200_000,
        ),
    )

    private suspend fun memberIds(playlistId: Long) = playlists.observePlaylistTracks(playlistId).first().map { it.id }

    private suspend fun backing(playlistId: Long): Map<String, Long?> =
        playlists.observeOnlineRows(playlistId).first().associate { it.track.sourceId to it.localSongId }

    private suspend fun changes(playlistId: Long) =
        playlists.observePlaylistChanges().first().filter { it.playlistId == playlistId }
}

private fun track(id: String, title: String) = RemoteTrack(
    sourceId = id,
    sourceUrl = "https://music.youtube.com/watch?v=$id",
    title = title,
    artist = "Artist",
    durationMs = 200_000,
    backend = StreamSource.NEWPIPE,
)

private class FakeDownloader : CrossSyncTrackDownloader {
    val queued = java.util.concurrent.CopyOnWriteArrayList<String>()
    var blocked: String? = null

    override suspend fun downloadBlockedReason() = blocked
    override suspend fun enqueue(playlistId: Long, requests: List<CrossSyncDownloadRequest>): Int {
        queued += requests.map { it.track.sourceId }
        return requests.size
    }
    override suspend fun retry(pending: PendingPlaylistTrack, retry: CrossSyncRetry) = false
    override suspend fun remove(pending: PendingPlaylistTrack) = Unit
}

private abstract class FakeAccount(first: YouTubeMusicPlaylist) : PlaylistAccount {
    val tracks = java.util.concurrent.ConcurrentHashMap<String, MutableList<RemoteTrack>>()
    val findable = java.util.concurrent.CopyOnWriteArrayList<RemoteTrack>()
    @Volatile var addFailure: String? = null
    @Volatile var loadFailure: String? = null
    @Volatile var refreshes = 0
    var library = YouTubeMusicLibrary(listOf(first))
        set(value) {
            field = value
            connection.value = YouTubeMusicConnection.Connected(value)
        }
    final override val connection = MutableStateFlow<YouTubeMusicConnection>(YouTubeMusicConnection.Connected(library))

    fun ids(playlistId: String): List<String> = synchronized(tracks) { tracks[playlistId].orEmpty().map { it.sourceId } }

    override suspend fun connect(cookieText: String) = Result.success(library)
    override suspend fun refreshLibrary() = Result.success(library).also { refreshes++ }
    override suspend fun playlistTracks(playlistId: String, preferCache: Boolean): Result<List<RemoteTrack>> =
        loadFailure?.let { Result.failure(IllegalStateException(it)) }
            ?: Result.success(synchronized(tracks) { tracks[playlistId].orEmpty().toList() })
    override suspend fun playlistMetadata(playlistId: String) = Result.success(library.playlists.first())
    override suspend fun addToPlaylist(remotePlaylistId: String, trackIds: List<String>): Result<Map<String, String>> {
        addFailure?.let { return Result.failure(IllegalStateException(it)) }
        synchronized(tracks) {
            tracks.getOrPut(remotePlaylistId) { mutableListOf() } +=
                trackIds.map { id -> findable.firstOrNull { it.sourceId == id } ?: track(id, id) }
        }
        return Result.success(trackIds.associateWith { "set-$it" })
    }
    override suspend fun removeFromPlaylist(remotePlaylistId: String, trackIds: Set<String>): Result<Unit> {
        synchronized(tracks) { tracks[remotePlaylistId]?.removeAll { it.sourceId in trackIds } }
        return Result.success(Unit)
    }
    val names = java.util.concurrent.ConcurrentHashMap<String, String>()
    override suspend fun renamePlaylist(remotePlaylistId: String, title: String): Result<Unit> {
        names[remotePlaylistId] = title
        return Result.success(Unit)
    }
    override suspend fun reorderPlaylist(remotePlaylistId: String, trackIds: List<String>): Result<Unit> {
        synchronized(tracks) { tracks[remotePlaylistId]?.sortBy { trackIds.indexOf(it.sourceId) } }
        return Result.success(Unit)
    }
    override suspend fun disconnect() = Unit
}

private class FakeSpotify : FakeAccount(YouTubeMusicPlaylist(id = SPOTIFY_PLAYLIST, title = "On Spotify")), SpotifyRepository {
    override suspend fun findRecording(title: String, artist: String, durationMs: Long) =
        Result.success(findable.firstOrNull { it.title == title && it.artist == artist })
}

private class FakeYouTubeMusic : FakeAccount(YouTubeMusicPlaylist(id = "PL1", title = "Online")), YouTubeMusicRepository {
    val videoOnly = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()

    override suspend fun warmPlaylistTracksCache() = Unit
    override suspend fun onStreamingEngineState(enabled: Boolean) = Unit
    override suspend fun searchTracks(query: String, videos: Boolean): Result<List<RemoteTrack>> {
        val hits = findable.filter { query == "${it.artist} ${it.title}" && (it.sourceId in videoOnly) == videos }
        return Result.success(listOf(track("other000001", "Another Song Entirely")) + hits)
    }
    override suspend fun diagnosticReport() = "{}"
}

private const val SPOTIFY_PLAYLIST = "spotify:playlist:P1"

private fun spotifyTrack(id: String, title: String) =
    track(id, title).copy(sourceId = "spotify:track:$id", sourceUrl = "https://open.spotify.com/track/$id", namedByCatalog = true)
