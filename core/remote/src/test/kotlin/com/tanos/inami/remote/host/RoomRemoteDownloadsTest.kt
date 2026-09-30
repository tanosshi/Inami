package com.tanos.inami.remote.host

import com.tanos.inami.database.InamiDatabase
import com.tanos.inami.database.SongEntity
import com.tanos.inami.database.createTestInamiDatabase
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.DownloadPhase
import com.tanos.inami.model.DownloadState
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.remote.protocol.RemoteDownloadStatus
import java.nio.file.Files
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Test

@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class)
@org.robolectric.annotation.Config(sdk = [28])
class RoomRemoteDownloadsTest {
    private val directory = Files.createTempDirectory("inami-host-downloads-")
    private val database = createTestInamiDatabase(directory.resolve(InamiDatabase.NAME).toString())
    private var settings = AppSettings(downloadTreeUri = "C:/Music/Downloads")
    private val started = mutableListOf<RemoteTrack>()
    private val pipeline = mutableListOf<RoomRemoteDownloads.HostDownload>()
    private val downloads = RoomRemoteDownloads(database.songDao(), { settings }, { track, _ -> started += track }, { pipeline.toList() })

    @After fun cleanup() {
        database.close()
        directory.toFile().deleteRecursively()
    }

    private suspend fun song(uri: String, title: String) = database.songDao().insert(
        SongEntity(mediaUri = uri, displayName = title, title = title, artist = "Air", album = "Moon Safari", durationMs = 1_000))

    @Test fun onlyTheHostsOnlineSongsAreDownloadedIntoItsOwnFolder() = runBlocking<Unit> {
        val stored = song("file:///C:/Music/One.mp3", "One")
        val online = song("https://music.youtube.com/watch?v=abc", "Two")

        assertEquals(listOf(online.toString()), downloads.download(listOf(stored, online, online, 999).map(Long::toString)).songIds)
        assertEquals(listOf("https://music.youtube.com/watch?v=abc"), started.map { it.sourceUrl })
        assertEquals("Two", started.single().title)

        settings = AppSettings(downloadTreeUri = null)
        val refused = downloads.download(listOf(online.toString()))
        assertTrue(refused.destinationMissing)
        assertEquals(1, started.size)
    }

    @Test fun devicesSeeTitlesAndProgressButNoPipelineDetails() = runBlocking<Unit> {
        pipeline += RoomRemoteDownloads.HostDownload("work-uuid-1", "Two\u0007",
            DownloadState.Running(0.25f, 10, "[download] C:/Users/me/Music/Two.webm", DownloadPhase.DOWNLOADING))
        pipeline += RoomRemoteDownloads.HostDownload("work-uuid-2", "Three", DownloadState.Completed("content://private/3"))
        val shown = downloads.downloads()
        assertEquals(listOf(RemoteDownloadStatus.RUNNING, RemoteDownloadStatus.DONE), shown.map { it.status })
        assertEquals("Two", shown[0].title)
        assertEquals(0.25f, shown[0].progress)
        val wire = shown.toString()
        listOf("work-uuid", "C:/Users", "content://", "[download]").forEach { assertFalse(it, wire.contains(it)) }
    }
}
