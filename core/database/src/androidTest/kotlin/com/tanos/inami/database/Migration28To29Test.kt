package com.tanos.inami.database

import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class Migration28To29Test {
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
    fun migration28To29RebuildsSearchIndexWithUnicodeFolding() {
        helper.createDatabase(DATABASE_NAME, 28).use { database ->
            database.insertSong(1, "Déjà Vu", "BEYONCÉ")
        }

        helper.runMigrationsAndValidate(DATABASE_NAME, 29, true, MIGRATION_28_29).use { database ->
            assertEquals(listOf(1L), database.match("\"deja*\" \"beyonce*\""))

            database.insertSong(2, "Ça Plane Pour Moi", "Plastic Bertrand")
            assertEquals(listOf(2L), database.match("\"ca*\" artist:\"plastic*\""))

            database.execSQL("UPDATE songs SET title = 'Halo' WHERE id = 1")
            assertEquals(emptyList<Long>(), database.match("\"deja*\""))
            assertEquals(listOf(1L), database.match("\"halo*\""))
        }
    }

    private fun SupportSQLiteDatabase.insertSong(id: Long, title: String, artist: String) {
        execSQL(
            "INSERT INTO songs (id, mediaUri, isSafSourced, displayName, title, sortTitle, artist, album, " +
                "durationMs, mimeType, sizeBytes, dateAddedSec, dateModifiedSec, isDeleted, isUnavailable) " +
                "VALUES (?, ?, 0, ?, ?, ?, ?, '', 1000, 'audio/flac', 1, 0, 0, 0, 0)",
            arrayOf<Any>(id, "content://media/$id", "$id.flac", title, title, artist),
        )
    }

    private fun SupportSQLiteDatabase.match(expression: String): List<Long> =
        query("SELECT docid FROM songs_fts WHERE songs_fts MATCH ? ORDER BY docid", arrayOf(expression)).use { cursor ->
            buildList { while (cursor.moveToNext()) add(cursor.getLong(0)) }
        }

    private companion object {
        const val DATABASE_NAME = "migration-28-29"
    }
}
