package com.tanos.inami.database

import androidx.room.testing.MigrationTestHelper
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class Migration25To26Test {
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
    fun migration25To26AddsLyricLanguageColumns() {
        helper.createDatabase(DATABASE_NAME, 25).close()

        helper.runMigrationsAndValidate(DATABASE_NAME, 26, true, MIGRATION_25_26).use { database ->
            database.query("PRAGMA table_info(lyrics_index_state)").use { cursor ->
                val columns = buildSet {
                    while (cursor.moveToNext()) add(cursor.getString(1))
                }
                assertTrue("primaryLanguage" in columns)
                assertTrue("secondaryLanguage" in columns)
            }
        }
    }

    private companion object {
        const val DATABASE_NAME = "migration-25-26"
    }
}
