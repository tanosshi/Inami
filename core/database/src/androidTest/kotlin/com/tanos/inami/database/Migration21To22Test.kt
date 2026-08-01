package com.tanos.inami.database

import androidx.room.testing.MigrationTestHelper
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class Migration21To22Test {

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
    fun migration21To22CreatesAggregateBucketsAndMercyFeedback() {
        helper.createDatabase(DATABASE_NAME, 21).close()

        helper.runMigrationsAndValidate(DATABASE_NAME, 22, true, MIGRATION_21_22).use { database ->
            val tables = buildSet {
                database.query("SELECT name FROM sqlite_master WHERE type = 'table'").use { cursor ->
                    while (cursor.moveToNext()) add(cursor.getString(0))
                }
            }
            assertTrue("lastfm_track_buckets" in tables)
            assertTrue("music_mercy_feedback" in tables)
        }
    }

    private companion object {
        const val DATABASE_NAME = "migration-21-22"
    }
}
