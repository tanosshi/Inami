package com.tanos.inami.feature.shell.health

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tanos.inami.common.UserFacingException
import com.tanos.inami.common.toUserMessage
import com.tanos.inami.data.DownloadFolderAccess
import com.tanos.inami.data.FeatureDestination
import com.tanos.inami.data.FeatureHealth
import com.tanos.inami.data.FeaturePrompt
import com.tanos.inami.data.PromptMoment
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.health.FeatureSwitches
import com.tanos.inami.data.health.SourceChoice
import com.tanos.inami.data.health.SourceSetup
import com.tanos.inami.model.AccountService
import com.tanos.inami.model.FeatureId
import com.tanos.inami.model.FolderState
import com.tanos.inami.model.LikeAction
import com.tanos.inami.model.Need
import com.tanos.inami.model.StreamLikeDownloadSource
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject

internal data class FeatureSheetState(
    val id: FeatureId,
    val need: Need,
    val moment: PromptMoment,
    /** Null while the list of sources loads. */
    val choices: List<SourceChoice>? = null,
    val picked: Set<String> = emptySet(),
    val busy: Boolean = false,
    val error: String? = null,
    /** The folder chosen before, so the picker opens there. */
    val savedFolder: String? = null,
    /** Downloads wait for Soulseek, but YouTube is on and could deliver them. */
    val canUseYouTube: Boolean = false,
) {
    val pickedChoices: List<SourceChoice> get() = choices.orEmpty().filter { it.id in picked }
}

internal val Need.isSoulseek: Boolean
    get() = this == Need.SignIn(AccountService.SOULSEEK) || this == Need.Feature(FeatureId.SOULSEEK_SHARING)

