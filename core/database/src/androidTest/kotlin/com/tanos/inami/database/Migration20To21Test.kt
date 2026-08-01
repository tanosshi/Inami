package com.tanos.inami.database

import androidx.room.testing.MigrationTestHelper
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class Migration20To21Test {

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
    fun migration20To21CreatesRestartSafeHistorySchema() {
        helper.createDatabase(DATABASE_NAME, 20).close()

        helper.runMigrationsAndValidate(
            DATABASE_NAME,
            21,
            true,
            MIGRATION_20_21,
        ).use { database ->
            val tables = buildSet {
                database.query("SELECT name FROM sqlite_master WHERE type = 'table'").use { cursor ->
                    while (cursor.moveToNext()) add(cursor.getString(0))
                }
            }
            assertTrue("lastfm_history_imports" in tables)
            assertTrue("lastfm_history_chunks" in tables)
            assertTrue("lastfm_history_staging" in tables)
            assertTrue("lastfm_track_aggregates" in tables)
            assertTrue("music_mercy_state" in tables)

            database.execSQL(
                """
                INSERT INTO lastfm_history_imports(
                    username, accountHash, state, formatVersion, generation,
                    startedAtEpochMs, updatedAtEpochMs, downloadedCount,
                    completedChunkCount, currentStagingCount, storedBytes,
                    networkPolicy, retryCount
                ) VALUES('listener', 'hash', 'NOT_DOWNLOADED', 1, 1, 10, 10, 0, 0, 0, 0, 'ANY', 0)
                """.trimIndent(),
            )
            database.query("SELECT accountHash FROM lastfm_history_imports WHERE username = 'listener'").use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals("hash", cursor.getString(0))
            }
        }
    }

    private companion object {
        const val DATABASE_NAME = "migration-20-21"
    }
}
