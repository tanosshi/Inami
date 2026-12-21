package com.tanos.inami.data.impl

import com.tanos.inami.data.PlaylistRepository
import com.tanos.inami.data.CrossSyncPlaylistLink
import com.tanos.inami.data.CrossSyncTrackDownloader
import com.tanos.inami.data.CrossSyncPrimary
import com.tanos.inami.data.CrossSyncMissingTrackPolicy
import com.tanos.inami.data.CrossSyncDownloadRequest
import com.tanos.inami.data.CrossSyncRetry
import com.tanos.inami.data.PendingCrossSyncState
import com.tanos.inami.data.PendingPlaylistTrack
import com.tanos.inami.data.YouTubeMusicConnection
import com.tanos.inami.data.YouTubeMusicRepository
import com.tanos.inami.model.CrossSyncMethod
import com.tanos.inami.model.CrossSyncStrategy
import com.tanos.inami.model.Playlist
import com.tanos.inami.model.PlaylistImportItem
import com.tanos.inami.model.PlaylistImportLog
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.Song
import com.tanos.inami.model.StreamSource
import com.tanos.inami.model.YouTubeMusicLibrary
import com.tanos.inami.model.YouTubeMusicPlaylist
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CrossSyncRepositoryImplTest {
    @Test
    fun `sync updates linked playlists and distinguishes their first load`() = runTest {
        val youtube = FakeYouTubeMusicRepository()
        val playlists = FakePlaylistRepository()
        val repository = CrossSyncRepositoryImpl(youtube, playlists, FakeTrackDownloader())

        val report = repository.syncYouTubeMusic(CrossSyncStrategy.MAIN_SOURCE).getOrThrow()

        assertEquals(2, report.playlistsSynced)
        assertEquals(2, report.tracksMatched)
        assertEquals(1, report.tracksNotFound)
        assertEquals(0, report.playlistsFailed)
        assertEquals(listOf(1L, 2L), playlists.syncedPlaylistIds)
        assertTrue(playlists.replaceExisting.all { it })
        assertEquals(listOf(true, false), playlists.firstSync)
        assertEquals(listOf(true, false), playlists.remoteFirstLoad)
        assertTrue(playlists.contents.all { it.startsWith("#EXTM3U") })
    }

    @Test
    fun `playlist sync only updates the requested link`() = runTest {
        val youtube = FakeYouTubeMusicRepository()
        val playlists = FakePlaylistRepository()
        val repository = CrossSyncRepositoryImpl(youtube, playlists, FakeTrackDownloader())

        val report = repository.syncYouTubeMusicPlaylist(
            localPlaylistId = 2,
            strategy = CrossSyncStrategy.MAIN_SOURCE,
        ).getOrThrow()

        assertEquals(1, report.playlistsSynced)
        assertEquals(listOf(2L), playlists.syncedPlaylistIds)
    }

    @Test
    fun `youtube primary mirrors locally and queues unmatched downloads`() = runTest {
        val link = CrossSyncPlaylistLink(
            localPlaylistId = 1,
            remotePlaylistId = "PL1",
            createdAtSec = 1,
            primary = CrossSyncPrimary.YOUTUBE_MUSIC,
            missingTrackPolicy = CrossSyncMissingTrackPolicy.DOWNLOAD_AND_ADD,
        )
        val playlists = FakePlaylistRepository(listOf(link))
        val downloader = FakeTrackDownloader()

        val report = CrossSyncRepositoryImpl(
            FakeYouTubeMusicRepository(),
            playlists,
            downloader,
        ).syncYouTubeMusic().getOrThrow()

        assertTrue(playlists.replaceExisting.single())
        assertEquals(1, report.downloadsQueued)
        assertEquals(1, downloader.queued)
    }

    @Test
    fun `missing downloads pause with one reason when downloads cannot start`() = runTest {
        val links = listOf(1L, 2L).map { id ->
            CrossSyncPlaylistLink(
                localPlaylistId = id,
                remotePlaylistId = "PL$id",
                createdAtSec = 1,
                primary = CrossSyncPrimary.YOUTUBE_MUSIC,
                missingTrackPolicy = CrossSyncMissingTrackPolicy.DOWNLOAD_AND_ADD,
            )
        }
        val downloader = FakeTrackDownloader(blockedReason = "Choose a download folder")

        val report = CrossSyncRepositoryImpl(
            FakeYouTubeMusicRepository(),
            FakePlaylistRepository(links),
            downloader,
        ).syncYouTubeMusic().getOrThrow()

        assertEquals(0, downloader.queued)
        assertEquals(1, downloader.blockChecks)
        assertEquals(0, report.downloadsQueued)
        assertEquals(2, report.playlistsSynced)
        assertTrue(report.downloadsPaused > 0)
        assertEquals("Choose a download folder", report.downloadsPausedReason)
    }

    @Test
    fun `local primary pushes missing songs using stored ids with method A`() = runTest {
        val link = CrossSyncPlaylistLink(
            localPlaylistId = 1,
            remotePlaylistId = "PL1",
            createdAtSec = 1,
            primary = CrossSyncPrimary.LOCAL,
        )
        val songs = listOf(
            song(1, "https://music.youtube.com/watch?v=video-PL1"),
            song(2, "https://music.youtube.com/watch?v=newVid"),
            song(3, "https://music.youtube.com/watch?v=anotherVid"),
        )
        val youtube = FakeYouTubeMusicRepository()
        val playlists = FakePlaylistRepository(listOf(link), mapOf(1L to songs))

        val report = CrossSyncRepositoryImpl(youtube, playlists, FakeTrackDownloader())
            .syncYouTubeMusic(CrossSyncStrategy.MAIN_SOURCE, CrossSyncMethod.METHOD_A)
            .getOrThrow()

        assertEquals(listOf("newVid", "anotherVid"), youtube.addedVideoIds)
        assertEquals(2, report.tracksPushed)
    }

    @Test
    fun `local primary re-searches for a match with method B`() = runTest {
        val link = CrossSyncPlaylistLink(
            localPlaylistId = 1,
            remotePlaylistId = "PL1",
            createdAtSec = 1,
            primary = CrossSyncPrimary.LOCAL,
        )
        val songs = listOf(
            song(2, "https://music.youtube.com/watch?v=staleVid", title = "Title", artist = "Artist"),
        )
        val searchHit = RemoteTrack(
            sourceId = "freshVid",
            sourceUrl = "https://music.youtube.com/watch?v=freshVid",
            title = "Title",
            artist = "Artist",
            backend = StreamSource.NEWPIPE,
        )
        val youtube = FakeYouTubeMusicRepository(mapOf("Artist Title" to searchHit))
        val playlists = FakePlaylistRepository(listOf(link), mapOf(1L to songs))

        CrossSyncRepositoryImpl(youtube, playlists, FakeTrackDownloader())
            .syncYouTubeMusic(CrossSyncStrategy.MAIN_SOURCE, CrossSyncMethod.METHOD_B)
            .getOrThrow()

        assertEquals(listOf("freshVid"), youtube.addedVideoIds)
    }

    @Test
    fun `merge strategy adds both ways and removes nothing`() = runTest {
        val link = CrossSyncPlaylistLink(
            localPlaylistId = 1,
            remotePlaylistId = "PL1",
            createdAtSec = 1,
            primary = CrossSyncPrimary.YOUTUBE_MUSIC,
        )
        val songs = listOf(song(1, "https://music.youtube.com/watch?v=localOnly"))
        val youtube = FakeYouTubeMusicRepository()
        val playlists = FakePlaylistRepository(listOf(link), mapOf(1L to songs))

        val report = CrossSyncRepositoryImpl(youtube, playlists, FakeTrackDownloader())
            .syncYouTubeMusic(CrossSyncStrategy.ADDED_DATE, CrossSyncMethod.METHOD_A)
            .getOrThrow()

        assertEquals(listOf("localOnly"), youtube.addedVideoIds)
        assertEquals(listOf(false), playlists.replaceExisting)
        assertEquals(1, report.playlistsSynced)
    }
}

