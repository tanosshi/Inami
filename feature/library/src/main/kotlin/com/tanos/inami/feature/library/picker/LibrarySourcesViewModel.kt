package com.tanos.inami.feature.library.picker

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tanos.inami.common.InamiResult
import com.tanos.inami.common.LocalBackend
import com.tanos.inami.common.userMessage
import com.tanos.inami.data.LibraryRepository
import com.tanos.inami.data.audio.AudioIndexController
import com.tanos.inami.data.audio.AudioIndexStatus
import com.tanos.inami.data.MusicRepository
import com.tanos.inami.data.ScanState
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.model.ScanSource
import com.tanos.inami.model.Song
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

data class SourceFolder(
    val treeUri: String,
    val name: String,
    val location: String,
    val songCount: Int = 0,
    val sizeBytes: Long = 0L,
    val accessible: Boolean = true,
)

data class LibrarySourcesUiState(
    val loading: Boolean = true,
    val scan: ScanState = ScanState.Idle,
    val folders: List<SourceFolder> = emptyList(),
    val ignored: List<SourceFolder> = emptyList(),
    val totalSongs: Int = 0,
    val deviceSongs: Int = 0,
    val periodicScan: Boolean = false,
    val autoRescanOnGrant: Boolean = true,
    val audioIndex: AudioIndexStatus? = null,
) {
    val scanning: Boolean get() = scan is ScanState.Scanning
}

private data class SongStats(val total: Int, val device: Int, val byTree: Map<String, Pair<Int, Long>>)

@HiltViewModel
class LibrarySourcesViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val libraryRepository: LibraryRepository,
    @param:LocalBackend private val musicRepository: MusicRepository,
    private val settingsRepository: SettingsRepository,
    private val audioIndex: AudioIndexController,
) : ViewModel() {
    private val accessCheck = MutableStateFlow(0)
    private val mutations = Mutex()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    private val trees = combine(libraryRepository.observeSafTrees(), accessCheck) { trees, _ ->
        val granted = context.contentResolver.persistedUriPermissions
            .filter { it.isReadPermission }
            .mapTo(HashSet()) { it.uri.toString() }
        trees.map { it to (it in granted) }
    }.flowOn(Dispatchers.IO)

    private val stats = combine(musicRepository.observeSongs(), libraryRepository.observeSafTrees()) { songs, trees ->
        songs.statsFor(trees)
    }.flowOn(Dispatchers.Default)

    private val toggles = combine(
        libraryRepository.observePeriodicScanScheduled().onStart { emit(false) },
        settingsRepository.observeSettings().map { it.autoRescanOnPermissionGrant }.distinctUntilChanged(),
    ) { periodic, autoRescan -> periodic to autoRescan }

    private val library = combine(
        libraryRepository.observeScanState(),
        trees,
        libraryRepository.observeIgnoredSafTrees(),
        stats,
        toggles,
    ) { scan, trees, ignored, stats, (periodic, autoRescan) ->
        LibrarySourcesUiState(
            loading = false,
            scan = scan,
            folders = trees.map { (uri, accessible) ->
                val (count, size) = stats.byTree[uri] ?: (0 to 0L)
                sourceFolder(uri).copy(songCount = count, sizeBytes = size, accessible = accessible)
            },
            ignored = ignored.map(::sourceFolder),
            totalSongs = stats.total,
            deviceSongs = stats.device,
            periodicScan = periodic,
            autoRescanOnGrant = autoRescan,
        )
    }

    /** The import screen owns the indicator for everything the app does to a freshly scanned library. */
    val state: StateFlow<LibrarySourcesUiState> = combine(library, audioIndex.status) { current, index ->
        current.copy(audioIndex = index)
    }
        .catch { error ->
            _message.value = error.userMessage ?: "Could not load library sources"
            emit(LibrarySourcesUiState(loading = false, scan = ScanState.Error(error.userMessage ?: "Unavailable")))
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), LibrarySourcesUiState())

    fun refreshAccess() = accessCheck.update { it + 1 }

    fun addFolder(treeUri: Uri) = mutate {
        val uri = treeUri.toString()
        val existing = state.value.folders
        when {
            existing.any { it.treeUri == uri } -> {
                persist(treeUri)
                refreshAccess()
                _message.value = "Folder reconnected. Rescanning it now."
                libraryRepository.addSafTree(uri)
            }
            existing.any { treeUri.isInside(it.treeUri) } -> {
                val parent = existing.first { treeUri.isInside(it.treeUri) }
                _message.value = "Already included through ${parent.name}"
            }
            else -> {
                persist(treeUri)
                _message.value = "Adding ${sourceFolder(uri).name}…"
                libraryRepository.addSafTree(uri)
                val nested = existing.filter { Uri.parse(it.treeUri).isInside(uri) }
                nested.forEach { libraryRepository.removeSafTree(it.treeUri) }
                if (nested.isNotEmpty()) rescan(null, quiet = true)
                _message.value = "${sourceFolder(uri).name} added to your library"
            }
        }
    }

    fun removeFolder(treeUri: String) = mutate {
        libraryRepository.removeSafTree(treeUri)
        _message.value = "${sourceFolder(treeUri).name} removed. Updating library."
        rescan(null, quiet = true)
    }

    fun excludeFolder(treeUri: Uri) = mutate {
        val uri = treeUri.toString()
        if (state.value.ignored.any { it.treeUri == uri }) {
            _message.value = "That folder is already excluded"
            return@mutate
        }
        libraryRepository.addIgnoredSafTree(uri)
        _message.value = "${sourceFolder(uri).name} excluded. Updating library."
        rescan(null, quiet = true)
    }

    fun includeFolder(treeUri: String) = mutate {
        libraryRepository.removeIgnoredSafTree(treeUri)
        _message.value = "${sourceFolder(treeUri).name} included again. Updating library."
        rescan(null, quiet = true)
    }

    fun rescan(source: ScanSource?) {
        viewModelScope.launch { rescan(source, quiet = false) }
    }

    fun setPeriodicScan(enabled: Boolean) {
        if (enabled) libraryRepository.schedulePeriodicScan() else libraryRepository.cancelPeriodicScan()
    }

    fun setAutoRescanOnGrant(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.setAutoRescanOnPermissionGrant(enabled) }
    }

    fun onAudioPermissionResult(granted: Boolean) {
        viewModelScope.launch {
            libraryRepository.onAudioPermissionState(granted)
            if (granted) rescan(ScanSource.MEDIA_STORE, quiet = true)
        }
    }

    fun consumeMessage() {
        _message.value = null
    }

    private suspend fun rescan(source: ScanSource?, quiet: Boolean) {
        when (val result = libraryRepository.rescan(source)) {
            is InamiResult.Error -> _message.value = result.throwable.userMessage ?: "Could not start a scan"
            else -> if (!quiet) _message.value = "Scan started"
        }
    }

    /** Folder changes index or release grants; they run to completion even if the screen closes. */
    private fun mutate(block: suspend () -> Unit) {
        viewModelScope.launch {
            withContext(NonCancellable) {
                mutations.withLock {
                    runCatching { block() }.onFailure { error ->
                        _message.value = error.userMessage ?: "Could not update library sources"
                    }
                }
            }
        }
    }

    private fun persist(treeUri: Uri) {
        runCatching {
            context.contentResolver.takePersistableUriPermission(
                treeUri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
            )
        }
    }
}

