package com.tanos.inami.data

import com.tanos.inami.common.ApplicationScope
import com.tanos.inami.data.impl.LocalFolderIndex
import com.tanos.inami.data.metadata.FetchedImageStore
import com.tanos.inami.data.work.FileWriteQueue
import com.tanos.inami.model.EditedField
import com.tanos.inami.model.Song
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.net.URI
import javax.inject.Inject
import javax.inject.Provider
import javax.inject.Singleton

sealed interface FileWriteEnd {
    data class Finished(val applied: Int, val failed: Int, val restoring: Boolean) : FileWriteEnd
    data object NeedsAccess : FileWriteEnd
    data object NothingToDo : FileWriteEnd
}

/**
 * Writes the info Inami found into music files, or puts back what they held before. One run at a time; it is kept on
 * disk, so it goes on after the app was ended and waits, without holding up the phone, when Android has to be asked.
 */
@Singleton
class MetadataFileApplyController @Inject constructor(
    private val metadataRepository: MetadataRepository,
    private val tagEditRepository: TagEditRepository,
    private val oldFileInfo: OldFileInfoRepository,
    private val folders: LocalFolderIndex,
    private val runs: FileWriteRunStore,
    private val queue: Provider<FileWriteQueue>,
    @ApplicationScope private val applicationScope: CoroutineScope,
) {
    private val phase = MutableStateFlow<MetadataFileApplyPhase>(MetadataFileApplyPhase.Idle)
    private val unfinished = MutableStateFlow(UnfinishedFiles())

    /** Guards the run on disk against a start, a stop and the worker at the same time. */
    private val mutex = Mutex()

    val state: StateFlow<MetadataFileApplyState> = combine(phase, oldFileInfo.summary, unfinished, ::MetadataFileApplyState)
        .stateIn(applicationScope, SharingStarted.Eagerly, MetadataFileApplyState())

    /** Both only with [mutex]. */
    private var loaded = false
    private var current: FileWriteRun? = null

    init {
        applicationScope.launch {
            unfinished.value = UnfinishedFiles(tagEditRepository.finishInterrupted())
            oldFileInfo.refresh()
            mutex.withLock {
                val run = current() ?: return@withLock
                phase.value = run.phase()
                if (run.waitingFor == null) queue.get().resume()
            }
        }
    }

    fun start(request: FileWriteRequest) = begin(request)

    fun putOldInfoBack() = begin(null)

    private fun begin(request: FileWriteRequest?) = locked {
        if (current() != null) return@locked
        val run = FileWriteRun(id = UUID.randomUUID().toString(), request = request)
        replace(run)
        phase.value = run.phase()
        queue.get().start()
    }

    fun deleteOldInfo() = locked { if (current()?.restoring != true) oldFileInfo.deleteAll() }

    fun resumeAfterPermissionGrant() = locked {
        val run = current()?.takeIf { it.waitingFor != null }?.copy(waitingFor = null) ?: return@locked
        replace(run)
        phase.value = run.phase()
        queue.get().start()
    }

    /** Files that are written stay written. */
    fun stop() = locked {
        val run = current() ?: return@locked
        replace(null)
        phase.value = if (run.completed > 0) run.finished() else MetadataFileApplyPhase.Idle
        queue.get().stop()
        oldFileInfo.refresh()
    }

    fun dismissCompleted() {
        phase.compareAndSet(phase.value as? MetadataFileApplyPhase.Completed ?: return, MetadataFileApplyPhase.Idle)
    }

    fun finishUnfinished() {
        applicationScope.launch { unfinished.value = UnfinishedFiles(tagEditRepository.finishInterrupted(), triedAgain = true) }
    }

    /** The finished copies stay and are tried again at every start; only the notice goes. */
    fun dismissUnfinished() {
        unfinished.value = UnfinishedFiles()
        applicationScope.launch { tagEditRepository.stopMentioningUnfinished() }
    }

    private fun locked(action: suspend () -> Unit) {
        applicationScope.launch { mutex.withLock { action() } }
    }

    private suspend fun current(): FileWriteRun? {
        if (!loaded) current = runs.load()
        loaded = true
        return current
    }

    private suspend fun replace(run: FileWriteRun?) {
        current = run
        loaded = true
        if (run == null) runs.clear() else runs.save(run)
    }

    /** Called by the worker. A song that is being written is always finished, also when the run is stopped. */
    suspend fun run(onProgress: (done: Int, total: Int) -> Unit): FileWriteEnd {
        var run = mutex.withLock { current() } ?: return FileWriteEnd.NothingToDo
        if (run.waitingFor != null) return FileWriteEnd.NeedsAccess
        val items = remaining(run)
        run = run.copy(total = run.completed + items.size)
        for ((index, item) in items.withIndex()) {
            currentCoroutineContext().ensureActive()
            val target = target(run, item)
            if (!show(run, target?.title)) return FileWriteEnd.NothingToDo
            onProgress(run.completed, run.total)
            val result = target?.let { withContext(NonCancellable) { attempt(it) } }
            if (result is TagWriteResult.NeedsSafGrant && run.asked != item) {
                val access = accessFor(checkNotNull(target), items.subList(index, items.size), run)
                if (access != null) {
                    val waiting = run.copy(asked = item, waitingFor = access, waitingTitle = target.title)
                    return if (keep(waiting)) FileWriteEnd.NeedsAccess else FileWriteEnd.NothingToDo
                }
            }
            run = when (result) {
                TagWriteResult.Success -> run.copy(applied = run.applied + 1, last = item)
                // The song left the library or the old info is gone.
                null -> run.copy(total = run.total - 1, last = item)
                is TagWriteResult.Failed -> run.failedAt(item, target?.title.orEmpty(), result.reason)
                is TagWriteResult.NeedsSafGrant -> run.failedAt(item, target?.title.orEmpty(), "Android didn't let Inami change the file")
            }
            if (!keep(run)) return FileWriteEnd.NothingToDo
        }
        mutex.withLock {
            if (current()?.id != run.id) return FileWriteEnd.NothingToDo
            replace(null)
            phase.value = run.finished()
        }
        if (run.restoring) oldFileInfo.deleteUnusedCovers() else oldFileInfo.refresh()
        return FileWriteEnd.Finished(run.applied, run.failed, run.restoring)
    }

    /** False when the run was stopped meanwhile. */
    private suspend fun keep(run: FileWriteRun): Boolean = withContext(NonCancellable) {
        mutex.withLock {
            if (current()?.id != run.id) return@withLock false
            replace(run)
            if (run.waitingFor != null) phase.value = run.phase()
            true
        }
    }

    private suspend fun show(run: FileWriteRun, title: String?): Boolean = mutex.withLock {
        if (current()?.id != run.id) return@withLock false
        if (title != null) phase.value = run.applying(title)
        true
    }

    private class Target(val title: String, val sourceUri: String, val write: suspend () -> TagWriteResult)

    private suspend fun attempt(target: Target): TagWriteResult = try {
        target.write()
    } catch (error: CancellationException) {
        throw error
    } catch (_: Exception) {
        TagWriteResult.Failed("This file couldn't be changed")
    }

    private suspend fun remaining(run: FileWriteRun): List<String> {
        val request = run.request ?: return oldFileInfo.keys().filter { run.last == null || it > run.last }
        if (request.change != null) {
            return request.songIds.filter { it > (run.last?.toLongOrNull() ?: Long.MIN_VALUE) }.sorted().map(Long::toString)
        }
        val chosen = request.folderIds?.let { ids -> folders.snapshots.first().songIdsUnder(ids) }
        val last = run.last?.toLongOrNull() ?: Long.MIN_VALUE
        return metadataRepository.observeFileSongIds().first()
            .filter { it > last && (chosen == null || it in chosen) }
            .sorted()
            .map(Long::toString)
    }

    private suspend fun target(run: FileWriteRun, item: String): Target? {
        val request = run.request
        if (request == null) {
            val old = oldFileInfo.find(item) ?: return null
            return Target(old.title, old.sourceUri) { oldFileInfo.putBack(item) }
        }
        val song = metadataRepository.songsForFiles(listOf(item.toLong())).firstOrNull() ?: return null
        request.change?.let { change ->
            return Target(song.title, song.sourceUri) { tagEditRepository.write(change.toRequest(song.id)) }
        }
        return Target(song.title, song.sourceUri) {
            val metadata = metadataRepository.observe(song.id).first()
            val cover = if (FileInfoField.COVER in request.fields) coverPath(song) else null
            tagEditRepository.write(enrichedTagEditRequest(song, metadata, cover, request.fields, request.keepOldInfo))
        }
    }

    /** Only covers Inami found: one that came with the file is already in it. */
    private suspend fun coverPath(song: Song): String? {
        val cover = song.artworkUri ?: return null
        return when {
            FetchedImageStore.isStoredCopy(cover) -> runCatching { URI(cover).path }.getOrNull() ?: cover
            cover.startsWith("http") -> metadataRepository.cachedArtworkUri(cover)
            else -> null
        }
    }

    /** Android asks once for many files of its media library, so the songs that follow go into the same question. */
    private suspend fun accessFor(target: Target, items: List<String>, run: FileWriteRun): FileWriteAccess? {
        val access = fileWriteAccess(target.sourceUri)
        if (access !is FileWriteAccess.MediaFiles) return access
        val next = items.subList(1, items.size.coerceAtMost(MAX_FILES_PER_QUESTION))
        val following = if (run.restoring) {
            next.mapNotNull { oldFileInfo.find(it)?.sourceUri }
        } else {
            metadataRepository.songsForFiles(next.map(String::toLong)).map(Song::sourceUri)
        }
        return FileWriteAccess.MediaFiles(access.uris + following.filter(String::isMediaLibraryUri))
    }

    private fun FileWriteRun.failedAt(item: String, title: String, reason: String) = copy(
        failed = failed + 1,
        problem = problem ?: reason,
        failedTitles = if (failedTitles.size < MAX_FAILED_TITLES) failedTitles + title else failedTitles,
        last = item,
    )

    private fun FileWriteRun.applying(title: String?) =
        MetadataFileApplyPhase.Applying(title, completed, total, applied, failed, restoring)

    private fun FileWriteRun.finished() = MetadataFileApplyPhase.Completed(applied, failed, total, restoring, problem, failedTitles)

    private fun FileWriteRun.phase(): MetadataFileApplyPhase = waitingFor?.let {
        MetadataFileApplyPhase.PermissionDenied(it, waitingTitle, completed, total, applied, failed, restoring)
    } ?: applying(null)

    private companion object {
        /** Android refuses more than 2000 in one question. */
        const val MAX_FILES_PER_QUESTION = 1_000
        const val MAX_FAILED_TITLES = 5
    }
}

internal fun SharedTagChange.toRequest(songId: Long) = TagEditRequest(
    songId = songId,
    newArtist = artist,
    newAlbum = album,
    newGenre = genres,
    newYear = year,
    userEdit = true,
    typedFields = buildSet {
        if (artist != null) add(EditedField.ARTIST)
        if (album != null) add(EditedField.ALBUM)
        if (genres != null) add(EditedField.GENRES)
        if (year != null) add(EditedField.YEAR)
    },
)
