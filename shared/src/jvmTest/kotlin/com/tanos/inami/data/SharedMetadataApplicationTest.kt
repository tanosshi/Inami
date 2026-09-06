package com.tanos.inami.data

import com.tanos.inami.data.metadata.LibraryMetadataApplier
import com.tanos.inami.data.metadata.mergeEnrichedMetadata
import com.tanos.inami.data.metadata.toResult
import com.tanos.inami.database.MetadataCacheEntity
import com.tanos.inami.database.SongEntity
import com.tanos.inami.database.createDesktopInamiDatabase
import com.tanos.inami.model.AppSettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.*
import org.junit.Test
import java.nio.file.Files

class SharedMetadataApplicationTest {
    @Test
    fun `partial enrichment preserves lyrics and translations and stores all provider fields`() {
        val old = MetadataCacheEntity(
            songId = 1, title = "Known title", lyrics = "Known lyrics", lyricsOrigin = "LOCAL",
            translatedLyrics = "Translation", translatedLang = "en", translationProvider = "provider",
            artistMbid = "artist-id", sources = "old",
        )
        val fetched = MetadataCacheEntity(
            songId = 1, title = " ", artistCountry = "JP", popularity = 0.8,
            listeners = 123L, trackBigInfo = "Description", wikidataId = "Q123", sources = "new",
        ).toResult()
        val merged = mergeEnrichedMetadata(1, old, fetched, 99)
        assertEquals("Known title", merged.title)
        assertEquals("Known lyrics", merged.lyrics)
        assertEquals("LOCAL", merged.lyricsOrigin)
        assertEquals("Translation", merged.translatedLyrics)
        assertEquals("artist-id", merged.artistMbid)
        assertEquals("JP", merged.artistCountry)
        assertEquals(123L, merged.listeners)
        assertEquals("Description", merged.trackBigInfo)
        assertEquals("Q123", merged.wikidataId)
        assertEquals("old,new", merged.sources)
        assertEquals(99L, merged.fetchedAtEpochMs)
    }

    @Test
    fun `changed lyrics clear stale translations`() {
        val old = MetadataCacheEntity(
            songId = 1, lyrics = "Old", translatedLyrics = "Stale", translatedLang = "en",
            translationProvider = "provider",
        )
        val merged = mergeEnrichedMetadata(1, old, old.toResult().copy(lyrics = "New"))
        assertEquals("New", merged.lyrics)
        assertNull(merged.translatedLyrics)
        assertNull(merged.translatedLang)
        assertNull(merged.translationProvider)
    }

