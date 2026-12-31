package com.tanos.inami.data.impl

import android.app.Application
import android.net.Uri
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import com.tanos.inami.common.InamiResult
import com.tanos.inami.data.BackupExportSelection
import com.tanos.inami.data.BackupImportSelection
import com.tanos.inami.data.BackupMetadataField
import com.tanos.inami.data.BackupResult
import com.tanos.inami.data.BackupSettingsGroup
import com.tanos.inami.data.FavoriteArtist
import com.tanos.inami.data.internal.SettingsDataStore
import com.tanos.inami.database.CrossSyncRemoteItemEntity
import com.tanos.inami.database.InamiDatabase
import com.tanos.inami.database.MetadataCacheEntity
import com.tanos.inami.database.PlayEventEntity
import com.tanos.inami.database.PlaylistEntity
import com.tanos.inami.database.PlaylistSongEntity
import com.tanos.inami.database.SongEntity
import com.tanos.inami.database.TelemetryCounterEntity
import io.mockk.mockk
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class LibraryBackupTest {
    private inner class Phone {
        val db = Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), InamiDatabase::class.java)
            .allowMainThreadQueries().build().also(open::add)
        private val store = PreferenceDataStoreFactory.create { File.createTempFile("phone", ".preferences_pb") }
        val favorites = FavoritesRepositoryImpl(store)
        private val sync = SyncRepositoryImpl(
            downloadFolder = mockk(relaxed = true),
            backupReminder = mockk(relaxed = true),
            context = RuntimeEnvironment.getApplication(),
            songDao = db.songDao(),
            playlistDao = db.playlistDao(),
            smartPlaylistDao = db.smartPlaylistDao(),
            database = db,
            playStatsDao = db.playStatsDao(),
            recapDao = db.recapDao(),
            telemetryDao = db.telemetryDao(),
            metadataDao = db.metadataCacheDao(),
            songInfoDao = db.songInfoDao(),
            artistDao = db.artistDao(),
            settingsRepository = mockk(relaxed = true),
            settingsStore = SettingsDataStore(store, mockk(relaxed = true)),
            favoritesBackup = FavoritesBackup(favorites, db.albumDao(), db.artistDao(), db.playlistDao()),
            contributors = emptySet(),
            ioDispatcher = Dispatchers.IO,
        )

        suspend fun export(file: File) {
            val result = sync.exportBackup(
                Uri.fromFile(file).toString(),
                BackupExportSelection(
                    settingsGroups = setOf(BackupSettingsGroup.LIBRARY),
                    playlistIds = db.playlistDao().observePlaylists().first().mapTo(HashSet()) { it.id },
                    metadataFields = BackupMetadataField.entries.toSet(),
                    includeTelemetry = true,
                ),
            )
            assertEquals(InamiResult.Success(Unit), result)
        }

        suspend fun restore(file: File): BackupResult {
            val result = sync.importBackup(
                Uri.fromFile(file).toString(),
                BackupImportSelection(
                    settingsGroups = setOf(BackupSettingsGroup.LIBRARY),
                    playlistIndexes = setOf(0),
                    includeStats = true,
                    metadataFields = BackupMetadataField.entries.toSet(),
                ),
            )
            return (result as InamiResult.Success).data
        }
    }

    private val open = ArrayList<InamiDatabase>()
    private val file = File.createTempFile("backup", ".json")

    @After
    fun tearDown() = open.forEach(InamiDatabase::close)

    @Test
    fun `a new phone gets likes, online rows and the plays of songs it doesn't have`() = runBlocking {
        val old = Phone()
        old.db.songDao().upsert(listOf(song(1, "Here"), song(2, "Gone").copy(isUnavailable = true)))
        val mix = old.db.playlistDao().insertPlaylist(PlaylistEntity(name = "Mix", createdAtSec = 1))
        old.db.playlistDao().insertMembers(listOf(PlaylistSongEntity(mix, 1, 0), PlaylistSongEntity(mix, 2, 1)))
        old.db.playlistDao().upsertResolvedItems(listOf(online(mix)))
        old.db.playStatsDao().recordAll(
            listOf(
                PlayEventEntity(songId = 1, playedAtSec = 10, msPlayed = 9, completed = true),
                PlayEventEntity(songId = 2, playedAtSec = 20, msPlayed = 9, completed = true),
                PlayEventEntity(songId = -5_000_000_000_000, playedAtSec = 30, msPlayed = 9, completed = true, title = "Streamed", artist = "Someone"),
            ),
        )
        old.favorites.setFavorites(listOf(1L, 2L), favorite = true)
        old.favorites.setArtistsFavorite(listOf(FavoriteArtist("Artist", "https://cover")), favorite = true)
        old.favorites.setPlaylistFavorite(mix, true)
        old.export(file)

        val new = Phone()
        new.db.songDao().upsert(listOf(song(77, "Here")))
        val result = new.restore(file)

        assertEquals(1, result.songsNotFound)
        val playlist = new.db.playlistDao().observePlaylists().first().single()
        assertEquals(listOf(77L), new.db.playlistDao().observePlaylistTracks(playlist.id).first().map { it.id })
        assertEquals(listOf("abc"), new.db.playlistDao().onlineItems(playlist.id).map { it.remoteTrackId })
        assertEquals(setOf("Here", "Gone", "Streamed"), new.db.playStatsDao().allEvents().mapTo(HashSet()) { it.title })
        assertEquals(setOf(77L), new.favorites.observeFavorites().first())
        assertEquals(listOf("Artist"), new.favorites.observeFavoriteArtists().first().map { it.name })
        assertEquals(setOf(playlist.id), new.favorites.observeFavoritePlaylists().first())

        new.restore(file)
        assertEquals("a second restore adds nothing", 3, new.db.playStatsDao().allEvents().size)
        assertEquals(1, new.db.playlistDao().observePlaylists().first().size)
    }

    @Test
    fun `restoring keeps what was found after the backup`() = runBlocking {
        val phone = Phone()
        phone.db.songDao().upsert(listOf(song(1, "Here")))
        phone.db.metadataCacheDao().upsert(MetadataCacheEntity(songId = 1, artist = "Artist", genres = "Rock"))
        phone.db.telemetryDao().upsert(TelemetryCounterEntity("play", "songs", 5, firstAtMs = 10, lastAtMs = 20))
        phone.export(file)
        phone.db.metadataCacheDao().upsert(MetadataCacheEntity(songId = 1, artist = "Changed", lyrics = "la la", lyricsOrigin = "ONLINE"))
        phone.db.telemetryDao().upsert(TelemetryCounterEntity("play", "songs", 9, firstAtMs = 10, lastAtMs = 40))

        phone.restore(file)

        val restored = phone.db.metadataCacheDao().get(1)!!
        assertEquals("la la", restored.lyrics)
        assertEquals("ONLINE", restored.lyricsOrigin)
        assertEquals("Artist", restored.artist)
        assertEquals("Rock", restored.genres)
        assertEquals(TelemetryCounterEntity("play", "songs", 9, 10, 40), phone.db.telemetryDao().get("play", "songs"))
    }

    private fun song(id: Long, title: String) = SongEntity(
        id = id,
        mediaUri = "content://media/$id",
        displayName = "$title.flac",
        title = title,
        sortTitle = title,
        artist = "Artist",
        album = "Album",
        durationMs = 200_000,
        dateModifiedSec = 1,
    )

    private fun online(playlistId: Long) = CrossSyncRemoteItemEntity(
        provider = "RESOLVED",
        remotePlaylistId = "local:$playlistId",
        remoteTrackId = "abc",
        position = 0,
        addedAtSec = 1,
        sourceUrl = "https://music.youtube.com/watch?v=abc",
        title = "Online",
        artist = "Someone",
        durationMs = 1_000,
        thumbnailUrl = null,
    )
}
