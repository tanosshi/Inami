package com.tanos.inami.database

import androidx.room.testing.MigrationTestHelper
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class Migration22To23Test {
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
    fun migration22To23CreatesSmartShuffleSignals() {
        helper.createDatabase(DATABASE_NAME, 22).close()

        helper.runMigrationsAndValidate(DATABASE_NAME, 23, true, MIGRATION_22_23).use { database ->
            val tables = database.query(
                "SELECT name FROM sqlite_master WHERE type = 'table'",
            ).use { cursor ->
                buildSet {
                    while (cursor.moveToNext()) add(cursor.getString(0))
                }
            }
            val indices = database.query(
                "SELECT name FROM sqlite_master WHERE type = 'index'",
            ).use { cursor ->
                buildSet {
                    while (cursor.moveToNext()) add(cursor.getString(0))
                }
            }
            assertTrue("smart_shuffle_transitions" in tables)
            assertTrue("index_smart_shuffle_transitions_toSongId" in indices)
            assertTrue("index_smart_shuffle_transitions_lastObservedAt" in indices)
            assertTrue("index_play_events_songId_playedAtSec_completed" in indices)
        }
    }

    private companion object {
        const val DATABASE_NAME = "migration-22-23"
    }
}