    @Test
    fun `desktop metadata applier updates online library entries without a file or download folder`() = runBlocking {
        val directory = Files.createTempDirectory("inami-online-metadata-")
        val database = createDesktopInamiDatabase(directory.resolve("library.db").toString())
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val client = OkHttpClient()
        try {
            val uri = "https://example.invalid/track/123"
            val songId = database.songDao().insert(SongEntity(
                mediaUri = uri, displayName = "Online track", title = "Old title",
                artist = "Old artist", album = "Old album", durationMs = 123000,
            ))
            database.metadataCacheDao().upsert(MetadataCacheEntity(
                songId = songId, title = "New title", artist = "New artist", album = "New album",
                genres = "Electronic, Ambient", releaseDate = "2024-01-01",
                artworkUrl = "https://example.invalid/cover.jpg", enriched = true,
            ))
            val service = DesktopMetadataService(
                songDao = database.songDao(), metadataCacheDao = database.metadataCacheDao(),
                libraryMetadataApplier = LibraryMetadataApplier(
                    database.songDao(), database.artistDao(), database.albumDao(), database.genreDao(),
                ),
                settings = flowOf(AppSettings()), libraryState = MutableStateFlow(LibraryManagementState()),
                backupDirectory = directory.resolve("backups"), client = client, scope = scope, json = Json,
            )
            service.applyToFiles()
            val completed = withTimeout(10_000) {
                service.state.first { it is EnrichmentStatus.Completed }
            } as EnrichmentStatus.Completed
            assertEquals(1, completed.enriched)
            assertEquals(0, completed.failed)
            val updated = database.songDao().getById(songId)!!
            assertEquals(uri, updated.mediaUri)
            assertEquals(songId, updated.id)
            assertEquals("New title", updated.title)
            assertEquals("New title", updated.sortTitle)
            assertEquals("New artist", updated.artist)
            assertEquals("New album", updated.album)
            assertEquals(2024, updated.year)
            assertNotNull(updated.artistId)
            assertNotNull(updated.albumId)
            assertEquals(setOf("Electronic", "Ambient"), database.genreDao().observeAll().first().map { it.name }.toSet())
            Files.list(directory.resolve("backups")).use { assertEquals(0L, it.count()) }
        } finally {
            scope.cancel()
            client.dispatcher.executorService.shutdown()
            client.connectionPool.evictAll()
            database.close()
            directory.toFile().deleteRecursively()
        }
    }
    @Test
    fun `local metadata application writes lyrics and downloaded artwork and keeps a backup`() = runBlocking {
        val directory = Files.createTempDirectory("inami-local-metadata-")
        val audioPath = directory.resolve("fixture.wav")
        javax.sound.sampled.AudioInputStream(
            java.io.ByteArrayInputStream(ByteArray(44_100 * 2)),
            javax.sound.sampled.AudioFormat(44_100f, 16, 1, true, false), 44_100L,
        ).use { javax.sound.sampled.AudioSystem.write(it, javax.sound.sampled.AudioFileFormat.Type.WAVE, audioPath.toFile()) }
        val imageBytes = java.io.ByteArrayOutputStream().also { output ->
            javax.imageio.ImageIO.write(java.awt.image.BufferedImage(2, 2, java.awt.image.BufferedImage.TYPE_INT_RGB), "png", output)
        }.toByteArray()
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            okhttp3.Response.Builder().request(chain.request()).protocol(okhttp3.Protocol.HTTP_1_1)
                .code(200).message("OK").body(imageBytes.toResponseBody("image/png".toMediaType())).build()
        }.build()
        val database = createDesktopInamiDatabase(directory.resolve("library.db").toString())
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val songId = database.songDao().insert(SongEntity(
                mediaUri = audioPath.toUri().toString(), displayName = "fixture.wav", title = "Old",
                artist = "Artist", album = "Album", durationMs = 1000,
            ))
            database.metadataCacheDao().upsert(MetadataCacheEntity(
                songId = songId, title = "Enriched title", lyrics = "Enriched lyrics",
                artworkUrl = "https://example.invalid/cover.png", releaseDate = "2024-01-01", enriched = true,
            ))
            val backups = directory.resolve("backups")
            val service = DesktopMetadataService(
                songDao = database.songDao(), metadataCacheDao = database.metadataCacheDao(),
                libraryMetadataApplier = LibraryMetadataApplier(database.songDao(), database.artistDao(), database.albumDao(), database.genreDao()),
                settings = flowOf(AppSettings()), libraryState = MutableStateFlow(LibraryManagementState()),
                backupDirectory = backups, client = client, scope = scope, json = Json,
            )
            service.applyToFiles()
            val result = withTimeout(10_000) { service.state.first { it is EnrichmentStatus.Completed } } as EnrichmentStatus.Completed
            assertEquals(0, result.failed)
            assertEquals(1, result.enriched)
            val tag = org.jaudiotagger.audio.AudioFileIO.read(audioPath.toFile()).tag
            assertEquals("Enriched title", tag.getFirst(org.jaudiotagger.tag.FieldKey.TITLE))
            assertEquals("Enriched lyrics", tag.getFirst(org.jaudiotagger.tag.FieldKey.LYRICS))
            assertArrayEquals(imageBytes, tag.firstArtwork.binaryData)
            Files.walk(backups).use { paths -> assertEquals(1L, paths.filter { Files.isRegularFile(it) }.count()) }
        } finally {
            scope.cancel()
            client.dispatcher.executorService.shutdown()
            client.connectionPool.evictAll()
            database.close()
            directory.toFile().deleteRecursively()
        }
    }
}
