package com.tanos.inami.feature.library.taildrive

import androidx.compose.runtime.Immutable
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tanos.inami.common.userMessage
import com.tanos.inami.data.PlayerController
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.TaildriveException
import com.tanos.inami.data.TaildriveFailure
import com.tanos.inami.data.TaildriveRepository
import com.tanos.inami.data.TaildriveUris
import com.tanos.inami.model.TaildriveFile
import com.tanos.inami.model.TaildriveFolder
import com.tanos.inami.model.TaildriveListing
import com.tanos.inami.model.TaildrivePath
import com.tanos.inami.model.TaildriveSettings
import com.tanos.inami.model.TaildriveSongLabel
import com.tanos.inami.model.TaildriveTapAction
import com.tanos.inami.model.TaildriveTransfer
import com.tanos.inami.model.songLabel
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@Immutable
data class TaildriveSongItem(
    val file: TaildriveFile,
    val label: TaildriveSongLabel,
    val playbackId: Long,
) {
    val key: String get() = file.path.key
}

sealed interface TaildriveContent {
    data object Loading : TaildriveContent

    data class Loaded(
        val listing: TaildriveListing,
        val songs: List<TaildriveSongItem>,
    ) : TaildriveContent

    data class Failed(val message: String, val failure: TaildriveFailure?) : TaildriveContent
}

data class TaildriveUiState(
    val path: TaildrivePath? = null,
    val content: TaildriveContent = TaildriveContent.Loading,
    val refreshing: Boolean = false,
    val canGoBack: Boolean = false,
    val settings: TaildriveSettings = TaildriveSettings(),
    val savedSongs: Set<String> = emptySet(),
    val transfers: Map<String, TaildriveTransfer> = emptyMap(),
    val preparingSong: String? = null,
    val playingId: Long? = null,
    val isPlaying: Boolean = false,
)

sealed interface TaildriveEvent {
    data class Message(val text: String, val opensDownloads: Boolean = false) : TaildriveEvent
    data object ChooseDownloadFolder : TaildriveEvent
}

