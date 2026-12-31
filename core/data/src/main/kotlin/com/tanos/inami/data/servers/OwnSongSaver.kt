package com.tanos.inami.data.servers

import android.content.Context
import com.tanos.inami.common.MusicServerUris
import com.tanos.inami.data.MusicServerException
import com.tanos.inami.data.MusicServerFailure
import com.tanos.inami.data.TaildriveUris
import com.tanos.inami.data.taildrive.LocalWriteException
import com.tanos.inami.data.taildrive.TaildriveFiles
import com.tanos.inami.data.taildrive.TaildriveSaveTree
import com.tanos.inami.data.taildrive.TaildriveSavedSongs
import com.tanos.inami.data.taildrive.TaildriveWebDav
import com.tanos.inami.model.DownloadPhase
import com.tanos.inami.model.ServerSong
import com.tanos.inami.model.TaildrivePath
import com.tanos.inami.network.servers.MusicServerApi
import com.tanos.inami.network.servers.MusicServerHttp
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.job
import okhttp3.Request
import okhttp3.Response

/** The file is there already, but it is another one; it is never overwritten. */
internal class NameTakenException(name: String) : IOException("Another file named $name is already there. It was not overwritten.")

/** Saves original files from the user's servers and Taildrive. Not shared: it remembers the folders it has listed. */
internal class OwnSongSaver @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val http: MusicServerHttp,
    private val servers: MusicServerStore,
    private val webDav: TaildriveWebDav,
    private val savedSongs: TaildriveSavedSongs,
) {
    interface Listener {
        /** The user paused or cancelled it. */
        val stopped: Boolean

        suspend fun onProgress(phase: DownloadPhase, received: Long, total: Long?)
    }

    private class Source(val rootFolder: String, val folders: List<String>, val name: String, val sizeBytes: Long, val open: suspend (offset: Long) -> Response)

    private val partDirectory = File(context.cacheDir, "server-downloads")
    private val trees = HashMap<Pair<String, String>, TaildriveSaveTree>()

    /** The saved file's address, or null when it was stopped. Continues where an earlier attempt broke off. */
    suspend fun save(uri: String, treeUri: String, listener: Listener): String? {
        listener.onProgress(DownloadPhase.CONNECTING, 0L, null)
        val taildrivePath = if (TaildriveUris.isTaildrive(uri)) TaildriveUris.parse(uri) else null
        val source = if (taildrivePath != null) onTaildrive(taildrivePath) else onServer(uri)
        val directory = trees.getOrPut(treeUri to source.rootFolder) { TaildriveSaveTree.open(context, treeUri, source.rootFolder) }
            .directory(source.folders)
        val existing = directory.find(source.name)
        val saved = when {
            existing == null -> {
                val part = partFileFor(uri)
                if (!fetch(source, part, listener)) return null
                listener.onProgress(DownloadPhase.MOVING_TO_DESTINATION, part.length(), part.length())
                directory.publish(part, source.name, tag = part.nameWithoutExtension.take(12)).uri.toString().also {
                    part.delete()
                    part.versionFile().delete()
                }
            }
            source.sizeBytes <= 0 || existing.length() == source.sizeBytes -> existing.uri.toString()
            else -> throw NameTakenException(source.name)
        }
        if (taildrivePath != null) savedSongs.put(taildrivePath.key, saved)
        return saved
    }

    fun forget(uri: String) {
        partFileFor(uri).run { delete(); versionFile().delete() }
    }

    fun pruneStaleParts() {
        val cutoff = System.currentTimeMillis() - STALE_PART_AGE_MS
        partDirectory.listFiles()?.filter { it.lastModified() < cutoff }?.forEach(File::delete)
    }

    private suspend fun onServer(uri: String): Source {
        val target = MusicServerUris.parse(uri)?.takeIf { it.part == MusicServerUris.Part.SONG }
            ?: throw MusicServerException(MusicServerFailure.NOT_FOUND)
        val connection = servers.find(target.serverId) ?: throw MusicServerException(MusicServerFailure.REMOVED)
        val song = MusicServerApi.of(http, connection).song(target.id)
        return Source(connection.name, song.folders(), song.fileName(), song.sizeBytes) { offset ->
            val request = Request.Builder()
                .url(requireNotNull(MusicServerHttp.fileUrl(uri)))
                .header("Accept-Encoding", "identity")
                .apply { if (offset > 0) header("Range", "bytes=$offset-") }
                .build()
            val call = http.client.newCall(request)
            val closeOnCancel = currentCoroutineContext().job.invokeOnCompletion { call.cancel() }
            try {
                call.execute()
            } finally {
                closeOnCancel.dispose()
            }
        }
    }

    private suspend fun onTaildrive(path: TaildrivePath): Source {
        val file = webDav.list(requireNotNull(path.parent)).firstOrNull { it.path == path }
        return Source(TAILDRIVE_FOLDER, path.pathInShare.dropLast(1), TaildriveFiles.safeName(path.name), file?.sizeBytes ?: -1L) { offset ->
            webDav.open(path, offset)
        }
    }

    /** False when the user stopped it. */
    private suspend fun fetch(source: Source, part: File, listener: Listener): Boolean {
        partDirectory.mkdirs()
        val version = part.versionFile()
        val offset = part.length()
        val response = source.open(offset)
        val versionNow = response.header("ETag") ?: response.header("Last-Modified") ?: response.totalBytes()?.toString()
        if (offset > 0 && response.code == HTTP_PARTIAL_CONTENT && versionNow != null && version.exists() && version.readText() != versionNow) {
            // Another file has the address now. Its end behind the start of the old one would be a broken song.
            response.close()
            part.delete()
            version.delete()
            return fetch(source, part, listener)
        }
        if (response.isSuccessful && versionNow != null) version.writeText(versionNow)
        val closeOnCancel = currentCoroutineContext().job.invokeOnCompletion { runCatching { response.close() } }
        try {
            response.use {
                if (response.code == HTTP_RANGE_NOT_SATISFIABLE) {
                    if (response.totalBytes() == offset) return true
                    part.delete()
                    throw MusicServerException(MusicServerFailure.UNREACHABLE, detail = "The song changed while it was saving.")
                }
                return write(response, part, resumeAt = if (response.code == HTTP_PARTIAL_CONTENT) offset else 0L, listener)
            }
        } finally {
            closeOnCancel.dispose()
        }
    }

    private suspend fun write(response: Response, part: File, resumeAt: Long, listener: Listener): Boolean {
        val body = response.body ?: throw MusicServerException(MusicServerFailure.BAD_RESPONSE)
        val total = response.totalBytes() ?: body.contentLength().takeIf { it >= 0 }?.plus(resumeAt)
        var received = resumeAt
        FileOutputStream(part, resumeAt > 0).use { output ->
            val input = body.byteStream()
            val buffer = ByteArray(BUFFER_BYTES)
            while (true) {
                currentCoroutineContext().ensureActive()
                if (listener.stopped) return false
                val read = input.read(buffer)
                if (read == -1) break
                try {
                    output.write(buffer, 0, read)
                } catch (error: IOException) {
                    throw LocalWriteException(error)
                }
                received += read
                listener.onProgress(DownloadPhase.DOWNLOADING, received, total)
            }
        }
        if (total != null && received != total) {
            throw MusicServerException(MusicServerFailure.UNREACHABLE, detail = "The connection dropped while saving.")
        }
        return true
    }

    private fun ServerSong.folders(): List<String> = listOf(albumArtist, album).filter(String::isNotBlank)

    private fun ServerSong.fileName(): String {
        val number = when {
            trackNumber <= 0 -> ""
            discNumber > 1 -> "$discNumber-%02d ".format(trackNumber)
            else -> "%02d ".format(trackNumber)
        }
        return TaildriveFiles.safeName("$number$title".take(MAX_NAME_LENGTH)) + "." + (fileExtension ?: "mp3")
    }

    private fun Response.totalBytes(): Long? = header("Content-Range")?.substringAfter('/')?.toLongOrNull()

    private fun File.versionFile() = File(path + ".version")

    private fun partFileFor(uri: String): File {
        val digest = MessageDigest.getInstance("SHA-1").digest(uri.toByteArray())
        return File(partDirectory, digest.joinToString("") { "%02x".format(it) } + ".part")
    }

    private companion object {
        const val TAILDRIVE_FOLDER = "Taildrive"
        const val HTTP_PARTIAL_CONTENT = 206
        const val HTTP_RANGE_NOT_SATISFIABLE = 416
        const val BUFFER_BYTES = 64 * 1024
        const val MAX_NAME_LENGTH = 120
        val STALE_PART_AGE_MS = TimeUnit.DAYS.toMillis(3)
    }
}
