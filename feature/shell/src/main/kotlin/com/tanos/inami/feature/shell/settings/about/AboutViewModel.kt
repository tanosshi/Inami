package com.tanos.inami.feature.shell.settings.about

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.common.toUserMessage
import com.tanos.inami.data.AppUpdateCheck
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.news.AppNews
import com.tanos.inami.data.update.AppUpdateInstaller
import com.tanos.inami.data.update.UpdateInstall
import com.tanos.inami.model.ReleaseNotes
import com.tanos.inami.externalaudio.UsbDriverInfo
import dagger.hilt.android.lifecycle.HiltViewModel
import java.util.Optional
import javax.inject.Inject
import kotlin.jvm.optionals.getOrNull
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal sealed interface DriverVersionState {
    data object Loading : DriverVersionState
    data class Loaded(val version: String) : DriverVersionState {
        val release: String get() = version.substringBefore('+')
        val build: String? get() = version.substringAfter('+', "").takeIf(String::isNotEmpty)
    }
    data object Unavailable : DriverVersionState
}

internal sealed interface UpdateStatus {
    data object Idle : UpdateStatus
    data object Checking : UpdateStatus
    data class Done(val result: AppUpdateCheck) : UpdateStatus
    data class Failed(val message: String) : UpdateStatus
}

internal data class AboutUiState(
    val driver: DriverVersionState = DriverVersionState.Loading,
    val update: UpdateStatus = UpdateStatus.Idle,
    val lastFmEnabled: Boolean = true,
    val checksByItself: Boolean = true,
    /** Of every version up to this one, newest first. */
    val notes: List<ReleaseNotes> = emptyList(),
)

@HiltViewModel
class AboutViewModel @Inject constructor(
    private val news: AppNews,
    private val settingsRepository: SettingsRepository,
    installer: Optional<AppUpdateInstaller>,
    @Dispatcher(InamiDispatcher.Default) private val defaultDispatcher: CoroutineDispatcher,
) : ViewModel() {
    private val _state = MutableStateFlow(AboutUiState())
    internal val state: StateFlow<AboutUiState> = _state.asStateFlow()

    private val installer = installer.getOrNull()
    internal val install: StateFlow<UpdateInstall> = this.installer?.state ?: MutableStateFlow(UpdateInstall.Idle)

    private var checkJob: Job? = null

    init {
        viewModelScope.launch {
            val version = withContext(defaultDispatcher) { UsbDriverInfo.version }
            _state.update {
                it.copy(driver = version?.let(DriverVersionState::Loaded) ?: DriverVersionState.Unavailable)
            }
        }
        viewModelScope.launch {
            settingsRepository.observeSettings()
                .map { it.networking.lastFmTrackingEnabled to it.automaticUpdateCheck }
                .distinctUntilChanged()
                .collect { (lastFm, checks) -> _state.update { it.copy(lastFmEnabled = lastFm, checksByItself = checks) } }
        }
        viewModelScope.launch {
            val notes = news.allNotes()
            _state.update { it.copy(notes = notes) }
        }
        viewModelScope.launch {
            // An update found earlier shows without asking again; a check that runs now has the last word.
            news.update.filterNotNull().collect { found ->
                _state.update { if (it.update == UpdateStatus.Idle) it.copy(update = UpdateStatus.Done(found)) else it }
            }
        }
    }

    fun setChecksByItself(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.setAutomaticUpdateCheck(enabled) }
    }

    /** False when Inami can't install this update itself; then its page on GitHub is all there is. */
    fun install(update: AppUpdateCheck.Available): Boolean {
        if (update.file == null) return false
        installer?.install(update) ?: return false
        return true
    }

    fun cancelInstall() {
        installer?.cancel()
    }

    fun checkForUpdates() {
        if (checkJob?.isActive == true) return
        _state.update { it.copy(update = UpdateStatus.Checking) }
        checkJob = viewModelScope.launch {
            val status = news.check().fold(
                onSuccess = { UpdateStatus.Done(it) },
                onFailure = { UpdateStatus.Failed(it.toUserMessage("Couldn't reach GitHub. Try again later.")) },
            )
            _state.update { it.copy(update = status) }
        }
    }
}
