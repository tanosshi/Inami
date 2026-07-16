package com.tanos.inami.database

import androidx.room.testing.MigrationTestHelper
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class PendingDownloadsMigrationTest {

    @get:Rule
    val helper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        InamiDatabase::class.java,
    )

    @After
    fun deleteDatabase() {
        InstrumentationRegistry.getInstrumentation().targetContext.deleteDatabase(DATABASE_NAME)
    }

    @Test
    fun migration17To18PreservesLinksAndCreatesPendingTable() {
        helper.createDatabase(DATABASE_NAME, 17).apply {
            execSQL(
                "INSERT INTO playlists(id, name, createdAtSec, isSmart, customArtworkUri) " +
                    "VALUES(1, 'Sync', 1, 0, NULL)",
            )
            execSQL(
                "INSERT INTO cross_sync_playlist_links(" +
                    "localPlaylistId, provider, remotePlaylistId, createdAtSec, lastSyncedAtSec, " +
                    "primarySource, missingTrackPolicy, autoLinked" +
                    ") VALUES(1, 'YOUTUBE_MUSIC', 'remote', 1, NULL, 'YOUTUBE_MUSIC', 'DOWNLOAD_AND_ADD', 0)",
            )
            close()
        }

        helper.runMigrationsAndValidate(
            DATABASE_NAME,
            18,
            true,
            MIGRATION_17_18,
        ).use { database ->
            database.query("SELECT COUNT(*) FROM cross_sync_playlist_links").use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals(1, cursor.getInt(0))
            }
            database.execSQL(
                "INSERT INTO cross_sync_pending_downloads(" +
                    "playlistId, remoteTrackId, downloadId, position, createdAtSec, terminalState, errorReason" +
                    ") VALUES(1, 'track', 'download', 0, 1, NULL, NULL)",
            )
            database.query("SELECT downloadId FROM cross_sync_pending_downloads").use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals("download", cursor.getString(0))
            }
        }
    }

    private companion object {
        const val DATABASE_NAME = "pending-download-migration"
    }
}
