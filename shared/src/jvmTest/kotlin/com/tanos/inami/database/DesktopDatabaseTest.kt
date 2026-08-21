package com.tanos.inami.database

import java.nio.file.Files
import androidx.room.useReaderConnection
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DesktopDatabaseTest {

    @Test
    fun `desktop database creates version 25 schema and persists songs`() {
        val directory = Files.createTempDirectory("inami-room-")
        val databasePath = directory.resolve(InamiDatabase.NAME)
        val database = createDesktopInamiDatabase(databasePath.toString())

        try {
            runBlocking {
                val songId = database.songDao().insert(
                    SongEntity(
                        mediaUri = "file:///music/inami.flac",
                        displayName = "inami.flac",
                        title = "Inami",
                        artist = "Inami",
                        album = "Desktop",
                        durationMs = 180_000,
                    ),
                )

                assertTrue(songId > 0)
                assertEquals("Inami", database.songDao().getById(songId)?.title)

                val schemaVersion = database.useReaderConnection { connection ->
                    connection.usePrepared("PRAGMA user_version") { statement ->
                        assertTrue(statement.step())
                        statement.getLong(0)
                    }
                }
                assertEquals(25L, schemaVersion)
            }
        } finally {
            database.close()
            directory.toFile().deleteRecursively()
        }
    }
}
