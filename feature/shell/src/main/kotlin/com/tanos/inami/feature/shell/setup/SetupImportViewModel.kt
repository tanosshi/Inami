package com.tanos.inami.feature.shell.setup

import com.tanos.inami.common.DistributionFeatures
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tanos.inami.data.LibraryRepository
import com.tanos.inami.data.ScanState
import com.tanos.inami.data.AccountConnections
import com.tanos.inami.data.OnlineAccounts
import com.tanos.inami.common.ApplicationScope
import com.tanos.inami.common.toUserMessage
import com.tanos.inami.model.OnlineService
import com.tanos.inami.data.migration.AppMigrationRepository
import com.tanos.inami.data.migration.MigrationException
import com.tanos.inami.data.migration.MigrationSource
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

internal enum class ReceiptKind { PLAYLISTS, BACKUP, EQUALIZER, YOUTUBE, SPOTIFY }

internal data class ImportReceipt(
    val id: Long,
    val kind: ReceiptKind,
    val title: String,
    val detail: String,
)

internal sealed interface ImportStep {
    data object Idle : ImportStep
    data object Reading : ImportStep
    data class Review(val source: MigrationSource, val selected: Set<Int>) : ImportStep
    data class Importing(val message: String) : ImportStep
    data class Failed(val message: String) : ImportStep
}

internal data class ImportUiState(
    val step: ImportStep = ImportStep.Idle,
    val receipts: List<ImportReceipt> = emptyList(),
)

