package com.tanos.inami.feature.shell.setup

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tanos.inami.common.ApplicationScope
import com.tanos.inami.common.userMessage
import com.tanos.inami.data.DownloadRepository
import com.tanos.inami.data.LastFmHistoryImportState
import com.tanos.inami.data.LastFmHistoryRepository
import com.tanos.inami.data.LastFmImportNetworkPolicy
import com.tanos.inami.data.LastFmWarmup
import com.tanos.inami.data.LastFmWarmupState
import com.tanos.inami.data.LibraryRepository
import com.tanos.inami.data.MetadataRepository
import com.tanos.inami.data.MusicRepository
import com.tanos.inami.data.ScanState
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.SoulseekDownloadController
import com.tanos.inami.data.SoulseekRepository
import com.tanos.inami.feature.shell.markPermissionPromptsHandled
import com.tanos.inami.feature.shell.settings.EnricherGroup
import com.tanos.inami.model.AnimationSpeed
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.PlayerLookPreset
import com.tanos.inami.model.LyricsSource
import com.tanos.inami.model.MetadataEnricherOption
import com.tanos.inami.model.NavMode
import com.tanos.inami.model.ThemeMode
import dagger.Lazy
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal data class SoulseekSignInState(
    val signedInAs: String? = null,
    val signingIn: Boolean = false,
    val error: String? = null,
)

internal data class LibraryFolderSummary(val treeUri: String, val name: String)

