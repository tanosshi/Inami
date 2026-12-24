package com.tanos.inami.feature.shell.settings.songinfo

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tanos.inami.data.LibraryRepository
import com.tanos.inami.data.MetadataService
import com.tanos.inami.data.PluginRepository
import com.tanos.inami.data.ScanState
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.SongInfoMiss
import com.tanos.inami.data.health.SourceSetup
import com.tanos.inami.model.CustomProviderCategory
import com.tanos.inami.model.PluginType
import com.tanos.inami.model.SourceKind
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject

internal enum class EnrichChoice(val label: String) {
    MISSING("Missing"),
    KINDS("By kind"),
    EVERYTHING("Everything"),
}

internal data class KindChoice(val kind: CustomProviderCategory, val missing: Int, val picked: Boolean)

/** The sheet behind the arrow of the Enrich button. */
internal data class EnrichSheetState(
    val choice: EnrichChoice,
    val kinds: List<KindChoice>,
    /** With [EnrichChoice.KINDS]: also songs that have the picked kinds already. */
    val again: Boolean,
    val songs: Int,
    /** Songs the button starts with; null while they are counted. */
    val target: Int?,
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
internal class SongInfoViewModel @Inject constructor(
    private val metadata: MetadataService,
    private val settings: SettingsRepository,
    library: LibraryRepository,
    plugins: PluginRepository,
    sources: SourceSetup,
) : ViewModel() {
    private data class EnrichInput(val choice: EnrichChoice, val kinds: Set<CustomProviderCategory>, val again: Boolean = false)

    private val counts = metadata.observeSongInfoCounts().shared(null)
    private val kinds = settings.observeSettings().map { it.songInfoKinds() }.distinctUntilChanged().shared(emptySet())

    val card: StateFlow<SongInfoCard> = combine(
        counts,
        kinds,
        library.observeScanState().map { it is ScanState.Scanning }.distinctUntilChanged(),
        metadata.state,
        metadata.enrichmentRun,
        ::songInfoCard,
    ).shared(SongInfoCard.Loading)

    val misses: StateFlow<List<SongInfoMiss>?> = metadata.observeSongInfoMisses(MISSES_SHOWN).shared(null)
    val missCount: StateFlow<Int> = counts.map { it?.missed ?: 0 }.shared(0)

    /** Sources from plugins; themes don't count. */
    val installedSources: StateFlow<Int> =
        plugins.catalog.map { catalog -> catalog.installed.count { it.type != PluginType.THEME } }.shared(0)

    private val enrichInput = MutableStateFlow<EnrichInput?>(null)
    private val missingOfPicked: Flow<Int?> = enrichInput.map { it?.kinds }.distinctUntilChanged().flatMapLatest { picked ->
        if (picked.isNullOrEmpty()) flowOf(0)
        else metadata.observeSongInfoCounts(picked).map<_, Int?> { it.missing }.onStart { emit(null) }
    }
    val enrichSheet: StateFlow<EnrichSheetState?> = combine(enrichInput, counts, kinds, missingOfPicked) { input, counts, kinds, missing ->
        input?.let {
            EnrichSheetState(
                choice = it.choice,
                kinds = SongInfoKinds.filter(kinds::contains).map { kind ->
                    KindChoice(kind, counts?.missingByKind?.get(kind) ?: 0, kind in it.kinds)
                },
                again = it.again,
                songs = counts?.songs ?: 0,
                target = when (it.choice) {
                    EnrichChoice.MISSING -> counts?.missing
                    EnrichChoice.KINDS -> if (it.again && it.kinds.isNotEmpty()) counts?.songs else missing
                    EnrichChoice.EVERYTHING -> counts?.songs
                },
            )
        }
    }.shared(null)

    /** Songs the question "Enrich your whole library now?" is about; null while it isn't asked. */
    private val _question = MutableStateFlow<Int?>(null)
    val question: StateFlow<Int?> = _question.asStateFlow()
    private var questionJob: Job? = null

    val picker = SourcePicker(sources, viewModelScope, onAdded = ::askForWholeLibrary)

    init {
        viewModelScope.launch { plugins.loadInstalled() }
    }

    fun useRecommended() = picker.open(PICKED_KINDS, recommended = true)

    fun chooseSources() = picker.open(PICKED_KINDS, recommended = false)

    fun setAutomatic(enabled: Boolean) {
        viewModelScope.launch { settings.setAutoEnrichEnabled(enabled) }
        if (enabled) askForWholeLibrary() else dismissQuestion()
    }

    /** Only new songs start by themselves, so the songs that are there already are asked about once. */
    private fun askForWholeLibrary() {
        questionJob?.cancel()
        questionJob = viewModelScope.launch {
            _question.value = withTimeoutOrNull(COUNT_TIMEOUT_MS) { counts.first { (it?.missing ?: 0) > 0 } }?.missing
        }
    }

    fun answerQuestion(enrich: Boolean) {
        if (_question.value == null) return
        dismissQuestion()
        if (enrich) metadata.enrich()
    }

    private fun dismissQuestion() {
        questionJob?.cancel()
        _question.value = null
    }

    fun enrichMissing() = metadata.enrich()

    fun openEnrichSheet(choice: EnrichChoice = EnrichChoice.MISSING, kind: CustomProviderCategory? = null) {
        enrichInput.value = EnrichInput(choice, kind?.let(::setOf) ?: kinds.value)
    }

    fun closeEnrichSheet() {
        enrichInput.value = null
    }

    fun setEnrichChoice(choice: EnrichChoice) = enrichInput.update { it?.copy(choice = choice) }

    fun toggleKind(kind: CustomProviderCategory) = enrichInput.update { input ->
        input?.copy(kinds = if (kind in input.kinds) input.kinds - kind else input.kinds + kind)
    }

    fun setAgain(again: Boolean) = enrichInput.update { it?.copy(again = again) }

    fun startFromSheet() {
        val input = enrichInput.value ?: return
        enrichInput.value = null
        when {
            input.choice == EnrichChoice.MISSING -> metadata.enrich()
            input.choice == EnrichChoice.EVERYTHING -> metadata.enrichEverything()
            input.kinds.isEmpty() -> Unit
            input.again -> metadata.enrichEverything(input.kinds)
            else -> metadata.enrich(input.kinds)
        }
    }

    fun pause() = metadata.cancel()

    fun resume() = metadata.retry()

    fun stop() = metadata.endEnrichment()

    fun skipBusySources() = metadata.skipBusySources()

    fun skipSong(songId: Long) = metadata.skipSong(songId)

    fun retryMisses() = metadata.retryMisses()

    private fun <T> Flow<T>.shared(initial: T): StateFlow<T> =
        stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), initial)

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L
        const val COUNT_TIMEOUT_MS = 5_000L
        const val MISSES_SHOWN = 200
        val PICKED_KINDS = listOf(SourceKind.LYRICS, SourceKind.SONG_INFO)
    }
}
