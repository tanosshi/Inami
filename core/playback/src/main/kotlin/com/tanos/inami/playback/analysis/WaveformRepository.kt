package com.tanos.inami.playback.analysis

import android.content.Context
import android.net.Uri
import android.os.PowerManager
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.util.Log
import android.util.LruCache
import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.data.analysis.SongLevelsRepository
import com.tanos.inami.model.Song
import com.tanos.inami.model.SongSource
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.security.MessageDigest
import java.util.Collections
import javax.inject.Inject
import javax.inject.Singleton

interface WaveformRepository {
    /**
     * The audio index's level profile when the song has been analysed; otherwise null immediately, then partial and
     * final data decoded from the file. Stays null for streams.
     */
    fun waveformFor(song: Song): Flow<WaveformData?>
}

@Singleton
class WaveformRepositoryImpl @Inject constructor(
    @ApplicationContext private val context: Context,
    private val extractor: WaveformExtractor,
    private val songLevels: SongLevelsRepository,
    @Dispatcher(InamiDispatcher.IO) private val ioDispatcher: CoroutineDispatcher,
) : WaveformRepository {

    private val memoryCache = LruCache<String, FloatArray>(8)
    private val failed = Collections.synchronizedSet(mutableSetOf<String>())
    // One decode at a time — skipping quickly through the queue must not stack decoders.
    private val decodeGate = Semaphore(1)

    override fun waveformFor(song: Song): Flow<WaveformData?> {
        if (song.source == SongSource.STREAM || song.sourceUri.isBlank()) return flowOf(null)
        return channelFlow {
            if (song.source == SongSource.LOCAL) {
                songLevels.levels(song.id)?.let { levels ->
                    send(WaveformData(normalizeWaveform(levels)))
                    return@channelFlow
                }
            }
            val identity = cacheIdentity(song)
            memoryCache.get(identity)?.let {
                send(WaveformData(it))
                return@channelFlow
            }
            send(null)
            if (identity in failed) return@channelFlow
            readCacheFile(identity)?.let { cached ->
                memoryCache.put(identity, cached)
                send(WaveformData(cached))
                return@channelFlow
            }
            val powerManager = context.getSystemService(PowerManager::class.java)
            if (powerManager?.isPowerSaveMode == true) return@channelFlow
            val computed = decodeGate.withPermit {
                runCatching {
                    extractor.extract(Uri.parse(song.sourceUri), song.durationMs) { progress ->
                        trySend(progress)
                    }
                }
                    .onFailure { Log.w(TAG, "Waveform failed for ${song.title}", it) }
                    .getOrNull()
            }
            if (computed == null) {
                failed += identity
                return@channelFlow
            }
            memoryCache.put(identity, computed)
            writeCacheFile(identity, computed)
            send(WaveformData(computed))
        }.flowOn(ioDispatcher)
    }

    private fun cacheFile(identity: String): File =
        File(File(context.cacheDir, CACHE_DIR), "${identity.sha256()}.wf")

    private fun readCacheFile(identity: String): FloatArray? = runCatching {
        val file = cacheFile(identity)
        if (!file.exists()) return null
        if (System.currentTimeMillis() - file.lastModified() > MAX_CACHE_AGE_MS) {
            file.delete()
            return null
        }
        DataInputStream(file.inputStream().buffered()).use { input ->
            if (input.readInt() != MAGIC) return null
            val bucketCount = input.readInt()
            if (bucketCount !in 1..4096) return null
            file.setLastModified(System.currentTimeMillis())
            FloatArray(bucketCount) { input.readFloat() }
        }
    }.getOrNull()

    private fun writeCacheFile(identity: String, waveform: FloatArray) {
        runCatching {
            val file = cacheFile(identity)
            file.parentFile?.mkdirs()
            val tmp = File(file.parentFile, "${file.name}.tmp")
            DataOutputStream(tmp.outputStream().buffered()).use { output ->
                output.writeInt(MAGIC)
                output.writeInt(waveform.size)
                waveform.forEach(output::writeFloat)
            }
            if (!tmp.renameTo(file)) tmp.delete() else evictDiskCache(file.parentFile)
        }
    }

    private fun cacheIdentity(song: Song): String {
        var modified = 0L
        var size = song.sizeBytes
        runCatching {
            context.contentResolver.query(
                Uri.parse(song.sourceUri),
                arrayOf(
                    MediaStore.MediaColumns.SIZE,
                    MediaStore.MediaColumns.DATE_MODIFIED,
                    DocumentsContract.Document.COLUMN_LAST_MODIFIED,
                ),
                null,
                null,
                null,
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    cursor.getColumnIndex(MediaStore.MediaColumns.SIZE).takeIf { it >= 0 }?.let { size = cursor.getLong(it) }
                    cursor.getColumnIndex(MediaStore.MediaColumns.DATE_MODIFIED).takeIf { it >= 0 }?.let { modified = cursor.getLong(it) }
                    cursor.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED).takeIf { it >= 0 }?.let {
                        modified = maxOf(modified, cursor.getLong(it))
                    }
                }
            }
        }
        return listOf(CACHE_FORMAT_VERSION, song.id, size, modified, song.durationMs).joinToString(":")
    }

    private fun evictDiskCache(directory: File?) {
        val files = directory?.listFiles()?.filter(File::isFile)?.sortedBy(File::lastModified).orEmpty()
        var total = files.sumOf(File::length)
        val cutoff = System.currentTimeMillis() - MAX_CACHE_AGE_MS
        files.forEach { file ->
            if (file.lastModified() < cutoff || total > MAX_CACHE_BYTES) {
                total -= file.length()
                file.delete()
            }
        }
    }

    private fun String.sha256(): String = MessageDigest.getInstance("SHA-256")
        .digest(toByteArray())
        .joinToString("") { "%02x".format(it.toInt() and 0xff) }

    internal companion object {
        private const val TAG = "WaveformRepository"
        const val CACHE_DIR = "waveforms"
        const val MAGIC = 0x49574631
        const val CACHE_FORMAT_VERSION = 3
        const val MAX_CACHE_BYTES = 8L * 1024L * 1024L
        const val MAX_CACHE_AGE_MS = 30L * 24L * 60L * 60L * 1_000L
    }
}
