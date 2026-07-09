package com.tanos.inami.playback.analysis

import android.content.Context
import android.net.Uri
import android.util.Log
import android.util.LruCache
import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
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
import java.util.Collections
import javax.inject.Inject
import javax.inject.Singleton

interface WaveformRepository {
    /** Emits null immediately, then partial and final waveform data. Stays null for streams. */
    fun waveformFor(song: Song): Flow<WaveformData?>
}

@Singleton
class WaveformRepositoryImpl @Inject constructor(
    @ApplicationContext private val context: Context,
    private val extractor: WaveformExtractor,
    @Dispatcher(InamiDispatcher.IO) private val ioDispatcher: CoroutineDispatcher,
) : WaveformRepository {

    private val memoryCache = LruCache<Long, FloatArray>(8)
    private val failed = Collections.synchronizedSet(mutableSetOf<Long>())
    // One decode at a time — skipping quickly through the queue must not stack decoders.
    private val decodeGate = Semaphore(1)

    override fun waveformFor(song: Song): Flow<WaveformData?> {
        if (song.source == SongSource.STREAM || song.sourceUri.isBlank()) return flowOf(null)
        return channelFlow {
            memoryCache.get(song.id)?.let {
                send(WaveformData(it))
                return@channelFlow
            }
            send(null)
            if (song.id in failed) return@channelFlow
            readCacheFile(song)?.let { cached ->
                memoryCache.put(song.id, cached)
                send(WaveformData(cached))
                return@channelFlow
            }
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
                failed += song.id
                return@channelFlow
            }
            memoryCache.put(song.id, computed)
            writeCacheFile(song, computed)
            send(WaveformData(computed))
        }.flowOn(ioDispatcher)
    }

    private fun cacheFile(songId: Long): File =
        File(File(context.cacheDir, CACHE_DIR), "$songId.wf")

    private fun readCacheFile(song: Song): FloatArray? = runCatching {
        val file = cacheFile(song.id)
        if (!file.exists()) return null
        DataInputStream(file.inputStream().buffered()).use { input ->
            if (input.readInt() != MAGIC) return null
            val bucketCount = input.readInt()
            val durationMs = input.readLong()
            // A different duration means the file was replaced under the same id.
            if (durationMs != song.durationMs || bucketCount !in 1..4096) return null
            FloatArray(bucketCount) { input.readFloat() }
        }
    }.getOrNull()

    private fun writeCacheFile(song: Song, waveform: FloatArray) {
        runCatching {
            val file = cacheFile(song.id)
            file.parentFile?.mkdirs()
            val tmp = File(file.parentFile, "${file.name}.tmp")
            DataOutputStream(tmp.outputStream().buffered()).use { output ->
                output.writeInt(MAGIC)
                output.writeInt(waveform.size)
                output.writeLong(song.durationMs)
                waveform.forEach(output::writeFloat)
            }
            if (!tmp.renameTo(file)) tmp.delete()
        }
    }

    private companion object {
        const val TAG = "WaveformRepository"
        const val CACHE_DIR = "waveforms"
        const val MAGIC = 0x49574631 // "IWF1"
    }
}