@HiltViewModel
internal class SetupImportViewModel @Inject constructor(
    private val migration: AppMigrationRepository,
    private val libraryRepository: LibraryRepository,
    private val accounts: OnlineAccounts,
    private val features: DistributionFeatures,
    @param:ApplicationScope private val appScope: CoroutineScope,
) : ViewModel() {
    private val _state = MutableStateFlow(ImportUiState())
    val state: StateFlow<ImportUiState> = _state.asStateFlow()
    private var job: Job? = null

    val connections: StateFlow<AccountConnections> =
        accounts.connections.stateIn(viewModelScope, SharingStarted.WhileSubscribed(KEEP_MS), accounts.current)

    private val _loginErrors = MutableStateFlow<Map<OnlineService, String>>(emptyMap())
    val loginErrors: StateFlow<Map<OnlineService, String>> = _loginErrors.asStateFlow()

    /** Links the account from the session of the login sheet and loads its playlists, also when setup ends meanwhile. */
    fun connect(service: OnlineService, session: String) {
        if (session.isBlank()) {
            _loginErrors.update { it + (service to "Finish signing in to ${service.label} first.") }
            return
        }
        _loginErrors.update { it - service }
        appScope.launch {
            accounts.of(service).connect(session)
                .onSuccess { library ->
                    val receipt = receipt(
                        if (service == OnlineService.SPOTIFY) ReceiptKind.SPOTIFY else ReceiptKind.YOUTUBE,
                        "${service.label} linked",
                        "${plural(library.playlists.size, "playlist")} loaded into your library",
                    )
                    _state.update { it.copy(receipts = it.receipts + receipt) }
                }
                .onFailure { error ->
                    val message = error.toUserMessage("${service.label} couldn't be linked. Try again.")
                    _loginErrors.update { it + (service to message) }
                }
        }
    }

    fun inspect(uri: Uri) {
        if (job?.isActive == true) return
        setStep(ImportStep.Reading)
        job = viewModelScope.launch {
            val step = try {
                when (val source = migration.inspect(uri.toString())) {
                    is MigrationSource.Playlists -> ImportStep.Review(source, source.playlists.indices.toSet())
                    else -> ImportStep.Review(source, emptySet())
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: MigrationException) {
                ImportStep.Failed(error.message ?: GENERIC_ERROR)
            } catch (_: Exception) {
                ImportStep.Failed(GENERIC_ERROR)
            }
            setStep(step)
        }
    }

    fun toggle(index: Int) {
        _state.update { state ->
            val review = state.step as? ImportStep.Review ?: return@update state
            val selected = if (index in review.selected) review.selected - index else review.selected + index
            state.copy(step = review.copy(selected = selected))
        }
    }

    fun toggleAll() {
        _state.update { state ->
            val review = state.step as? ImportStep.Review ?: return@update state
            val source = review.source as? MigrationSource.Playlists ?: return@update state
            val all = source.playlists.indices.toSet()
            state.copy(step = review.copy(selected = if (review.selected == all) emptySet() else all))
        }
    }

    fun dismiss() {
        if (_state.value.step is ImportStep.Importing) return
        job?.cancel()
        setStep(ImportStep.Idle)
    }

    fun confirm() {
        val review = _state.value.step as? ImportStep.Review ?: return
        if (job?.isActive == true) return
        job = viewModelScope.launch {
            try {
                val receipt = when (val source = review.source) {
                    is MigrationSource.Playlists -> importPlaylists(source, review.selected)
                    is MigrationSource.InamiBackup -> {
                        setStep(ImportStep.Importing("Restoring your Inami backup"))
                        val result = migration.importBackup(source)
                        receipt(
                            ReceiptKind.BACKUP,
                            "Inami backup restored",
                            listOfNotNull(
                                plural(result.playlistsRestored, "playlist").takeIf { result.playlistsRestored > 0 },
                                plural(result.settingsGroupsRestored, "settings group").takeIf { result.settingsGroupsRestored > 0 },
                                "play stats".takeIf { result.statsRestored > 0 },
                            ).joinToString(" · ").ifEmpty { "Nothing new to restore" },
                        )
                    }
                    is MigrationSource.EqualizerPresets -> {
                        setStep(ImportStep.Importing("Saving equalizer presets"))
                        val names = migration.importEqualizer(source)
                        receipt(
                            ReceiptKind.EQUALIZER,
                            "${plural(names.size, "equalizer preset")} from ${source.preview.formatName}",
                            names.joinToString(", ").ifEmpty { source.fileName },
                        )
                    }
                }
                _state.update { it.copy(step = ImportStep.Idle, receipts = it.receipts + receipt) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: MigrationException) {
                setStep(ImportStep.Failed(error.message ?: GENERIC_ERROR))
            } catch (_: Exception) {
                setStep(ImportStep.Failed(GENERIC_ERROR))
            }
        }
    }

    private suspend fun importPlaylists(source: MigrationSource.Playlists, selected: Set<Int>): ImportReceipt {
        val chosen = source.playlists.filterIndexed { index, _ -> index in selected }
        if (chosen.isEmpty()) throw MigrationException("Pick at least one playlist to import.")
        // Matching runs against the scanned library, so a scan that is still running would leave songs unmatched.
        setStep(ImportStep.Importing("Waiting for your library scan to finish"))
        withTimeoutOrNull(SCAN_WAIT_MS) { libraryRepository.observeScanState().first { it !is ScanState.Scanning } }
        setStep(ImportStep.Importing("Matching ${plural(chosen.size, "playlist")} to your library"))
        val result = migration.importPlaylists(chosen, "${source.format.label} · ${source.fileName}")
        if (result.playlists == 0) {
            throw MigrationException(
                if (!features.onlineMusic && result.missing > 0) "None of these songs are in your library." else "None of these playlists could be imported.",
            )
        }
        val total = result.matched + result.missing
        val detail = buildString {
            append("${result.matched} of $total songs found in your library")
            if (result.missing > 0) {
                append(if (features.onlineMusic) ". Missing songs stay listed in each playlist to find online later" else ". Songs that aren't in your library were skipped")
            }
            if (result.failed > 0) append(". ${plural(result.failed, "playlist")} failed")
        }
        return receipt(ReceiptKind.PLAYLISTS, "${plural(result.playlists, "playlist")} from ${source.format.label}", detail)
    }

    private fun receipt(kind: ReceiptKind, title: String, detail: String) =
        ImportReceipt(System.nanoTime(), kind, title, detail)

    private fun setStep(step: ImportStep) = _state.update { it.copy(step = step) }

    private companion object {
        const val GENERIC_ERROR = "Inami couldn't read this file."
        const val SCAN_WAIT_MS = 120_000L
        const val KEEP_MS = 5_000L
    }
}

internal fun plural(count: Int, noun: String): String = "$count ${if (count == 1) noun else noun + "s"}"