@HiltViewModel
internal class SetupViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val savedState: SavedStateHandle,
    private val settingsRepository: SettingsRepository,
    private val libraryRepository: Lazy<LibraryRepository>,
    private val musicRepository: MusicRepository,
    private val downloadRepository: Lazy<DownloadRepository>,
    private val metadataRepository: Lazy<MetadataRepository>,
    private val soulseekController: Lazy<SoulseekDownloadController>,
    soulseekRepository: Lazy<SoulseekRepository>,
    private val lastFmHistory: Lazy<LastFmHistoryRepository>,
    lastFmWarmup: LastFmWarmup,
    @ApplicationScope private val appScope: CoroutineScope,
) : ViewModel() {

    val settings: StateFlow<AppSettings?> = settingsRepository.observeSettings()
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val page: StateFlow<SetupPage> = savedState.getStateFlow(KEY_PAGE, SetupPage.WELCOME.ordinal)
        .map { SetupPage.entries.getOrElse(it) { SetupPage.WELCOME } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, SetupPage.entries.getOrElse(savedState.get<Int>(KEY_PAGE) ?: 0) { SetupPage.WELCOME })

    val songCount: StateFlow<Int> = musicRepository.observeSongCount()
        .catch { emit(0) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), 0)

    val scanState: StateFlow<ScanState> = libraryRepository.get().observeScanState()
        .catch { emit(ScanState.Idle) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), ScanState.Idle)

    /** Artwork from the library so the player look previews show a real cover. */
    val previewArtwork: StateFlow<String?> = musicRepository.observeRecentlyAddedSongs(PREVIEW_ARTWORK_CANDIDATES)
        .map { songs -> songs.firstNotNullOfOrNull { it.artworkUri?.takeIf(String::isNotBlank) } }
        .catch { emit(null) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), null)

    val folders: StateFlow<List<LibraryFolderSummary>> = libraryRepository.get().observeSafTrees()
        .map { trees -> trees.map { LibraryFolderSummary(it, folderName(it)) } }
        .catch { emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyList())

    val soulseekAccount: StateFlow<String?> = flow { emitAll(soulseekRepository.get().account) }
        .catch { emit(null) }
        .flowOn(Dispatchers.IO)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), null)

    private val _soulseek = MutableStateFlow(SoulseekSignInState())
    val soulseek: StateFlow<SoulseekSignInState> = _soulseek.asStateFlow()

    val lastFmWarmupState: StateFlow<LastFmWarmupState> = lastFmWarmup.state

    val lastFmHistoryState: StateFlow<LastFmHistoryImportState> = lastFmHistory.get().importState

    /** Applied when the enricher page is left, so the background service only starts once the user moves on. */
    private val _autoEnrich = MutableStateFlow<Boolean?>(null)
    val autoEnrich: StateFlow<Boolean?> = _autoEnrich.asStateFlow()

    private val _ytDlpUpdating = MutableStateFlow(false)
    val ytDlpUpdating: StateFlow<Boolean> = _ytDlpUpdating.asStateFlow()

    private var libraryPageSeen = false
    private var lastFmImportStartedFor: String? = null

    init {
        // Running setup again from Settings starts over at the first page.
        viewModelScope.launch {
            var wasCompleted = false
            settings.collect { current ->
                val completed = current?.setupCompleted ?: return@collect
                if (wasCompleted && !completed) {
                    savedState[KEY_PAGE] = SetupPage.WELCOME.ordinal
                    libraryPageSeen = false
                }
                wasCompleted = completed
            }
        }
    }

    fun goTo(target: SetupPage) {
        val current = page.value
        if (current == target) return
        if (current == SetupPage.LIBRARY) libraryPageSeen = true
        if (current == SetupPage.ENRICHER) applyAutoEnrich()
        savedState[KEY_PAGE] = target.ordinal
    }

    fun next() {
        val current = page.value
        if (!current.isLast) goTo(SetupPage.entries[current.ordinal + 1])
    }

    fun back() {
        val current = page.value
        if (!current.isFirst) goTo(SetupPage.entries[current.ordinal - 1])
    }

    /** Finishing and skipping both keep everything chosen so far; only the remaining steps are left at defaults. */
    fun complete() {
        if (page.value == SetupPage.ENRICHER) applyAutoEnrich()
        if (page.value == SetupPage.LIBRARY) libraryPageSeen = true
        val current = settings.value
        val permissionStepSeen = libraryPageSeen
        appScope.launch(Dispatchers.IO) {
            runCatching {
                // The library step already asked for music and notification access; the shell shouldn't ask again.
                if (permissionStepSeen) markPermissionPromptsHandled(context)
                if (current != null && (current.streamingEnabled || current.soundCloudSearchEnabled || current.soulseekSearchEnabled)) {
                    settingsRepository.setLegalDisclaimerAccepted(true)
                }
                settingsRepository.setSetupCompleted(true)
            }
        }
    }

    fun setThemeMode(mode: ThemeMode) = update { setThemeMode(mode) }
    fun setAmoledDark(enabled: Boolean) = update { setAmoledDark(enabled) }
    fun setMaterialYou(enabled: Boolean) = update { setUseDynamicColor(enabled) }
    fun setSyncThemeToAlbum(enabled: Boolean) = update { setSyncThemeToAlbum(enabled) }
    fun setExpressiveVibrations(enabled: Boolean) = update { setExpressiveVibrationsEnabled(enabled) }
    fun setSmartShuffle(enabled: Boolean) = update { setSmartShuffleEnabled(enabled) }
    fun setVolumeNormalization(enabled: Boolean) = update { setVolumeNormalizationEnabled(enabled) }
    fun setNavMode(mode: NavMode) = update { setNavMode(mode) }
    fun applyPlayerLook(preset: PlayerLookPreset) = update { updatePlayerLook(preset::applyTo) }
    fun setAnimationSpeed(speed: AnimationSpeed) = update { setAnimationSpeed(speed) }
    fun setLyricsSource(source: LyricsSource) = update { setLyricsSource(source) }
    fun setSoundCloud(enabled: Boolean) = update { setSoundCloudSearchEnabled(enabled) }
    fun setScrobbling(enabled: Boolean) = update { setScrobblingEnabled(enabled) }

    fun setGapless(enabled: Boolean) = update {
        setGaplessPlaybackEnabled(enabled)
        if (enabled) setCrossfadeEnabled(false)
    }

    fun setCrossfade(enabled: Boolean) = update {
        setCrossfadeEnabled(enabled)
        if (enabled) setGaplessPlaybackEnabled(false)
    }

    fun setYouTube(enabled: Boolean) {
        update { setStreamingEnabled(enabled) }
        if (enabled) updateStreamingEngine()
    }

    fun setSoulseek(enabled: Boolean) {
        if (enabled && soulseekAccount.value == null && _soulseek.value.signedInAs == null) return
        update { setSoulseekSearchEnabled(enabled) }
    }

    fun signInSoulseek(username: String, password: String) {
        if (_soulseek.value.signingIn) return
        if (username.isBlank() || password.isEmpty()) {
            _soulseek.update { it.copy(error = "Enter a username and password.") }
            return
        }
        _soulseek.update { it.copy(signingIn = true, error = null) }
        viewModelScope.launch {
            try {
                val account = soulseekController.get().signIn(username, password)
                _soulseek.value = SoulseekSignInState(signedInAs = account)
                settingsRepository.setSoulseekSearchEnabled(true)
            } catch (cancelled: CancellationException) {
                _soulseek.update { it.copy(signingIn = false) }
                throw cancelled
            } catch (error: Exception) {
                _soulseek.update {
                    it.copy(signingIn = false, error = error.userMessage ?: "Couldn't sign in to Soulseek. Try again.")
                }
            }
        }
    }

    fun addMusicFolder(treeUri: Uri) {
        runCatching {
            context.contentResolver.takePersistableUriPermission(
                treeUri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
            )
        }
        appScope.launch { runCatching { libraryRepository.get().addSafTree(treeUri.toString()) } }
    }

    fun removeMusicFolder(treeUri: String) {
        appScope.launch { runCatching { libraryRepository.get().removeSafTree(treeUri) } }
    }

    fun rescanLibrary() {
        appScope.launch { runCatching { libraryRepository.get().rescan() } }
    }

    fun setEnricherGroup(group: EnricherGroup, enabled: Boolean) {
        val current = settings.value ?: return
        val groupOptions = group.options.map { it.first }.toSet()
        val options = if (enabled) current.metadataEnricherOptions + groupOptions else current.metadataEnricherOptions - groupOptions
        update { setMetadataEnricherOptions(options) }
        if (enabled && groupOptions.any { it in youTubeEngineOptions } && !current.streamingEnabled) setYouTube(true)
    }

    fun setAutoEnrich(enabled: Boolean) {
        _autoEnrich.value = enabled
    }

    fun onLastFmConnected(username: String) {
        if (username.isBlank() || lastFmImportStartedFor.equals(username, ignoreCase = true)) return
        lastFmImportStartedFor = username
        appScope.launch {
            runCatching {
                settingsRepository.setScrobblingEnabled(true)
                settingsRepository.setReplaceSettingsWithProfile(true)
                val history = lastFmHistory.get()
                if (history.getSummary(username) == null) {
                    history.startFullImport(username, LastFmImportNetworkPolicy.UNMETERED)
                }
            }
        }
    }

    fun pauseLastFmHistory(username: String) = history { pauseImport(username) }

    fun resumeLastFmHistory(username: String) = history { resumeImport(username) }

    fun startLastFmHistory(username: String) = history { startFullImport(username, LastFmImportNetworkPolicy.UNMETERED) }

    private fun history(action: suspend LastFmHistoryRepository.() -> Unit) {
        appScope.launch { runCatching { lastFmHistory.get().action() } }
    }

    private fun applyAutoEnrich() {
        val choice = _autoEnrich.value ?: return
        _autoEnrich.value = null
        appScope.launch {
            runCatching {
                settingsRepository.setAutoEnrichEnabled(choice)
                val current = settings.value
                val hasSources = current != null &&
                    (current.metadataEnricherOptions.isNotEmpty() || current.customMetadataProviders.any { it.enabled })
                if (choice && hasSources) metadataRepository.get().triggerEnrichment()
            }
        }
    }

    private fun updateStreamingEngine() {
        if (_ytDlpUpdating.value) return
        _ytDlpUpdating.value = true
        appScope.launch {
            try {
                downloadRepository.get().updateYtDlp()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
            } finally {
                _ytDlpUpdating.value = false
            }
        }
    }

    private fun update(block: suspend SettingsRepository.() -> Unit) {
        viewModelScope.launch { runCatching { settingsRepository.block() } }
    }

    private fun folderName(treeUri: String): String = runCatching {
        DocumentsContract.getTreeDocumentId(Uri.parse(treeUri)).substringAfterLast(':').substringAfterLast('/')
    }.getOrNull()?.takeIf(String::isNotBlank) ?: "Music folder"

    private companion object {
        const val KEY_PAGE = "setup_page"
        const val STOP_TIMEOUT_MS = 5_000L
        const val PREVIEW_ARTWORK_CANDIDATES = 12
        val youTubeEngineOptions = setOf(
            MetadataEnricherOption.COMMENTS_YOUTUBE_MUSIC,
            MetadataEnricherOption.COMMENTS_SOUNDCLOUD,
        )
    }
}

internal fun EnricherGroup.isOn(options: Set<MetadataEnricherOption>): Boolean =
    options.containsAll(this.options.map { it.first })
