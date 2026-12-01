package com.tanos.inami.data.analysis

import android.content.Context
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.os.PowerManager
import android.util.Log
import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.log10

/**
 * Rough loudness for local songs without ReplayGain tags. Decodes three short slices instead of
 * the whole file and reports the gated mean power in dBFS, which tracks LUFS closely enough to
 * tell a loud master from a quiet one. Results persist so each song is measured once.
 */
@Singleton
class LoudnessProbe @Inject constructor(
    @ApplicationContext private val context: Context,
    private val decoder: PcmDecoder,
    @Dispatcher(InamiDispatcher.IO) private val ioDispatcher: CoroutineDispatcher,
) {
    data class Target(val songId: Long, val uri: Uri)

    private class Estimate(val uriHash: Int, val loudnessLufs: Float)

    private val estimates = ConcurrentHashMap<Long, Estimate>()
    private val failed = ConcurrentHashMap.newKeySet<Long>()
    private val loadLock = Mutex()
    private val measureLock = Mutex()
    @Volatile private var loaded = false
    @Volatile private var dirty = false

    fun cached(songId: Long, uri: Uri): Double? =
        estimates[songId]?.takeIf { it.uriHash == uri.hashCode() }?.loudnessLufs?.toDouble()

    /** Measures every target not known yet, one at a time. Returns whether anything new became known. */
    /** A definition change or a reset must not be answered from the old cache. */
    suspend fun forgetAll() = withContext(ioDispatcher) {
        measureLock.withLock {
            estimates.clear()
            failed.clear()
            dirty = true
            persist()
        }
    }

    suspend fun measure(targets: List<Target>): Boolean = withContext(ioDispatcher) {
        ensureLoaded()
        var learned = false
        measureLock.withLock {
            try {
                for (target in targets) {
                    if (cached(target.songId, target.uri) != null) {
                        learned = true
                        continue
                    }
                    if (target.songId in failed || isPowerSaving()) continue
                    currentCoroutineContext().ensureActive()
                    val loudness = estimate(target.uri)
                    if (loudness == null) {
                        failed += target.songId
                        continue
                    }
                    estimates[target.songId] = Estimate(target.uri.hashCode(), loudness)
                    dirty = true
                    learned = true
                }
            } finally {
                if (dirty) persist()
            }
        }
        learned
    }

    private suspend fun estimate(uri: Uri): Float? {
        val durationUs = durationUs(uri) ?: return null
        val windows = if (durationUs < MIN_SAMPLED_DURATION_US) {
            listOf(0L to minOf(durationUs, SHORT_TRACK_WINDOW_US))
        } else {
            SAMPLE_POSITIONS.map { fraction ->
                val start = (durationUs * fraction).toLong()
                start to start + SAMPLE_WINDOW_US
            }
        }
        val meter = PowerMeter()
        return try {
            windows.forEach { (start, end) ->
                meter.resetBlock()
                decoder.decode(uri, start, end, onFormat = meter::setFormat, onSamples = meter::add)
            }
            meter.loudnessDbfs()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Log.w(TAG, "Loudness probe failed for $uri", error)
            null
        }
    }

    private fun durationUs(uri: Uri): Long? {
        val extractor = MediaExtractor()
        return try {
            extractor.setDataSource(context, uri, null)
            (0 until extractor.trackCount)
                .map(extractor::getTrackFormat)
                .firstOrNull { it.getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true }
                ?.takeIf { it.containsKey(MediaFormat.KEY_DURATION) }
                ?.getLong(MediaFormat.KEY_DURATION)
                ?.takeIf { it > 0L }
        } catch (_: Exception) {
            null
        } finally {
            runCatching { extractor.release() }
        }
    }

    private fun isPowerSaving(): Boolean =
        context.getSystemService(PowerManager::class.java)?.isPowerSaveMode == true

    private suspend fun ensureLoaded() {
        if (loaded) return
        loadLock.withLock {
            if (loaded) return
            runCatching {
                val file = cacheFile()
                if (file.exists()) {
                    DataInputStream(file.inputStream().buffered()).use { input ->
                        if (input.readInt() == MAGIC) {
                            repeat(input.readInt().coerceIn(0, MAX_ENTRIES)) {
                                val songId = input.readLong()
                                estimates.putIfAbsent(songId, Estimate(input.readInt(), input.readFloat()))
                            }
                        }
                    }
                }
            }
            loaded = true
        }
    }

    private fun persist() {
        dirty = false
        runCatching {
            if (estimates.size > MAX_ENTRIES) {
                estimates.keys.take(estimates.size - MAX_ENTRIES).forEach(estimates::remove)
            }
            val file = cacheFile()
            file.parentFile?.mkdirs()
            val tmp = File(file.parentFile, "${file.name}.tmp")
            val snapshot = estimates.entries.toList()
            DataOutputStream(tmp.outputStream().buffered()).use { output ->
                output.writeInt(MAGIC)
                output.writeInt(snapshot.size)
                snapshot.forEach { (songId, estimate) ->
                    output.writeLong(songId)
                    output.writeInt(estimate.uriHash)
                    output.writeFloat(estimate.loudnessLufs)
                }
            }
            if (!tmp.renameTo(file)) {
                file.delete()
                if (!tmp.renameTo(file)) tmp.delete()
            }
        }
    }

    private fun cacheFile(): File = File(context.noBackupFilesDir, CACHE_FILE)

    /** Mean power over 400 ms blocks, skipping near-silent ones so fades and gaps don't drag it down. */
    private class PowerMeter {
        private var blockSize = 0
        private var blockFill = 0
        private var blockSum = 0.0
        private var gatedSum = 0.0
        private var gatedBlocks = 0

        fun setFormat(format: PcmDecoder.PcmFormat) {
            blockSize = (format.sampleRate * format.channels * BLOCK_SECONDS).toInt().coerceAtLeast(1)
        }

        fun resetBlock() {
            blockFill = 0
            blockSum = 0.0
        }

        fun add(samples: ShortArray, count: Int) {
            if (blockSize == 0) return
            for (index in 0 until count) {
                val sample = samples[index] / PCM_FULL_SCALE
                blockSum += sample * sample
                if (++blockFill == blockSize) {
                    val power = blockSum / blockSize
                    if (power > SILENCE_POWER) {
                        gatedSum += power
                        gatedBlocks++
                    }
                    resetBlock()
                }
            }
        }

        fun loudnessDbfs(): Float =
            if (gatedBlocks == 0) SILENT_LUFS else (10.0 * log10(gatedSum / gatedBlocks)).toFloat()
    }

    private companion object {
        const val TAG = "LoudnessProbe"
        const val CACHE_FILE = "smart_shuffle_loudness.bin"
        const val MAGIC = 0x494C5031 // "ILP1"
        const val MAX_ENTRIES = 20_000
        val SAMPLE_POSITIONS = listOf(0.2, 0.45, 0.7)
        const val SAMPLE_WINDOW_US = 4_000_000L
        const val SHORT_TRACK_WINDOW_US = 12_000_000L
        const val MIN_SAMPLED_DURATION_US = 30_000_000L
        const val BLOCK_SECONDS = 0.4
        const val PCM_FULL_SCALE = 32_768.0
        const val SILENCE_POWER = 1e-5 // -50 dBFS
        const val SILENT_LUFS = -60f
    }
}