@HiltViewModel
class TaildriveViewModel @Inject constructor(
    private val downloadFolder: com.tanos.inami.data.DownloadFolderAccess,
    private val repository: TaildriveRepository,
    private val player: PlayerController,
    settingsRepository: SettingsRepository,
    private val savedState: SavedStateHandle,
) : ViewModel() {

    private val path = MutableStateFlow<TaildrivePath?>(null)
    private val history = ArrayDeque<TaildrivePath>()
    private val content = MutableStateFlow<TaildriveContent>(TaildriveContent.Loading)
    private val refreshing = MutableStateFlow(false)
    private val preparing = MutableStateFlow<String?>(null)
    private val canGoBack = MutableStateFlow(false)
    private val cache = object : LinkedHashMap<TaildrivePath, TaildriveContent.Loaded>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<TaildrivePath, TaildriveContent.Loaded>?) =
            size > CACHED_FOLDERS
    }
    private val eventChannel = Channel<TaildriveEvent>(Channel.BUFFERED)
    val events: Flow<TaildriveEvent> = eventChannel.receiveAsFlow()

    private var loadJob: Job? = null
    private var prepareJob: Job? = null
    private var pendingAfterFolderChoice: (suspend () -> Unit)? = null

    private val browsing = combine(path, content, refreshing, canGoBack, preparing) { path, content, refreshing, back, preparing ->
        Browsing(path, content, refreshing, back, preparing)
    }
    private val playing = player.structuralState
        .map { it.currentSong?.id to it.isPlaying }
        .distinctUntilChanged()

    val uiState: StateFlow<TaildriveUiState> = combine(
        browsing,
        repository.observeSettings(),
        repository.observeSavedSongs(),
        repository.observeTransfers(),
        playing,
    ) { browsing, settings, saved, transfers, (playingId, isPlaying) ->
        TaildriveUiState(
            path = browsing.path,
            content = browsing.content,
            refreshing = browsing.refreshing,
            canGoBack = browsing.canGoBack,
            settings = settings,
            savedSongs = saved,
            transfers = transfers,
            preparingSong = browsing.preparing,
            playingId = playingId,
            isPlaying = isPlaying,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), TaildriveUiState())

    init {
        viewModelScope.launch {
            val restored = savedState.get<String>(KEY_PATH)?.let(TaildrivePath::fromKey)
            savedState.get<List<String>>(KEY_HISTORY)?.mapTo(history, TaildrivePath::fromKey)
            val start = restored ?: repository.observeSettings().first().startFolder ?: TaildrivePath.ROOT
            show(start, enterSingleTailnet = restored == null)
        }
    }

    fun open(folder: TaildriveFolder) {
        val current = path.value ?: return
        history.addLast(current)
        show(folder.path)
    }

    fun jumpTo(target: TaildrivePath) {
        val current = path.value ?: return
        if (target == current) return
        history.addLast(current)
        show(target)
    }

    fun openAddress(input: String): Boolean {
        val target = TaildriveUris.parse(input)?.takeIf { it.depth > 0 } ?: return false
        if (target == path.value) refresh() else jumpTo(target)
        return true
    }

    fun back(): Boolean {
        val previous = history.removeLastOrNull() ?: return false
        show(previous)
        return true
    }

    fun refresh() {
        path.value?.let { load(it, force = true) }
    }

    fun onSongClick(song: TaildriveSongItem) {
        val state = uiState.value
        if (state.preparingSong == song.key) return
        if (state.settings.tapAction == TaildriveTapAction.DOWNLOAD_FIRST && song.key !in state.savedSongs) {
            saveAndPlay(song)
        } else {
            stream(song)
        }
    }

    fun stream(song: TaildriveSongItem) {
        val loaded = loaded() ?: return
        cancelPreparing()
        viewModelScope.launch { playFolder(loaded, startAt = song) }
    }

    fun saveAndPlay(song: TaildriveSongItem) {
        val loaded = loaded() ?: return
        cancelPreparing()
        preparing.value = song.key
        prepareJob = viewModelScope.launch {
            try {
                repository.prepareDownload(song.file).collect { transfer ->
                    when (transfer) {
                        is TaildriveTransfer.Completed -> playFolder(loaded, startAt = song)
                        is TaildriveTransfer.Failed -> if (transfer.needsDownloadFolder) {
                            askForDownloadFolder { saveAndPlay(song) }
                        } else {
                            eventChannel.send(TaildriveEvent.Message(transfer.message))
                        }
                        else -> Unit
                    }
                }
            } finally {
                if (preparing.value == song.key) preparing.value = null
            }
        }
    }

    fun cancelPreparing() {
        val key = preparing.value ?: return
        prepareJob?.cancel()
        preparing.value = null
        viewModelScope.launch { runCatching { repository.cancelTransfer(TaildrivePath.fromKey(key)) } }
    }

    fun save(song: TaildriveSongItem) = startDownload("Saving “${song.label.title}”") {
        repository.download(song.file)
    }

    fun saveFolder(folder: TaildrivePath? = null) {
        val target = folder ?: path.value ?: return
        startDownload("Saving “${target.name}” and its subfolders") { repository.downloadFolder(target) }
    }

    fun cancelTransfer(target: TaildrivePath) {
        if (target.key == preparing.value) return cancelPreparing()
        viewModelScope.launch { runCatching { repository.cancelTransfer(target) } }
    }

    fun playAll(shuffle: Boolean) {
        val loaded = loaded() ?: return
        cancelPreparing()
        viewModelScope.launch { playFolder(loaded, startAt = null, shuffle = shuffle) }
    }

    fun playNext(song: TaildriveSongItem) {
        val loaded = loaded() ?: return
        viewModelScope.launch {
            val spec = repository.prepareStreaming(listOf(song.file), loaded.listing.artworkUrl).firstOrNull() ?: return@launch
            player.playNext(spec)
            eventChannel.send(TaildriveEvent.Message("“${song.label.title}” plays next"))
        }
    }

    fun setStartFolder(target: TaildrivePath?) {
        viewModelScope.launch {
            repository.setStartFolder(target)
            eventChannel.send(
                TaildriveEvent.Message(
                    if (target == null) "Taildrive opens at the top again" else "Taildrive opens at “${target.name}”",
                ),
            )
        }
    }

    /** Where the folder picker opens, so confirming the known folder takes one tap. */
    val currentDownloadFolder: StateFlow<String?> = settingsRepository.observeSettings().map { it.downloadTreeUri }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    fun onDownloadFolderChosen(treeUri: String) {
        val retry = pendingAfterFolderChoice
        pendingAfterFolderChoice = null
        viewModelScope.launch {
            downloadFolder.choose(treeUri)
            retry?.invoke()
        }
    }

    fun onDownloadFolderDeclined() {
        pendingAfterFolderChoice = null
    }

    private fun show(target: TaildrivePath, enterSingleTailnet: Boolean = false) {
        path.value = target
        canGoBack.value = history.isNotEmpty()
        savedState[KEY_PATH] = target.key
        savedState[KEY_HISTORY] = history.takeLast(MAX_SAVED_HISTORY).map(TaildrivePath::key)
        load(target, force = false, enterSingleTailnet = enterSingleTailnet)
    }

    private fun load(target: TaildrivePath, force: Boolean, enterSingleTailnet: Boolean = false) {
        loadJob?.cancel()
        val cached = cache[target]
        if (cached != null && !force) {
            content.value = cached
            refreshing.value = false
            return
        }
        if (cached == null) content.value = TaildriveContent.Loading
        refreshing.value = force
        loadJob = viewModelScope.launch {
            try {
                val listing = repository.list(target)
                val onlyTailnet = listing.folders.singleOrNull()
                if (enterSingleTailnet && target.depth == 0 && onlyTailnet != null && listing.songs.isEmpty()) {
                    // Nearly everyone is in one tailnet; skip the level that would only list it.
                    show(onlyTailnet.path)
                    return@launch
                }
                val loaded = TaildriveContent.Loaded(listing, listing.songs.map(::songItem))
                cache[target] = loaded
                content.value = loaded
            } catch (error: CancellationException) {
                throw error
            } catch (error: Throwable) {
                val message = error.userMessage ?: "Couldn't open this folder."
                if (cached != null) {
                    content.value = cached
                    eventChannel.send(TaildriveEvent.Message(message))
                } else {
                    content.value = TaildriveContent.Failed(message, (error as? TaildriveException)?.failure)
                }
            } finally {
                if (path.value == target) refreshing.value = false
            }
        }
    }

    private suspend fun playFolder(loaded: TaildriveContent.Loaded, startAt: TaildriveSongItem?, shuffle: Boolean = false) {
        val files = loaded.songs.map(TaildriveSongItem::file).let { if (shuffle) it.shuffled() else it }
        if (files.isEmpty()) return
        val specs = try {
            repository.prepareStreaming(files, loaded.listing.artworkUrl)
        } catch (error: CancellationException) {
            throw error
        } catch (error: Throwable) {
            eventChannel.send(TaildriveEvent.Message(error.userMessage ?: "Couldn't start playback."))
            return
        }
        val index = startAt?.let { song -> files.indexOfFirst { it.path == song.file.path } }?.coerceAtLeast(0) ?: 0
        player.setQueue(specs, index)
    }

    private fun startDownload(message: String, start: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                start()
                eventChannel.send(TaildriveEvent.Message(message, opensDownloads = true))
            } catch (error: CancellationException) {
                throw error
            } catch (error: TaildriveException) {
                if (error.failure == TaildriveFailure.NO_DOWNLOAD_FOLDER) {
                    askForDownloadFolder { startDownload(message, start) }
                } else {
                    eventChannel.send(TaildriveEvent.Message(error.message.orEmpty()))
                }
            } catch (error: Throwable) {
                eventChannel.send(TaildriveEvent.Message(error.userMessage ?: "Couldn't start the download."))
            }
        }
    }

    private suspend fun askForDownloadFolder(retry: () -> Unit) {
        pendingAfterFolderChoice = { retry() }
        eventChannel.send(TaildriveEvent.ChooseDownloadFolder)
    }

    private fun loaded(): TaildriveContent.Loaded? = content.value as? TaildriveContent.Loaded

    private fun songItem(file: TaildriveFile) = TaildriveSongItem(
        file = file,
        label = file.path.songLabel(),
        playbackId = TaildriveUris.mediaId(file.path).hashCode().toLong(),
    )

    private data class Browsing(
        val path: TaildrivePath?,
        val content: TaildriveContent,
        val refreshing: Boolean,
        val canGoBack: Boolean,
        val preparing: String?,
    )

    private companion object {
        const val KEY_PATH = "taildrive_path"
        const val KEY_HISTORY = "taildrive_history"
        const val CACHED_FOLDERS = 24
        const val MAX_SAVED_HISTORY = 32
    }
}
