package com.tanos.inami.tools

import com.tanos.inami.database.MetadataCacheEntity
import com.tanos.inami.database.SongEntity
import com.tanos.inami.database.createDesktopInamiDatabase
import kotlinx.coroutines.runBlocking
import java.io.ByteArrayInputStream
import java.nio.file.Files
import java.nio.file.Path
import java.util.prefs.Preferences
import javax.sound.sampled.AudioFileFormat
import javax.sound.sampled.AudioFormat
import javax.sound.sampled.AudioInputStream
import javax.sound.sampled.AudioSystem

/** An isolated library for interactive home, cloud, search, metadata, and playback checks. */
fun main(args: Array<String>) = runBlocking {
    val root = Path.of(args.single()).toAbsolutePath().normalize()
    val media = Files.createDirectories(root.resolve("media"))
    val audioPath = media.resolve("Playback fixture.wav")
    val samples = ByteArray(44_100 * 2 * 5)
    AudioInputStream(ByteArrayInputStream(samples), AudioFormat(44_100f, 16, 1, true, false), 44_100L * 5).use {
        AudioSystem.write(it, AudioFileFormat.Type.WAVE, audioPath.toFile())
    }
    val preferences = Preferences.userRoot().node("com/tanos/inami/parity-fixture")
    preferences.node("library").put("libraryRoots", media.toString())
    preferences.flush()
    val database = createDesktopInamiDatabase(root.resolve("inami.db").toString())
    try {
        val genres = listOf("Ambient", "Electronic", "Jazz", "Rock", "Classical", "Soul", "Folk", "Hip Hop",
            "Pop", "Metal", "Blues", "Indie", "Techno", "House", "Soundtrack", "Experimental", "World", "R&B")
        for (index in 1..240) {
            val artist = "Fixture artist ${index % 20}"
            val album = "Fixture album ${index % 30}"
            val artistId = database.artistDao().getOrCreate(artist)
            val albumId = database.albumDao().getOrCreate(album, artistId, 2024, null)
            val songId = database.songDao().insert(SongEntity(
                mediaUri = "https://example.invalid/fixture/$index", displayName = "Fixture track $index",
                title = "Fixture track $index", artist = artist, album = album, artistId = artistId,
                albumId = albumId, durationMs = 180_000, dateAddedSec = index.toLong(),
            ))
            if (songId > 0) {
                val genre = genres[index % genres.size]
                database.genreDao().tagAll(songId, listOf(genre))
                database.metadataCacheDao().upsert(MetadataCacheEntity(
                    songId = songId, title = "Enriched fixture $index", artist = artist, album = album,
                    genres = genre, lyrics = "Fixture lyrics for search $index", enriched = true,
                ))
            }
        }
    } finally { database.close() }
    println("Fixture ready: $root; preferences node: com/tanos/inami/parity-fixture")
}
