package com.tanos.inami.data.scan

import android.app.Application
import android.content.Context
import android.provider.Settings
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import com.tanos.inami.data.impl.FavoritesRepositoryImpl
import com.tanos.inami.data.impl.SongLinksImpl
import com.tanos.inami.data.internal.MediaStoreChangeTracker
import com.tanos.inami.data.internal.ReplayGainReader
import com.tanos.inami.database.InamiDatabase
import com.tanos.inami.database.PlayEventEntity
import com.tanos.inami.database.PlaylistEntity
import com.tanos.inami.database.PlaylistSongEntity
import com.tanos.inami.database.SONG_NUMBER_COLUMNS
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class PhoneChangeTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private val db = Room.inMemoryDatabaseBuilder(context, InamiDatabase::class.java).allowMainThreadQueries().build()
    private val songs = db.songDao()
    private val favorites = FavoritesRepositoryImpl(PreferenceDataStoreFactory.create { File.createTempFile("likes", ".preferences_pb") })
    private val changes = mockk<MediaStoreChangeTracker>(relaxed = true)
    private val everything = ScanCoverage(mediaStore = true, folders = true)

    @After
    fun tearDown() = db.close()

    /** The app as it starts on [phone]; the database and the settings are the same ones each time. */
    private fun startOn(phone: String): LibraryIndexer {
        Settings.Secure.putString(context.contentResolver, Settings.Secure.ANDROID_ID, phone)
        return LibraryIndexer(
            songDao = songs,
            artistDao = db.artistDao(),
            albumDao = db.albumDao(),
            genreCurator = mockk(relaxed = true),
            replayGainReader = mockk<ReplayGainReader> { every { read(any()) } returns ReplayGainReader.Gains(null, null) },
            embeddedTagReader = mockk(relaxed = true) {
                every { enrich(any()) } answers { firstArg() }
                every { isUsableArtwork(any()) } returns true
            },
            mediaStoreScanner = mockk(relaxed = true),
            songLinks = SongLinksImpl(db.playlistDao(), favorites),
            phoneChange = PhoneChange(context, db, favorites, changes, Dispatchers.IO),
            ioDispatcher = Dispatchers.IO,
        )
    }

    private suspend fun titlesIn(playlist: Long) = db.playlistDao().playlistSongIds(playlist).map { songs.getById(it)!!.title }

    @Test
    fun `playlists, likes and plays follow their songs to a new phone`() = runBlocking {
        startOn("old").index(listOf(file(1, "One"), file(2, "Two"), file(3, "Three"), picked), everything)
        val playlist = db.playlistDao().insertPlaylist(PlaylistEntity(name = "Mix", createdAtSec = 1))
        db.playlistDao().insertMembers(
            listOf(1L, 3L, picked.id).mapIndexed { index, id -> PlaylistSongEntity(playlistId = playlist, songId = id, position = index) },
        )
        db.playStatsDao().recordPlay(PlayEventEntity(songId = 2, playedAtSec = 100, msPlayed = 200_000, completed = true))
        favorites.setFavorites(listOf(1L, 2L, picked.id), favorite = true)

        // The new phone gave the numbers of the old one to other files.
        startOn("new").index(listOf(file(1, "Three"), file(2, "Stranger"), file(3, "One"), file(4, "Two"), picked), everything)

        assertEquals(listOf("One", "Three", "Picked"), titlesIn(playlist))
        assertEquals(setOf(3L, 4L, picked.id), favorites.observeFavorites().first())
        assertEquals(listOf(4L), db.playStatsDao().allEvents().map { it.songId })
        assertEquals(5, songs.getAllActive().size)
        verify(exactly = 1) { changes.forget() }
    }

    @Test
    fun `a song that is copied later is found then`() = runBlocking {
        startOn("old").index(listOf(file(1, "One"), file(2, "Two")), everything)
        favorites.setFavorites(listOf(1L, 2L), favorite = true)

        val onNewPhone = startOn("new")
        onNewPhone.index(listOf(file(1, "Two")), everything)
        assertEquals("One waits, and its number isn't one of the phone", 1, favorites.observeFavorites().first().count { it > 1 })
        assertEquals(1, songs.getAllActive().size)

        onNewPhone.index(listOf(file(1, "Two"), file(2, "One")), everything)
        assertEquals(setOf(1L, 2L), favorites.observeFavorites().first())
        assertEquals("One", songs.getById(2)!!.title)
    }

    @Test
    fun `songs that wait since an earlier move keep their number`() = runBlocking {
        startOn("old").index(listOf(file(1, "One")), everything)
        startOn("new").index(listOf(file(1, "Two")), everything)
        startOn("newest").index(listOf(file(1, "Two"), file(2, "One")), everything)
        assertEquals("Two", songs.getById(1)!!.title)
        assertEquals("One", songs.getById(2)!!.title)
        assertEquals(2, songs.allRows().size)
    }

    @Test
    fun `the same phone changes nothing`() = runBlocking {
        startOn("old").index(listOf(file(1, "One")), everything)
        val before = songs.getById(1)
        startOn("old").index(listOf(file(1, "One")), everything)
        assertEquals(before, songs.getById(1))
        assertNull(songs.highestId(2, Long.MAX_VALUE))
        verify(exactly = 0) { changes.forget() }
    }

    @Test
    fun `every column with the number of a song is known`() {
        val names = Regex("(?i).*songId|trackId")
        val found = HashSet<Pair<String, String>>()
        val database = db.openHelper.writableDatabase
        val tables = database.query("SELECT name FROM sqlite_master WHERE type = 'table'").use { cursor ->
            buildList { while (cursor.moveToNext()) add(cursor.getString(0)) }
        }
        tables.forEach { table ->
            database.query("PRAGMA table_info(`$table`)").use { cursor ->
                while (cursor.moveToNext()) {
                    val column = cursor.getString(cursor.getColumnIndexOrThrow("name"))
                    val type = cursor.getString(cursor.getColumnIndexOrThrow("type"))
                    if (type == "INTEGER" && names.matches(column)) found += table to column
                }
            }
        }
        assertEquals(SONG_NUMBER_COLUMNS.toSet(), found)
    }

    private val picked = file(-7, "Picked").copy(
        sourceUri = "content://com.android.externalstorage.documents/tree/primary%3AMusic/document/primary%3AMusic%2FPicked.flac",
    )

    private fun file(id: Long, title: String) = RawScanItem(
        id = id,
        displayName = "$title.flac",
        title = title,
        artist = "Artist",
        album = "Album",
        durationMs = 200_000,
        trackNumber = 1,
        year = 2020,
        sourceUri = "content://media/external/audio/media/$id",
        artworkUri = null,
        dateModifiedSec = 10,
        sizeBytes = 1_000_000,
    )
}
