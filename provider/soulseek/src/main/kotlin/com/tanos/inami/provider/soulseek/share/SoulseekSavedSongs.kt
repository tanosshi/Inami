package com.tanos.inami.provider.soulseek.share

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/** A song Inami got from Soulseek. Its quality never changes, so it is measured once. */
internal data class SavedSong(
    val location: String,
    val name: String,
    val meetsBar: Boolean,
    val kbps: Int = 0,
    val seconds: Int = 0,
)

/**
 * Every song Inami saved from Soulseek, oldest first, wherever the download folder was at the time. Kept out of backups:
 * the locations mean nothing on another phone.
 */
@Singleton
internal class SoulseekSavedSongs(private val file: File) {
    @Inject constructor(@ApplicationContext context: Context) : this(File(context.noBackupFilesDir, "soulseek_saved_songs"))

    @Synchronized
    fun add(song: SavedSong) {
        val known = all()
        if (known.any { it == song }) return
        if (known.none { it.location == song.location }) {
            file.appendText(song.toLine())
        } else {
            write(known.filterNot { it.location == song.location } + song)
        }
    }

    @Synchronized
    fun all(): List<SavedSong> {
        if (!file.isFile) return emptyList()
        return file.useLines { lines -> lines.mapNotNull(::parse).toList() }
    }

    @Synchronized
    fun forget(locations: Set<String>) {
        if (locations.isEmpty()) return
        write(all().filterNot { it.location in locations })
    }

    private fun write(songs: List<SavedSong>) {
        val temp = File(file.path + ".tmp")
        temp.writeText(songs.joinToString("") { it.toLine() })
        if (!temp.renameTo(file)) {
            file.delete()
            temp.renameTo(file)
        }
    }

    private fun SavedSong.toLine() = "$meetsBar\t$kbps\t$seconds\t$name\t$location\n"

    /** A line cut off by a crash misses fields and is skipped. */
    private fun parse(line: String): SavedSong? {
        val fields = line.split('\t', limit = FIELDS)
        if (fields.size < FIELDS || fields[4].isBlank()) return null
        return SavedSong(
            location = fields[4],
            name = fields[3],
            meetsBar = fields[0].toBoolean(),
            kbps = fields[1].toIntOrNull() ?: 0,
            seconds = fields[2].toIntOrNull() ?: 0,
        )
    }

    private companion object {
        const val FIELDS = 5
    }
}
