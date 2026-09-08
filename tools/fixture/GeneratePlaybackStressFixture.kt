package com.tanos.inami.tools

import com.tanos.inami.database.SongEntity
import com.tanos.inami.database.createDesktopInamiDatabase
import kotlinx.coroutines.runBlocking
import java.io.ByteArrayInputStream
import java.nio.file.Files
import java.nio.file.Path
import java.util.prefs.Preferences
import javax.sound.sampled.*

fun main(args: Array<String>) = runBlocking {
    val root = Path.of(args[0]).toAbsolutePath().normalize()
    val media = Files.createDirectories(root.resolve("media"))
    val audio = media.resolve("Stress local.wav")
    val samples = ByteArray(44_100 * 2 * 60)
    AudioInputStream(ByteArrayInputStream(samples), AudioFormat(44_100f, 16, 1, true, false), 44_100L * 60).use {
        AudioSystem.write(it, AudioFileFormat.Type.WAVE, audio.toFile())
    }
    val preferences = Preferences.userRoot().node("com/tanos/inami/playback-stress")
    preferences.node("library").put("libraryRoots", media.toString())
    preferences.flush()
    val database = createDesktopInamiDatabase(root.resolve("inami.db").toString())
    try {
        val artistId = database.artistDao().getOrCreate("Stress artist")
        val albumId = database.albumDao().getOrCreate("Stress album", artistId, 2024, null)
        listOf(
            "Stress local" to audio.toUri().toString(),
            "Stress HTTP" to "http://127.0.0.1:18764/Stress%20local.wav",
        ).forEach { (title, uri) ->
            database.songDao().insert(SongEntity(mediaUri = uri, displayName = title, title = title,
                artist = "Stress artist", album = "Stress album", artistId = artistId, albumId = albumId,
                durationMs = 60_000, dateAddedSec = 1))
        }
        database.playlistDao().insertPlaylist(com.tanos.inami.database.PlaylistEntity(name = "Stress playlist", createdAtSec = 1))
    } finally { database.close() }
    println("Playback stress fixture ready: $root")
}
