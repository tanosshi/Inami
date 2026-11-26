package com.tanos.inami.feature.shell.setup

import com.tanos.inami.data.AvailablePlugin
import com.tanos.inami.data.PluginRepository
import com.tanos.inami.model.PluginType
import com.tanos.inami.provider.InstalledProviders
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tanos.inami.common.ApplicationScope
import com.tanos.inami.common.userMessage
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
import com.tanos.inami.feature.shell.markPermissionPromptsHandled
import com.tanos.inami.feature.shell.settings.EnricherGroup
import com.tanos.inami.model.AnimationSpeed
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.BottomBarStyle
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

internal data class LibraryFolderSummary(val treeUri: String, val name: String)

@HiltViewModel
internal class SetupViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val savedState: SavedStateHandle,
    private val settingsRepository: SettingsRepository,
    private val libraryRepository: Lazy<LibraryRepository>,
    private val musicRepository: MusicRepository,
    private val metadataRepository: Lazy<MetadataRepository>,
    private val lastFmHistory: Lazy<LastFmHistoryRepository>,
    lastFmWarmup: LastFmWarmup,
    installedProviders: InstalledProviders,
    private val pluginRepository: PluginRepository,
    @ApplicationScope private val appScope: CoroutineScope,
) : ViewModel() {

    /** Source plugins the default repository offers; picking one installs it so its sources show up below. */
    val sourcePlugins: StateFlow<List<AvailablePlugin>> = pluginRepository.catalog
        .map { catalog -> catalog.repositories.flatMap { it.plugins }.filter { it.entry.type == PluginType.SOURCE } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _sourcesLoading = MutableStateFlow(true)
    val sourcesLoading: StateFlow<Boolean> = _sourcesLoading

    private val _busySources = MutableStateFlow<Set<String>>(emptySet())
    val busySources: StateFlow<Set<String>> = _busySources

    fun loadSources() {
        viewModelScope.launch {
            _sourcesLoading.value = true
            pluginRepository.refresh()
            _sourcesLoading.value = false
        }
    }

    fun toggleSource(plugin: AvailablePlugin) {
        val id = plugin.entry.id
        if (id in _busySources.value || !plugin.compatible) return
        _busySources.value = _busySources.value + id
        // Installs outlive the page so a quick swipe onward doesn't cancel them.
        appScope.launch {
            val installed = plugin.installed
            if (installed == null) pluginRepository.install(plugin) else pluginRepository.uninstall(installed)
            _busySources.value = _busySources.value - id
        }
    }

    /** The play build has no online engines, so its guide skips that page. */
    val pages: List<SetupPage> = SetupPage.entries.filter { it != SetupPage.ENGINES || !installedProviders.isEmpty }

    val settings: StateFlow<AppSettings?> = settingsRepository.observeSettings()
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val page: StateFlow<SetupPage> = savedState.getStateFlow(KEY_PAGE, SetupPage.WELCOME.ordinal)
        .map(::pageAt)
        .stateIn(viewModelScope, SharingStarted.Eagerly, pageAt(savedState.get<Int>(KEY_PAGE) ?: 0))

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

    val lastFmWarmupState: StateFlow<LastFmWarmupState> = lastFmWarmup.state

    val lastFmHistoryState: StateFlow<LastFmHistoryImportState> = lastFmHistory.get().importState

    /** Applied when the enricher page is left, so the background service only starts once the user moves on. */
    private val _autoEnrich = MutableStateFlow<Boolean?>(null)
    val autoEnrich: StateFlow<Boolean?> = _autoEnrich.asStateFlow()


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
        pages.getOrNull(pages.indexOf(page.value) + 1)?.let(::goTo)
    }

    fun back() {
        pages.getOrNull(pages.indexOf(page.value) - 1)?.let(::goTo)
    }

    fun isFirst(target: SetupPage): Boolean = target == pages.first()

    fun isLast(target: SetupPage): Boolean = target == pages.last()

    private fun pageAt(ordinal: Int): SetupPage =
        SetupPage.entries.getOrNull(ordinal)?.takeIf { it in pages } ?: SetupPage.WELCOME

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

    /** Setup picks the shipped bottom-bar look; the bar's own personalization stays in Settings. */
    fun setNavMode(mode: NavMode) = update {
        if (mode == NavMode.BOTTOM) {
            // Stored before the switch so the bar appears already in its final look instead of restyling in view.
            setBottomBarStyle(BottomBarStyle.STANDARD)
            setBottomBarLabels(false)
        }
        // Every layout themes the mini player from the cover, top tabs included.
        setBottomBarAlbumBackdrop(true)
        setNavMode(mode)
    }
    fun applyPlayerLook(preset: PlayerLookPreset) = update { updatePlayerLook(preset::applyTo) }
    fun setAnimationSpeed(speed: AnimationSpeed) = update { setAnimationSpeed(speed) }
    fun setLyricsSource(source: LyricsSource) = update { setLyricsSource(source) }
    fun setScrobbling(enabled: Boolean) = update { setScrobblingEnabled(enabled) }

    fun setGapless(enabled: Boolean) = update {
        setGaplessPlaybackEnabled(enabled)
        if (enabled) setCrossfadeEnabled(false)
    }

    fun setCrossfade(enabled: Boolean) = update {
        setCrossfadeEnabled(enabled)
        if (enabled) setGaplessPlaybackEnabled(false)
    }

    fun setYouTube(enabled: Boolean) = update { setStreamingEnabled(enabled) }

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

    fun setTelemetry(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.setTelemetryEnabled(enabled) }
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