private fun song(
    id: Long,
    streamUrl: String,
    title: String = "T$id",
    artist: String = "A$id",
) = Song(
    id = id,
    title = title,
    artist = artist,
    album = "Album",
    durationMs = 1_000,
    sourceUri = "file://song-$id",
    streamSourceUrl = streamUrl,
)

private class FakeTrackDownloader(private val blockedReason: String? = null) : CrossSyncTrackDownloader {
    var queued = 0
    var blockChecks = 0

    override suspend fun downloadBlockedReason(): String? = blockedReason.also { blockChecks++ }
    override suspend fun enqueue(playlistId: Long, requests: List<CrossSyncDownloadRequest>): Int =
        requests.size.also { queued += it }

    override suspend fun retry(pending: PendingPlaylistTrack, retry: CrossSyncRetry) = false

    override suspend fun remove(pending: PendingPlaylistTrack) = Unit
}

private class FakeYouTubeMusicRepository(
    private val searchResults: Map<String, RemoteTrack> = emptyMap(),
) : YouTubeMusicRepository {
    val addedVideoIds = mutableListOf<String>()
    private val library = YouTubeMusicLibrary(
        playlists = listOf(
            YouTubeMusicPlaylist(id = "PL1", title = "First"),
            YouTubeMusicPlaylist(id = "PL2", title = "Second"),
        ),
    )
    override val connection = MutableStateFlow<YouTubeMusicConnection>(
        YouTubeMusicConnection.Connected(library),
    )

    override suspend fun connect(cookieText: String) = Result.success(library)
    override suspend fun refreshLibrary() = Result.success(library)
    override suspend fun warmPlaylistTracksCache() = Unit
    override suspend fun onStreamingEngineState(enabled: Boolean) = Unit
    override suspend fun playlistMetadata(playlistId: String) = Result.success(
        library.playlists.firstOrNull { it.id == playlistId }
            ?: YouTubeMusicPlaylist(id = playlistId, title = "Playlist $playlistId"),
    )
    override suspend fun playlistTracks(playlistId: String, preferCache: Boolean) = Result.success(
        listOf(
            RemoteTrack(
                sourceId = "video-$playlistId",
                sourceUrl = "https://music.youtube.com/watch?v=video-$playlistId",
                title = "Song $playlistId",
                artist = "Artist",
                durationMs = 123_000,
                backend = StreamSource.NEWPIPE,
            ),
        ),
    )
    override suspend fun searchTrack(query: String) = Result.success(searchResults[query])
    override suspend fun addToPlaylist(remotePlaylistId: String, videoIds: List<String>): Result<Map<String, String>> {
        addedVideoIds += videoIds
        return Result.success(videoIds.associateWith { "set-$it" })
    }
    override suspend fun removeFromPlaylist(
        remotePlaylistId: String,
        setVideoIdByVideoId: Map<String, String>,
    ) = Result.success(setVideoIdByVideoId.size)
    override suspend fun diagnosticReport() = "{}"
    override suspend fun disconnect() = Unit
}

