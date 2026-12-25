package com.tanos.inami.playback.storage

import android.content.Context
import androidx.media3.common.util.UnstableApi
import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.data.StorageCleaner
import com.tanos.inami.model.CacheLimits
import com.tanos.inami.model.StorageCleanTarget
import com.tanos.inami.playback.analysis.WaveformRepositoryImpl
import com.tanos.inami.playback.queue.StreamMediaCache
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext

/**
 * Media3's stream cache plus Soulseek's stream spill files. The SimpleCache is cleared through its own API so its
 * index stays consistent; Soulseek files younger than [ACTIVE_WINDOW_MS] may still be feeding playback and stay.
 */
@UnstableApi
class StreamCacheCleaner @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val streamMediaCache: StreamMediaCache,
    @param:Dispatcher(InamiDispatcher.IO) private val io: CoroutineDispatcher,
) : StorageCleaner {
    override val target = StorageCleanTarget.STREAM_CACHE

    private val mediaDir get() = File(context.cacheDir, MEDIA_CACHE_DIR)
    private val soulseekDir get() = File(context.cacheDir, SOULSEEK_STREAM_DIR)
    private val replayDir get() = File(context.cacheDir, SOULSEEK_REPLAY_DIR)

    override suspend fun sizeBytes(): Long = withContext(io) {
        mediaDir.treeSize() + staleFiles(soulseekDir).sumOf(File::length) + replayDir.treeSize()
    }

    override suspend fun clean(): Long = withContext(io) {
        val before = sizeBytes()
        val cache = streamMediaCache.cache
        cache.keys.toList().forEach { key -> runCatching { cache.removeResource(key) } }
        staleFiles(soulseekDir).forEach { runCatching { it.delete() } }
        replayDir.listFiles()?.forEach { runCatching { it.delete() } }
        (before - sizeBytes()).coerceAtLeast(0L)
    }

    override suspend fun limitTo(limits: CacheLimits) = withContext(io) { streamMediaCache.limitTo(limits.streamBytes) }

    private fun staleFiles(dir: File): List<File> {
        val cutoff = System.currentTimeMillis() - ACTIVE_WINDOW_MS
        return dir.listFiles()?.filter { it.isFile && it.lastModified() < cutoff }.orEmpty()
    }

    private companion object {
        const val MEDIA_CACHE_DIR = "media_stream_cache"
        const val SOULSEEK_STREAM_DIR = "soulseek_stream"
        const val SOULSEEK_REPLAY_DIR = "soulseek_replay"
        const val ACTIVE_WINDOW_MS = 60L * 60L * 1000L
    }
}

/** Seek-bar waveforms; each one is rebuilt from the audio the next time its song plays. */
class WaveformCacheCleaner @Inject constructor(
    @param:ApplicationContext private val context: Context,
    @param:Dispatcher(InamiDispatcher.IO) private val io: CoroutineDispatcher,
) : StorageCleaner {
    override val target = StorageCleanTarget.WAVEFORMS

    private val dir get() = File(context.cacheDir, WaveformRepositoryImpl.CACHE_DIR)

    override suspend fun sizeBytes(): Long = withContext(io) { dir.treeSize() }

    override suspend fun clean(): Long = withContext(io) {
        var freed = 0L
        dir.listFiles()?.forEach { file ->
            val length = file.length()
            if (file.isFile && file.delete()) freed += length
        }
        freed
    }
}

private fun File.treeSize(): Long =
    if (!exists()) 0L else walkTopDown().filter(File::isFile).sumOf(File::length)
