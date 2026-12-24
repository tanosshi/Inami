package com.tanos.inami.feature.shell.settings.songinfo

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.data.FileInfoField
import com.tanos.inami.data.FileWriteRequest
import com.tanos.inami.data.LocalFolderSnapshot
import com.tanos.inami.data.MetadataFileApplyPhase
import com.tanos.inami.data.MetadataService
import com.tanos.inami.data.OldFileInfo
import com.tanos.inami.data.impl.LocalFolderIndex
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import javax.inject.Inject

internal data class FolderChoice(val id: Long, val name: String, val songs: Int, val picked: Boolean)

internal data class WriteToFilesState(
    val phase: MetadataFileApplyPhase = MetadataFileApplyPhase.Idle,
    val oldInfo: OldFileInfo = OldFileInfo(),
    val fields: Set<FileInfoField> = emptySet(),
    val onlyFolders: Boolean = false,
    val folders: List<FolderChoice> = emptyList(),
    val keepOldInfo: Boolean = true,
    /** Songs whose files would change; null while they are counted. */
    val target: Int? = null,
) {
    val canStart: Boolean get() = (target ?: 0) > 0 && fields.isNotEmpty()
}

@HiltViewModel
internal class WriteToFilesViewModel @Inject constructor(
    private val metadata: MetadataService,
    folderIndex: LocalFolderIndex,
    @Dispatcher(InamiDispatcher.Default) dispatcher: CoroutineDispatcher,
) : ViewModel() {
    private data class Form(
        val fields: Set<FileInfoField> = FileInfoField.entries.toSet(),
        val onlyFolders: Boolean = false,
        val folders: Set<Long> = emptySet(),
        val keepOldInfo: Boolean = true,
    )

    private data class Library(val songs: Int, val folders: List<FolderChoice>)

    private val form = MutableStateFlow(Form())

    private val library: Flow<Library?> = combine(metadata.observeFileSongIds(), folderIndex.snapshots) { ids, snapshot ->
        Library(ids.size, snapshot.choices(ids.toHashSet()))
    }.flowOn(dispatcher).map<Library, Library?> { it }.onStart { emit(null) }

    val state: StateFlow<WriteToFilesState> = combine(form, library, metadata.metadataFileApplyState) { form, library, files ->
        val folders = library?.folders.orEmpty().map { it.copy(picked = it.id in form.folders) }
        WriteToFilesState(
            phase = files.phase,
            oldInfo = files.oldInfo,
            fields = form.fields,
            onlyFolders = form.onlyFolders,
            folders = folders,
            keepOldInfo = form.keepOldInfo,
            target = library?.let { if (form.onlyFolders) folders.filter { it.picked }.sumOf { it.songs } else it.songs },
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), WriteToFilesState())

    fun toggleField(field: FileInfoField) = form.update { it.copy(fields = it.fields.toggled(field)) }

    fun setOnlyFolders(only: Boolean) = form.update { it.copy(onlyFolders = only) }

    fun toggleFolder(id: Long) = form.update { it.copy(folders = it.folders.toggled(id)) }

    fun setKeepOldInfo(keep: Boolean) = form.update { it.copy(keepOldInfo = keep) }

    fun start() {
        if (!state.value.canStart) return
        val form = form.value
        metadata.applyToFiles(FileWriteRequest(form.fields, form.folders.takeIf { form.onlyFolders }, form.keepOldInfo))
    }

    fun stop() = metadata.stopFileApply()

    fun goOn() = metadata.continueFileApply()

    fun dismissResult() = metadata.dismissCompletedFileApply()

    fun putOldInfoBack() = metadata.putOldFileInfoBack()

    fun deleteOldInfo() = metadata.deleteOldFileInfo()

    private fun <T> Set<T>.toggled(item: T): Set<T> = if (item in this) this - item else this + item
}

/** The first level that offers a choice: a single music folder opens to what is in it. */
internal fun LocalFolderSnapshot.choices(songsWithInfo: Set<Long>): List<FolderChoice> {
    val top = tree.children(null)
    val level = top.singleOrNull()?.let { tree.children(it.id) }?.takeIf { it.isNotEmpty() } ?: top
    val counts = countsUnder(level.mapTo(HashSet()) { it.id }, songsWithInfo)
    return level.mapNotNull { folder ->
        val songs = counts[folder.id] ?: 0
        if (songs == 0) null else FolderChoice(folder.id, folder.name ?: "Folder", songs, picked = false)
    }
}
