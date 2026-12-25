package com.tanos.inami.feature.shell.settings.library

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tanos.inami.common.ApplicationScope
import com.tanos.inami.common.InamiResult
import com.tanos.inami.common.LocalBackend
import com.tanos.inami.data.DeviceDeleteRequests
import com.tanos.inami.data.LibraryCleanup
import com.tanos.inami.data.LibraryRepository
import com.tanos.inami.data.MissingSong
import com.tanos.inami.data.MissingSongRecovery
import com.tanos.inami.data.MissingSongRecoveryState
import com.tanos.inami.data.MusicRepository
import com.tanos.inami.data.PhoneMemory
import com.tanos.inami.data.RecyclingBinRepository
import com.tanos.inami.data.ScanState
import com.tanos.inami.model.Song
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.runningFold
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** [songs] is null until they were counted. */
internal data class LibraryOverview(
    val songs: Int? = null,
    val folders: Int = 0,
    val lostFolders: Int = 0,
    val lastScanAtMs: Long? = null,
    val scan: ScanStep = ScanStep.Resting,
)

internal sealed interface ScanStep {
    data object Resting : ScanStep

    /** [total] is 0 while the files are still being looked up. */
    data class Reading(val done: Int, val total: Int) : ScanStep

    data class Finished(val added: Int, val removed: Int) : ScanStep

    data object Failed : ScanStep
}

/** The app keeps the outcome of its last scan; one that ended before the page opened is no news here. */
internal fun Flow<ScanState>.steps(): Flow<ScanStep> = runningFold<ScanState, ScanStep?>(null) { last, state ->
    when (state) {
        ScanState.Idle -> ScanStep.Resting
        is ScanState.Scanning -> ScanStep.Reading(state.scanned, state.total)
        is ScanState.Error -> ScanStep.Failed
        is ScanState.Done ->
            if (last is ScanStep.Reading || last is ScanStep.Finished) ScanStep.Finished(state.added, state.removed) else ScanStep.Resting
    }
}.filterNotNull().distinctUntilChanged()

internal enum class DuplicateCheck { NONE, RUNNING, DONE, FAILED }

@HiltViewModel
internal class LibrarySettingsViewModel @Inject constructor(
    @LocalBackend music: MusicRepository,
    private val library: LibraryRepository,
    private val recyclingBin: RecyclingBinRepository,
    private val deviceDelete: DeviceDeleteRequests,
    private val recovery: MissingSongRecovery,
    phone: PhoneMemory,
    @param:ApplicationScope private val appScope: CoroutineScope,
) : ViewModel() {
    private val scanAsked = MutableStateFlow(false)
    private val scanRefused = MutableStateFlow(false)

    private val scan: Flow<ScanStep> = combine(library.observeScanState().steps(), scanAsked, scanRefused) { step, asked, refused ->
        when {
            step is ScanStep.Reading -> step
            asked -> ScanStep.Reading(done = 0, total = 0)
            refused -> ScanStep.Failed
            else -> step
        }
    }

    val overview: StateFlow<LibraryOverview> = combine(
        music.observeSongCount().distinctUntilChanged(),
        library.observeSafTrees(),
        library.observeUnreadableFolders().onStart { emit(emptySet()) },
        phone.lastScanAtMs,
        scan,
    ) { songs, folders, unreadable, lastScan, step ->
        LibraryOverview(songs, folders.size, folders.count { it in unreadable }, lastScan, step)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(KEEP_MS), LibraryOverview())

    /** Null until it was counted. */
    val cleanup: StateFlow<LibraryCleanup?> =
        library.observeCleanup().stateIn(viewModelScope, SharingStarted.WhileSubscribed(KEEP_MS), null)

    private val _duplicateCheck = MutableStateFlow(DuplicateCheck.NONE)
    val duplicateCheck: StateFlow<DuplicateCheck> = _duplicateCheck.asStateFlow()

    val missing: StateFlow<List<MissingSong>?> =
        library.observeMissingSongs(MISSING_SHOWN).stateIn(viewModelScope, SharingStarted.WhileSubscribed(KEEP_MS), null)
    val recoveries: StateFlow<Map<Long, MissingSongRecoveryState>> = recovery.states

    private val _emptyingBin = MutableStateFlow(false)
    val emptyingBin: StateFlow<Boolean> = _emptyingBin.asStateFlow()

    fun scanNow() = askForScan { library.rescan() }

    fun onAccessAllowed() = askForScan {
        library.onAudioPermissionState(granted = true)
        library.rescan()
    }

    /** Android starts the scan when it sees fit, so the page shows it from the tap on. */
    private fun askForScan(ask: suspend () -> InamiResult<Unit>) {
        if (!scanAsked.compareAndSet(expect = false, update = true)) return
        scanRefused.value = false
        appScope.launch {
            try {
                if (ask() is InamiResult.Error) {
                    scanRefused.value = true
                } else {
                    withTimeoutOrNull(SCAN_START_MS) { library.observeScanState().first { it is ScanState.Scanning } }
                }
            } catch (stopped: CancellationException) {
                throw stopped
            } catch (_: Exception) {
                scanRefused.value = true
            } finally {
                scanAsked.value = false
            }
        }
    }

    fun checkDuplicates() {
        if (_duplicateCheck.value == DuplicateCheck.RUNNING) return
        _duplicateCheck.value = DuplicateCheck.RUNNING
        viewModelScope.launch {
            _duplicateCheck.value = try {
                library.removeDuplicatesNow()
                DuplicateCheck.DONE
            } catch (stopped: CancellationException) {
                throw stopped
            } catch (_: Exception) {
                DuplicateCheck.FAILED
            }
        }
    }

    /** Android asks once more before it deletes; what came of it is told by the app-wide delete host. */
    fun emptyBin() {
        if (deviceDelete.pending.value != null || !_emptyingBin.compareAndSet(expect = false, update = true)) return
        viewModelScope.launch {
            try {
                val songs = recyclingBin.observeRecycled().first().map { it.id }
                if (songs.isNotEmpty()) {
                    val result = launch(start = CoroutineStart.UNDISPATCHED) { deviceDelete.results.first() }
                    deviceDelete.delete(songs)
                    result.join()
                }
            } finally {
                _emptyingBin.value = false
            }
        }
    }

    fun findAgain(song: Song) = recovery.recover(song)

    fun removeMissing() {
        appScope.launch { runCatching { library.removeMissingFromPlaylists() } }
    }

    private companion object {
        const val KEEP_MS = 5_000L
        const val SCAN_START_MS = 10_000L

        /** A card that was taken out can leave thousands; the sheet shows the first ones and counts the rest. */
        const val MISSING_SHOWN = 200
    }
}