/** Walks through what one feature still needs and switches it on at the end. */
@HiltViewModel
internal class FeatureSheetViewModel @Inject constructor(
    private val health: FeatureHealth,
    private val sources: SourceSetup,
    private val switches: FeatureSwitches,
    private val downloadFolder: DownloadFolderAccess,
    private val settings: SettingsRepository,
    private val savedState: SavedStateHandle,
) : ViewModel() {
    private val _state = MutableStateFlow<FeatureSheetState?>(null)
    val state: StateFlow<FeatureSheetState?> = _state.asStateFlow()

    private val _finished = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    /** A sheet reached its goal. */
    val finished: SharedFlow<Unit> = _finished.asSharedFlow()

    val online: StateFlow<Boolean> = sources.online

    private var remaining: List<Need> = emptyList()
    private var apply: (suspend () -> Unit)? = null
    private var work: Job? = null
    private var waitingForReturn: Job? = null

    init {
        viewModelScope.launch { health.prompts.collect(::show) }
    }

    private fun show(prompt: FeaturePrompt) {
        waitingForReturn?.cancel()
        apply = prompt.apply
        remaining = prompt.needs
        savedState[PENDING] = prompt.id.name
        ask(prompt.id, prompt.moment)
    }

    private fun ask(id: FeatureId, moment: PromptMoment) {
        work?.cancel()
        val need = remaining.first()
        _state.value = FeatureSheetState(id, need, moment)
        if (need is Need.Source) loadChoices()
        if (need is Need.DownloadFolder) {
            work = viewModelScope.launch {
                val saved = settings.observeSettings().first().downloadTreeUri
                _state.update { it?.copy(savedFolder = saved) }
            }
        }
        if (need.isSoulseek && id in YOUTUBE_CAN_DELIVER) {
            work = viewModelScope.launch {
                val youTubeOn = settings.observeSettings().first().streamingEnabled
                _state.update { it?.copy(canUseYouTube = youTubeOn) }
            }
        }
    }

    fun useYouTubeForDownloads() = runStep { settings.setStreamLikeDownloadSource(StreamLikeDownloadSource.YOUTUBE_MUSIC) }

    fun loadChoices() {
        val kind = (_state.value?.need as? Need.Source)?.kind ?: return
        work?.cancel()
        work = viewModelScope.launch {
            _state.update { it?.copy(choices = null, error = null) }
            sources.choices(kind).fold(
                onSuccess = { list ->
                    _state.update { it?.copy(choices = list, picked = list.filter(SourceChoice::recommended).mapTo(mutableSetOf(), SourceChoice::id)) }
                },
                onFailure = { error ->
                    _state.update { it?.copy(choices = emptyList(), error = error.toUserMessage("Couldn't load the sources")) }
                },
            )
        }
    }

    fun toggleSource(id: String) = _state.update { state ->
        state?.copy(picked = if (id in state.picked) state.picked - id else state.picked + id, error = null)
    }

    fun confirmSources() {
        val state = _state.value ?: return
        val kind = (state.need as? Need.Source)?.kind ?: return
        val picked = state.pickedChoices
        if (picked.isEmpty() || state.busy) return
        if (!online.value && picked.any { !it.isInstalled }) {
            sources.enableWhenOnline(kind, picked)
            finish(state.id)
            return
        }
        runStep { sources.enable(kind, picked).getOrThrow() }
    }

    fun onFolderPicked(treeUri: String) {
        if (_state.value == null) restorePending()
        runStep {
            downloadFolder.choose(treeUri)
            downloadFolder.check()?.let { throw UserFacingException(it.reason) }
        }
    }

    fun turnOnFeature() {
        val need = _state.value?.need as? Need.Feature ?: return
        runStep { switches.switchOn(need.id) }
    }

    /** Opens the page where the person signs in or allows something, and finishes once they did. */
    fun leaveFor() {
        val state = _state.value ?: return
        val id = state.id
        when (val need = state.need) {
            is Need.SignIn -> health.open(
                when (need.service) {
                    AccountService.LAST_FM -> FeatureDestination.LAST_FM
                    AccountService.YOUTUBE_MUSIC -> FeatureDestination.YOUTUBE_MUSIC
                    AccountService.SOULSEEK -> FeatureDestination.SOULSEEK
                },
            )
            is Need.Permission -> Unit
            is Need.DownloadFolder, is Need.Source, is Need.Feature -> return
        }
        _state.value = null
        waitingForReturn?.cancel()
        waitingForReturn = viewModelScope.launch {
            val need = state.need
            val met = withTimeoutOrNull(RETURN_WINDOW_MS) { health.missing(id).first { need !in it } } ?: return@launch
            remaining = met
            if (met.isEmpty()) finish(id) else ask(id, state.moment)
        }
    }

    /** "Not now" and closing the sheet are the same answer: nothing changes. */
    fun dismiss() {
        val state = _state.value ?: return
        work?.cancel()
        if (state.moment != PromptMoment.SWITCH) health.notNow(state.id)
        clear()
    }

    fun stopSavingLikes() {
        viewModelScope.launch {
            val current = settings.observeSettings().first().likeActions
            settings.setLikeActions(current - LikeAction.DOWNLOAD)
        }
        clear()
    }

    private fun runStep(step: suspend () -> Unit) {
        val state = _state.value ?: return
        work?.cancel()
        work = viewModelScope.launch {
            _state.update { it?.copy(busy = true, error = null) }
            try {
                step()
                val open = withTimeoutOrNull(SETTLE_MS) { health.missing(state.id).first { state.need !in it } }
                    ?: throw UserFacingException("That didn't work. Try again.")
                remaining = open
                if (open.isEmpty()) finish(state.id) else ask(state.id, state.moment)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                _state.update { it?.copy(busy = false, error = error.toUserMessage("That didn't work. Try again.")) }
            }
        }
    }

    private fun finish(id: FeatureId) {
        val then = apply
        clear()
        _finished.tryEmit(Unit)
        viewModelScope.launch { if (then != null) then() else switches.switchOn(id) }
    }

    private fun clear() {
        _state.value = null
        apply = null
        remaining = emptyList()
        savedState.remove<String>(PENDING)
    }

    /** Android may have ended Inami while the folder picker was open; the answer still arrives. */
    private fun restorePending() {
        val id = savedState.get<String>(PENDING)?.let { name -> FeatureId.entries.firstOrNull { it.name == name } } ?: FeatureId.DOWNLOADS
        val need = Need.DownloadFolder(FolderState.NOT_CHOSEN)
        remaining = listOf(need)
        _state.value = FeatureSheetState(id, need, PromptMoment.SWITCH)
    }

    private companion object {
        const val PENDING = "pendingFeature"
        const val SETTLE_MS = 5_000L

        /** Someone who comes back later than this has moved on; the switch then stays off. */
        const val RETURN_WINDOW_MS = 10 * 60_000L

        val YOUTUBE_CAN_DELIVER = setOf(FeatureId.DOWNLOADS, FeatureId.LIKE_DOWNLOADS, FeatureId.RESOLVED_DOWNLOADS)
    }
}