private class FakePlaylistRepository(
    initialLinks: List<CrossSyncPlaylistLink> = listOf(
        CrossSyncPlaylistLink(1L, "PL1", 1L),
        CrossSyncPlaylistLink(2L, "PL2", 1L, lastSyncedAtSec = 2L),
    ),
    private val localTracks: Map<Long, List<Song>> = emptyMap(),
) : PlaylistRepository {
    val syncedPlaylistIds = mutableListOf<Long>()
    val contents = mutableListOf<String>()
    val replaceExisting = mutableListOf<Boolean>()
    val firstSync = mutableListOf<Boolean>()
    val remoteFirstLoad = mutableListOf<Boolean>()
    private val links = initialLinks.toMutableList()

    override fun observePlaylists() = flowOf(emptyList<Playlist>())
    override fun observePlaylist(playlistId: Long) = flowOf<Playlist?>(null)
    override fun observePlaylistTracks(playlistId: Long) = flowOf(localTracks[playlistId] ?: emptyList())
    override fun observeCrossSyncLinks() = flowOf(links)
    override fun observeCrossSyncOnlineTracks(localPlaylistId: Long) = flowOf(emptyList<RemoteTrack>())
    override fun observePendingCrossSyncDownloads(playlistId: Long) = flowOf(emptyList<PendingPlaylistTrack>())
    override suspend fun pendingCrossSyncDownloads() = emptyList<PendingPlaylistTrack>()
    override suspend fun recordPendingCrossSyncDownload(
        playlistId: Long,
        request: CrossSyncDownloadRequest,
        downloadId: String,
    ) = Unit
    override suspend fun markPendingCrossSyncDownloadTerminal(
        downloadId: String,
        state: PendingCrossSyncState,
        errorReason: String?,
    ) = Unit
    override suspend fun removePendingCrossSyncDownload(downloadId: String) = Unit
    override suspend fun reconcilePendingCrossSyncDownloads() = Unit
    override fun observeResolvedOnlineTracks(playlistId: Long) = flowOf(emptyList<RemoteTrack>())
    override suspend fun addResolvedOnlineTracks(playlistId: Long, tracks: List<RemoteTrack>) = Unit
    override suspend fun clearResolvedOnlineTracks(playlistId: Long) = Unit
    override suspend fun spotifyPlaylistLink(spotifyPlaylistId: String): com.tanos.inami.model.SpotifyPlaylistLink? = null
    override fun observeSpotifyPlaylistLink(localPlaylistId: Long) = flowOf<com.tanos.inami.model.SpotifyPlaylistLink?>(null)
    override suspend fun saveSpotifyPlaylistLink(link: com.tanos.inami.model.SpotifyPlaylistLink) = Unit
    override suspend fun replaceOnlineTrackWithLocal(
        playlistId: Long,
        remoteTrackId: String,
        localSongId: Long,
    ) = false
    override suspend fun replacePendingCrossSyncDownload(
        playlistId: Long,
        remoteTrackId: String,
        localSongId: Long,
        downloadId: String,
    ) = false
    override suspend fun backfillOnlineTrackArtist(remoteTrackId: String, artist: String) = Unit
    override suspend fun crossSyncLinks() = links.toList()
    override suspend fun linkYouTubeMusicPlaylist(
        localPlaylistId: Long,
        remotePlaylistId: String,
        primary: CrossSyncPrimary,
        missingTrackPolicy: CrossSyncMissingTrackPolicy,
        autoLinked: Boolean,
    ) = Unit
    override suspend fun unlinkYouTubeMusicPlaylist(localPlaylistId: Long) = Unit
    override suspend fun markYouTubeMusicPlaylistSynced(localPlaylistId: Long, syncedAtSec: Long) = Unit
    override suspend fun recordYouTubeMusicRemoteItems(
        remotePlaylistId: String,
        tracks: List<RemoteTrack>,
        firstLoad: Boolean,
        loadedAtSec: Long,
    ) {
        remoteFirstLoad += firstLoad
    }
    override suspend fun createPlaylist(name: String) = 1L
    override suspend fun importPlaylist(name: String, sourceName: String, m3uContent: String) =
        error("Not used")

    override suspend fun syncImportedPlaylist(
        name: String,
        sourceName: String,
        m3uContent: String,
        replaceExisting: Boolean,
    ): Pair<Long, PlaylistImportLog> {
        contents += m3uContent
        this.replaceExisting += replaceExisting
        val items = buildList {
            add(PlaylistImportItem(sourceEntry = name, matchedSongId = contents.size.toLong()))
            if (name == "First") add(PlaylistImportItem(sourceEntry = "missing"))
        }
        return contents.size.toLong() to PlaylistImportLog(sourceName, 1L, items)
    }

    override suspend fun syncLinkedPlaylist(
        playlistId: Long,
        m3uContent: String,
        replaceExisting: Boolean,
        firstSync: Boolean,
        syncedAtSec: Long,
    ): PlaylistImportLog {
        syncedPlaylistIds += playlistId
        contents += m3uContent
        this.replaceExisting += replaceExisting
        this.firstSync += firstSync
        val items = buildList {
            add(PlaylistImportItem(sourceEntry = "matched", matchedSongId = playlistId))
            if (playlistId == 1L) {
                add(PlaylistImportItem(sourceEntry = "https://music.youtube.com/watch?v=video-PL1"))
            }
        }
        return PlaylistImportLog("YouTube Music", syncedAtSec, items)
    }

    override suspend fun renamePlaylist(playlistId: Long, name: String) = Unit
    override suspend fun setPlaylistCover(playlistId: Long, uri: String?) = Unit
    override suspend fun deletePlaylist(playlistId: Long) = Unit
    override suspend fun addToPlaylist(playlistId: Long, songIds: List<Long>) = Unit
    override suspend fun removeFromPlaylist(playlistId: Long, songId: Long) = Unit
    override suspend fun reorder(playlistId: Long, orderedSongIds: List<Long>) = Unit
}
