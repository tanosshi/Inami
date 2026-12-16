package com.tanos.inami.remote.backend.playhere

import com.tanos.inami.data.RemotePlaybackUnavailableException
import com.tanos.inami.remote.backend.RemoteBackendContext
import com.tanos.inami.remote.cache.RemoteAudioCacheEntity
import com.tanos.inami.remote.cache.RemoteCacheDao
import com.tanos.inami.remote.protocol.RemoteAudioMode
import com.tanos.inami.remote.protocol.RemoteAudioSessionDto
import com.tanos.inami.remote.protocol.RemoteErrorCode
import com.tanos.inami.remote.transport.RemoteResult
import com.tanos.inami.remote.ui.RemoteErrorMessages
import java.io.IOException
import java.io.OutputStream
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.FileSystemException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.nio.file.StandardOpenOption
import java.security.MessageDigest
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.Call
import com.tanos.inami.network.http.HttpClientProvider
import com.tanos.inami.network.http.RemoteLanDns
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response

/**
 * [RemoteSavedCopies] in a folder of this app's own (D5). A download goes to a `.part` file that a later save
 * resumes with a Range request; it is checked against the announced size and audio revision and then renamed
 * into place. The folder stays under [maxBytes] by removing the least recently played copies. File names are
 * hashed, so no host path or title is ever written here.
 */
