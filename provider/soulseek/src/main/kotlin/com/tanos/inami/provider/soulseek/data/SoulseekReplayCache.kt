package com.tanos.inami.provider.soulseek.data

import android.content.Context
import com.tanos.inami.provider.soulseek.share.SoulseekShareSettings
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
internal class SoulseekReplayCache @Inject constructor(
    @ApplicationContext context: Context,
    private val settings: SoulseekShareSettings,
) {
    private val dir = File(context.cacheDir, DIR)

    private val limitBytes: Long get() = settings.config.value.replayCacheMb.toLong() * 1024 * 1024

    @Synchronized
    fun keep(songKey: String, file: File) {
        if (limitBytes <= 0L || !file.isFile || file.length() <= 0L) return
        dir.mkdirs()
        val target = File(dir, "${hashOf(songKey)}.${file.extension.lowercase().ifBlank { "bin" }}")
        if (!file.renameTo(target)) return
        target.setLastModified(System.currentTimeMillis())
        trim()
    }

    @Synchronized
    fun find(songKey: String): File? {
        if (limitBytes <= 0L) return null
        val hash = hashOf(songKey)
        return dir.listFiles { candidate -> candidate.nameWithoutExtension == hash }?.firstOrNull()
            ?.also { it.setLastModified(System.currentTimeMillis()) }
    }

    @Synchronized
    fun sizeBytes(): Long = dir.listFiles()?.sumOf { it.length() } ?: 0L

    @Synchronized
    fun clear() {
        dir.listFiles()?.forEach { runCatching { it.delete() } }
    }

    @Synchronized
    fun trim() {
        val limit = limitBytes
        val files = dir.listFiles()?.sortedByDescending { it.lastModified() } ?: return
        var bytes = 0L
        files.forEachIndexed { index, cached ->
            bytes += cached.length()
            if (index >= MAX_FILES || bytes > limit) cached.delete()
        }
    }

    private fun hashOf(value: String): String {
        var hash = FNV_OFFSET
        value.forEach { char -> hash = (hash xor char.code.toLong()) * FNV_PRIME }
        return hash.toULong().toString(16)
    }

    companion object {
        const val DIR = "soulseek_replay"
        const val MAX_FILES = 500
        val SIZE_OPTIONS_MB = listOf(0, 500, 1024, 2048, 5120)
        const val DEFAULT_MB = 2048
        private const val FNV_OFFSET = -0x340d631b7bdddcdbL
        private const val FNV_PRIME = 0x100000001b3L
    }
}
