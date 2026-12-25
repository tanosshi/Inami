package com.tanos.inami.data.storage

import android.content.Context
import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.common.diagnostics.CrashReports
import com.tanos.inami.data.DownloadRepository
import com.tanos.inami.data.StorageCleaner
import com.tanos.inami.data.metadata.ArtworkDiskCache
import com.tanos.inami.model.CacheLimits
import com.tanos.inami.model.StorageCleanTarget
import dagger.Lazy
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

/** The on-disk artwork cache; covers come back from their files or the network as they scroll into view. */
internal class ArtworkCacheCleaner @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val covers: Lazy<ArtworkDiskCache>,
    @param:Dispatcher(InamiDispatcher.IO) private val io: CoroutineDispatcher,
) : StorageCleaner {
    override val target = StorageCleanTarget.ARTWORK_CACHE

    override suspend fun sizeBytes(): Long = withContext(io) { StorageFolders.artworkCache(context).treeSize() }

    override suspend fun clean(): Long = withContext(io) {
        val before = sizeBytes()
        covers.get().clear()
        (before - sizeBytes()).coerceAtLeast(0L)
    }

    override suspend fun limitTo(limits: CacheLimits) = withContext(io) { covers.get().resize(limits.coverBytes) }
}

/**
 * Leftovers from downloads, imports, shares and tag edits. Anything touched in the last hour may belong to work in
 * flight, and download folders stay untouched while a download runs.
 */
internal class TemporaryFilesCleaner @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val downloads: Lazy<DownloadRepository>,
    @param:Dispatcher(InamiDispatcher.IO) private val io: CoroutineDispatcher,
) : StorageCleaner {
    override val target = StorageCleanTarget.TEMPORARY_FILES

    override suspend fun sizeBytes(): Long = withContext(io) { staleFiles().sumOf(File::length) }

    override suspend fun clean(): Long = withContext(io) {
        var freed = 0L
        staleFiles().forEach { file ->
            val length = file.length()
            if (file.delete()) freed += length
        }
        StorageFolders.temporaryRoots(context, includeDownloadWork = true).forEach(::pruneEmptyChildren)
        freed
    }

    private suspend fun staleFiles(): List<File> {
        val busy = runCatching { downloads.get().observeActiveDownloadCount().first() > 0 }.getOrDefault(true)
        val cutoff = System.currentTimeMillis() - ACTIVE_WINDOW_MS
        val inFolders = StorageFolders.temporaryRoots(context, includeDownloadWork = !busy)
            .flatMap { root -> if (root.exists()) root.walkTopDown().filter(File::isFile).toList() else emptyList() }
        val loose = context.cacheDir.listFiles { file -> file.isFile && file.name.startsWith(TAG_EDIT_PREFIX) }.orEmpty()
        return (inFolders + loose).filter { it.lastModified() < cutoff }
    }

    private fun pruneEmptyChildren(root: File) {
        root.listFiles()?.filter(File::isDirectory)?.forEach { child ->
            pruneEmptyChildren(child)
            if (child.list()?.isEmpty() == true) child.delete()
        }
    }

    private companion object {
        const val ACTIVE_WINDOW_MS = 60L * 60L * 1000L
        const val TAG_EDIT_PREFIX = "tagedit_"
    }
}

internal class CrashReportsCleaner @Inject constructor(
    @param:ApplicationContext private val context: Context,
    @param:Dispatcher(InamiDispatcher.IO) private val io: CoroutineDispatcher,
) : StorageCleaner {
    override val target = StorageCleanTarget.CRASH_REPORTS

    override suspend fun sizeBytes(): Long = withContext(io) { StorageFolders.crashReports(context).treeSize() }

    override suspend fun clean(): Long = withContext(io) {
        val before = sizeBytes()
        CrashReports.clear(context)
        (before - sizeBytes()).coerceAtLeast(0L)
    }
}
