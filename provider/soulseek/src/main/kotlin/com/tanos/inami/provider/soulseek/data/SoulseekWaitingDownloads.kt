package com.tanos.inami.provider.soulseek.data

import android.content.Context
import android.util.Log
import com.tanos.inami.model.DownloadFormat
import com.tanos.inami.model.RemoteTrack
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

@Serializable
internal data class WaitingDownload(
    val track: RemoteTrack,
    val format: DownloadFormat,
    val embedThumbnail: Boolean,
    val fallbackToYtDlp: Boolean,
)

/** Soulseek downloads that wait for Wi-Fi, kept on disk so closing Inami doesn't lose them. */
@Singleton
internal class SoulseekWaitingDownloads(private val file: File) {
    @Inject constructor(@ApplicationContext context: Context) : this(File(context.noBackupFilesDir, "soulseek_waiting.json"))

    private val json = Json { ignoreUnknownKeys = true }

    @Synchronized
    fun all(): List<WaitingDownload> {
        if (!file.isFile) return emptyList()
        return try {
            json.decodeFromString(file.readText())
        } catch (error: Exception) {
            Log.w("Soulseek", "Dropped an unreadable list of waiting downloads", error)
            file.delete()
            emptyList()
        }
    }

    /** False when the same song waits already. */
    @Synchronized
    fun add(download: WaitingDownload): Boolean {
        val waiting = all()
        if (waiting.any { it.track.sourceUrl == download.track.sourceUrl }) return false
        write(waiting + download)
        return true
    }

    @Synchronized
    fun remove(download: WaitingDownload) = write(all().filterNot { it.track.sourceUrl == download.track.sourceUrl })

    @Synchronized
    fun clear() {
        file.delete()
    }

    private fun write(downloads: List<WaitingDownload>) {
        if (downloads.isEmpty()) {
            file.delete()
            return
        }
        val temp = File(file.path + ".tmp")
        temp.writeText(json.encodeToString(downloads))
        if (!temp.renameTo(file)) {
            file.delete()
            temp.renameTo(file)
        }
    }
}