private fun List<Song>.statsFor(trees: List<String>): SongStats {
    val prefixes = trees.associateWith { "$it/document/" }
    val byTree = HashMap<String, Pair<Int, Long>>(trees.size)
    var device = 0
    for (song in this) {
        if (song.sourceUri.startsWith(MEDIA_STORE_PREFIX)) {
            device++
            continue
        }
        val tree = prefixes.entries.firstOrNull { song.sourceUri.startsWith(it.value) }?.key ?: continue
        val (count, size) = byTree[tree] ?: (0 to 0L)
        byTree[tree] = (count + 1) to (size + song.sizeBytes.coerceAtLeast(0L))
    }
    return SongStats(total = size, device = device, byTree = byTree)
}

private const val MEDIA_STORE_PREFIX = "content://media/"

private fun Uri.isInside(parentTreeUri: String): Boolean {
    val parent = treeDocumentId(Uri.parse(parentTreeUri)) ?: return false
    val child = treeDocumentId(this) ?: return false
    if (authority != Uri.parse(parentTreeUri).authority || child == parent) return false
    val base = if (parent.endsWith(':') || parent.endsWith('/')) parent else "$parent/"
    return child.startsWith(base)
}

private fun treeDocumentId(uri: Uri): String? = runCatching { DocumentsContract.getTreeDocumentId(uri) }.getOrNull()

internal fun sourceFolder(treeUri: String): SourceFolder {
    val documentId = treeDocumentId(Uri.parse(treeUri)) ?: Uri.decode(treeUri).substringAfterLast('/')
    val volume = documentId.substringBefore(':', missingDelimiterValue = "")
    val path = documentId.substringAfter(':').trim('/')
    val volumeLabel = when {
        volume.equals("primary", ignoreCase = true) -> "Internal storage"
        volume.equals("home", ignoreCase = true) -> "Documents"
        volume.isNotBlank() -> "SD card"
        else -> Uri.parse(treeUri).authority.orEmpty()
    }
    val segments = path.split('/').filter { it.isNotBlank() }
    return SourceFolder(
        treeUri = treeUri,
        name = segments.lastOrNull() ?: volumeLabel,
        location = (listOf(volumeLabel) + segments.dropLast(1)).joinToString(" › "),
    )
}
