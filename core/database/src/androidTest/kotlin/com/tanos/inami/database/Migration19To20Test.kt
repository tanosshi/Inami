package com.tanos.inami.database

import androidx.room.testing.MigrationTestHelper
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class Migration19To20Test {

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
    fun migration19To20BackfillsIndexedSortTitleAndKeepsItSynchronized() {
        helper.createDatabase(DATABASE_NAME, 19).apply {
            insertSong(id = 1, uri = "content://music/alpha", title = "Alpha")
            close()
        }

        helper.runMigrationsAndValidate(
            DATABASE_NAME,
            20,
            true,
            MIGRATION_19_20,
        ).use { database ->
            database.query("SELECT title, sortTitle FROM songs WHERE id = 1").use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals("Alpha", cursor.getString(0))
                assertEquals("Alpha", cursor.getString(1))
            }

            val indexes = buildSet {
                database.query("PRAGMA index_list('songs')").use { cursor ->
                    val nameColumn = cursor.getColumnIndexOrThrow("name")
                    while (cursor.moveToNext()) add(cursor.getString(nameColumn))
                }
            }
            assertTrue(INDEX_NAME in indexes)

            database.execSQL("UPDATE songs SET title = 'Beta' WHERE id = 1")
            database.query("SELECT sortTitle FROM songs WHERE id = 1").use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals("Beta", cursor.getString(0))
            }

            database.insertSong(id = 2, uri = "content://music/gamma", title = "Gamma")
            database.query("SELECT sortTitle FROM songs WHERE id = 2").use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals("Gamma", cursor.getString(0))
            }
        }
    }

    private fun androidx.sqlite.db.SupportSQLiteDatabase.insertSong(
        id: Long,
        uri: String,
        title: String,
    ) {
        execSQL(
            """
            INSERT INTO songs(
                id, mediaUri, isSafSourced, displayName, title, artist, album, durationMs,
                mimeType, sizeBytes, dateAddedSec, dateModifiedSec, isDeleted, isUnavailable
            ) VALUES(?, ?, 0, ?, ?, '', '', 0, 'audio/mpeg', 0, 0, 0, 0, 0)
            """.trimIndent(),
            arrayOf<Any>(id, uri, title, title),
        )
    }

    private companion object {
        const val DATABASE_NAME = "migration-19-20"
        const val INDEX_NAME = "index_songs_isDeleted_isUnavailable_sortTitle"
    }
}