class RemoteAudioCache(
    private val directory: Path,
    private val dao: RemoteCacheDao,
    private val maxBytes: () -> Long,
    private val clockMs: () -> Long = System::currentTimeMillis,
    /** Its own client, without any HTTP cache: audio lands only in [directory] (I07). */
    private val http: OkHttpClient = HttpClientProvider.instrument(OkHttpClient.Builder().dns(RemoteLanDns())).build(),
    private val renameRetryDelaysMs: List<Long> = listOf(100, 250, 500),
) : RemoteSavedCopies {
    private val index = Mutex()
    private val songLocks = mutableMapOf<String, Mutex>()
    /** Files being written right now; eviction and clearing leave them alone. */
    private val writing = mutableSetOf<String>()
    private var swept = false

    /** Runs [block] with the index locked; the first use also removes files an earlier run left behind. */
    private suspend fun <T> indexed(block: suspend () -> T): T = withContext(Dispatchers.IO) {
        index.withLock {
            if (!swept) {
                swept = true
                runCatching { sweep() }
            }
            block()
        }
    }

    override suspend fun find(deviceId: String, songId: String): SavedCopy? = withContext(Dispatchers.IO) {
        indexed {
            val entry = dao.audioCacheEntry(deviceId, songId)?.takeIf { it.complete } ?: return@indexed null
            val file = directory.resolve(entry.fileName)
            if (!Files.isRegularFile(file) || Files.size(file) != entry.sizeBytes) {
                dao.deleteAudioCacheEntry(deviceId, songId)
                return@indexed null
            }
            dao.putAudioCacheEntry(entry.copy(lastUsedMs = clockMs()))
            SavedCopy(file.toUri().toString(), entry.mimeType, entry.sizeBytes)
        }
    }

    override suspend fun save(context: RemoteBackendContext, songId: String, deviceName: String): SavedCopy {
        val songLock = indexed { songLocks.getOrPut("${context.deviceId}\u0000$songId") { Mutex() } }
        return songLock.withLock {
            find(context.deviceId, songId) ?: download(context, songId, deviceName)
        }
    }

    private suspend fun download(context: RemoteBackendContext, songId: String, deviceName: String): SavedCopy {
        if (!context.capabilities.value.saveAudio) throw unavailable(RemoteErrorCode.AUDIO_DOWNLOAD_FORBIDDEN, deviceName)
        val session = when (val created = context.transport.createAudioSession(songId, RemoteAudioMode.SAVE)) {
            is RemoteResult.Success -> created.value
            is RemoteResult.Failure -> throw unavailable(created.code, deviceName)
        }
        if (session.sizeBytes > maxBytes()) throw RemotePlaybackUnavailableException("This song is larger than the space for saved audio")
        val url = context.transport.audioUrl(session.sessionId) ?: throw unavailable(RemoteErrorCode.HOST_OFFLINE, deviceName)
        val name = fileName(context.deviceId, songId, session.audioRevision)
        return withContext(Dispatchers.IO) {
            Files.createDirectories(directory)
            indexed {
                writing += name
                dao.audioCacheEntry(context.deviceId, songId)?.takeIf { it.fileName != name }?.let { stale ->
                    deleteFile(stale.fileName)
                    deleteFile(stale.fileName + PART)
                }
                dao.putAudioCacheEntry(RemoteAudioCacheEntity(context.deviceId, songId, session.audioRevision, name,
                    session.sizeBytes, session.mimeType, clockMs(), complete = false))
            }
            try {
                val part = directory.resolve(name + PART)
                fetch(url, session, part, deviceName)
                if (Files.size(part) != session.sizeBytes) {
                    deleteFile(name + PART)
                    throw RemotePlaybackUnavailableException("The saved copy was incomplete. Try again")
                }
                move(part, directory.resolve(name))
                indexed {
                    dao.putAudioCacheEntry(RemoteAudioCacheEntity(context.deviceId, songId, session.audioRevision, name,
                        session.sizeBytes, session.mimeType, clockMs(), complete = true))
                    writing -= name
                    evict()
                }
                SavedCopy(directory.resolve(name).toUri().toString(), session.mimeType, session.sizeBytes)
            } finally {
                // A cancelled download keeps its .part for the next save to resume.
                withContext(NonCancellable) { indexed { writing -= name } }
            }
        }
    }

    /** Writes the session's audio to [part], continuing a partial file from an earlier try. */
    private suspend fun fetch(url: String, session: RemoteAudioSessionDto, part: Path, deviceName: String) {
        val existing = if (Files.isRegularFile(part)) Files.size(part).takeIf { it in 1 until session.sizeBytes } ?: 0L else 0L
        val request = Request.Builder().url(url).apply { if (existing > 0) header("Range", "bytes=$existing-") }.build()
        val call = http.newCall(request)
        try {
            coroutineScope {
                // A blocking read ends at once when the song changes or the app closes.
                val watcher = launch(start = CoroutineStart.UNDISPATCHED) {
                    try { awaitCancellation() } finally { call.cancel() }
                }
                try { write(call, session, part, existing, deviceName) } finally { watcher.cancel() }
            }
        } catch (failure: IOException) {
            currentCoroutineContext().ensureActive()
            throw RemotePlaybackUnavailableException("Couldn't save this song from $deviceName")
        }
    }

    private suspend fun write(call: Call, session: RemoteAudioSessionDto, part: Path, existing: Long, deviceName: String) {
        call.execute().use { response ->
            val append = when {
                response.code == 206 && existing > 0 && response.startsAt() == existing -> true
                response.code == 200 -> false
                else -> throw RemotePlaybackUnavailableException("Couldn't save this song from $deviceName")
            }
            val etag = response.header("ETag")
            if (etag != null && etag != "\"${session.audioRevision}\"") {
                Files.deleteIfExists(part)
                throw RemotePlaybackUnavailableException("The song changed on $deviceName. Try again")
            }
            val options = if (append) arrayOf(StandardOpenOption.CREATE, StandardOpenOption.APPEND)
            else arrayOf(StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING, StandardOpenOption.WRITE)
            val remaining = session.sizeBytes - if (append) existing else 0L
            Files.newOutputStream(part, *options).use { output -> copy(response, output, remaining) }
        }
    }

    private suspend fun copy(response: Response, output: OutputStream, limit: Long) {
        val input = response.body?.byteStream() ?: return
        val buffer = ByteArray(BUFFER_BYTES)
        var written = 0L
        while (true) {
            currentCoroutineContext().ensureActive()
            val read = input.read(buffer)
            if (read < 0) return
            written += read
            // Never more than the announced size, whatever the other side sends.
            if (written > limit) throw IOException("Longer than announced")
            output.write(buffer, 0, read)
        }
    }

    private fun Response.startsAt(): Long? =
        header("Content-Range")?.removePrefix("bytes ")?.substringBefore('-')?.toLongOrNull()

    override suspend fun clear(deviceId: String?) = withContext(Dispatchers.IO) {
        indexed {
            dao.audioCacheEntries()
                .filter { (deviceId == null || it.remoteDeviceId == deviceId) && it.fileName !in writing }
                .forEach { entry ->
                    deleteFile(entry.fileName)
                    deleteFile(entry.fileName + PART)
                    dao.deleteAudioCacheEntry(entry.remoteDeviceId, entry.songId)
                }
            if (deviceId == null) sweep()
        }
    }

    override suspend fun usedBytes(): Long = withContext(Dispatchers.IO) { indexed { dao.audioCacheEntries().sumOf { it.sizeBytes } } }

    /** Removes files the index doesn't know, for example after the cache database was reset. Call at startup. */
    suspend fun sweepUnknownFiles(): Unit = withContext(Dispatchers.IO) { index.withLock { swept = true; sweep() } }

    private suspend fun sweep() {
        if (!Files.isDirectory(directory)) return
        val known = dao.audioCacheEntries().flatMapTo(HashSet()) { listOf(it.fileName, it.fileName + PART) }
        Files.list(directory).use { files ->
            files.map { it.fileName.toString() }
                .filter { isCacheFileName(it) && it !in known && it.removeSuffix(PART) !in writing }
                .forEach(::deleteFile)
        }
    }

    private suspend fun evict() {
        val entries = dao.audioCacheEntries().sortedBy { it.lastUsedMs }
        var used = entries.sumOf { it.sizeBytes }
        for (entry in entries) {
            if (used <= maxBytes()) return
            if (entry.fileName in writing) continue
            deleteFile(entry.fileName)
            deleteFile(entry.fileName + PART)
            dao.deleteAudioCacheEntry(entry.remoteDeviceId, entry.songId)
            used -= entry.sizeBytes
        }
    }

    /** Deletes one of this cache's own files; anything else in the folder is left alone. */
    private fun deleteFile(name: String) {
        if (!isCacheFileName(name)) return
        // A copy still open in the player stays until the next sweep.
        runCatching { Files.deleteIfExists(directory.resolve(name)) }
    }

    private suspend fun move(from: Path, to: Path) {
        var attempt = 0
        while (true) {
            try {
                try {
                    Files.move(from, to, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
                } catch (_: AtomicMoveNotSupportedException) {
                    Files.move(from, to, StandardCopyOption.REPLACE_EXISTING)
                }
                return
            } catch (failure: FileSystemException) {
                // Windows reports a sharing violation while another process still has the file open (B18).
                val wait = renameRetryDelaysMs.getOrNull(attempt++) ?: throw failure
                delay(wait)
            }
        }
    }

    private fun unavailable(code: RemoteErrorCode, deviceName: String) =
        RemotePlaybackUnavailableException(RemoteErrorMessages.forCode(code, deviceName))

    companion object {
        private const val PART = ".part"
        private const val BUFFER_BYTES = 64 * 1024
        private val CACHE_FILE = Regex("ra-[0-9a-f]{32}\\.audio(\\.part)?")

        /** Hashed from device, song and audio revision. */
        fun fileName(deviceId: String, songId: String, audioRevision: String): String {
            val digest = MessageDigest.getInstance("SHA-256")
                .digest(listOf(deviceId, songId, audioRevision).joinToString("\u0000").encodeToByteArray())
            return "ra-" + digest.take(16).joinToString("") { (it.toInt() and 0xff).toString(16).padStart(2, '0') } + ".audio"
        }

        fun isCacheFileName(name: String): Boolean = CACHE_FILE.matches(name)
    }
}
