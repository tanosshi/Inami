package com.tanos.inami.data.metadata

import android.content.Context
import androidx.core.content.edit
import coil3.disk.DiskCache
import coil3.disk.directory
import com.tanos.inami.model.CacheLimits
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import okio.FileSystem
import okio.Path
import okio.Path.Companion.toOkioPath

/**
 * The one cover store every image loader shares, so no cover is downloaded or kept twice and clearing it clears all
 * of them. Coil fixes a cache's size when it opens, so [resize] opens it again; the limit is kept in its own small
 * file because the first cover is needed before the settings are read.
 */
@Singleton
class ArtworkDiskCache internal constructor(
    private val folder: File,
    private val readLimit: () -> Long,
    private val saveLimit: (Long) -> Unit,
) : DiskCache {
    @Inject
    constructor(@ApplicationContext context: Context) : this(
        folder = File(context.cacheDir, FOLDER),
        readLimit = { limitStore(context).getLong(LIMIT, CacheLimits().coverBytes) },
        saveLimit = { bytes -> limitStore(context).edit { putLong(LIMIT, bytes) } },
    )

    private val lock = Any()
    private var opened: DiskCache? = null

    override val size: Long get() = use { it.size }
    override val maxSize: Long get() = use { it.maxSize }
    override val directory: Path = folder.toOkioPath()
    override val fileSystem: FileSystem = FileSystem.SYSTEM

    override fun openSnapshot(key: String): DiskCache.Snapshot? = use { it.openSnapshot(key) }

    override fun openEditor(key: String): DiskCache.Editor? = use { it.openEditor(key) }

    override fun remove(key: String): Boolean = use { it.remove(key) }

    override fun clear() = use { it.clear() }

    override fun shutdown(): Unit = synchronized(lock) {
        opened?.shutdown()
        opened = null
    }

    /** Blocking disk work when the limit changed; covers used longest ago go until the rest fits. */
    fun resize(bytes: Long): Unit = synchronized(lock) {
        if (bytes == readLimit()) return
        saveLimit(bytes)
        shutdown()
        // Closing trims a cache to its size, but only one whose files have been read.
        open(bytes).run {
            size
            shutdown()
        }
    }

    // Held for every call, so none reaches a cache [resize] has just closed.
    private inline fun <T> use(action: (DiskCache) -> T): T = synchronized(lock) {
        action(opened ?: open(readLimit()).also { opened = it })
    }

    private fun open(bytes: Long): DiskCache = DiskCache.Builder().directory(folder).maxSizeBytes(bytes).build()

    private companion object {
        const val FOLDER = "inami_artwork_cache"
        const val LIMIT = "bytes"

        fun limitStore(context: Context) = context.getSharedPreferences("cover_cache_limit", Context.MODE_PRIVATE)
    }
}
