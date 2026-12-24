package com.tanos.inami.feature.shell.setup

import com.tanos.inami.data.AvailablePlugin
import com.tanos.inami.data.PluginRepository
import com.tanos.inami.data.news.AppNews
import com.tanos.inami.model.PluginType
import com.tanos.inami.model.UserGoal
import com.tanos.inami.provider.InstalledProviders
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tanos.inami.common.ApplicationScope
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
import com.tanos.inami.provider.ProviderCapability
import com.tanos.inami.provider.ProviderIds
import dagger.Lazy
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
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
    private val news: Lazy<AppNews>,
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

    val settings: StateFlow<AppSettings?> = settingsRepository.observeSettings()
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private val hasSearch = installedProviders.supports(ProviderCapability.SEARCH)
    private val hasSoulseek = installedProviders.has(ProviderIds.SOULSEEK)

    /** Null until a tile is tapped, so the answer from an earlier run shows first. */
    private val pickedGoals = MutableStateFlow(savedState.get<ArrayList<String>>(KEY_GOALS)?.toGoals())

    val goals: StateFlow<Set<UserGoal>> = combine(pickedGoals, settings) { picked, saved -> picked ?: saved?.goals.orEmpty() }
        .stateIn(viewModelScope, SharingStarted.Eagerly, pickedGoals.value.orEmpty())

    val pages: StateFlow<List<SetupPage>> = goals.map(::pagesFor)
        .stateIn(viewModelScope, SharingStarted.Eagerly, pagesFor(goals.value))

    val page: StateFlow<SetupPage> = combine(savedState.getStateFlow(KEY_PAGE, SetupPage.WELCOME.name), pages, ::pageNamed)
        .stateIn(viewModelScope, SharingStarted.Eagerly, pageNamed(savedState[KEY_PAGE], pages.value))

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
                    savedState[KEY_PAGE] = SetupPage.WELCOME.name
                    libraryPageSeen = false
                    pick(null)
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
        if (current == SetupPage.GOALS && target > current) answerGoals()
        savedState[KEY_PAGE] = target.name
    }

    fun next() = step(1)

    fun back() = step(-1)

    private fun step(by: Int) {
        val shown = pages.value
        shown.getOrNull(shown.indexOf(page.value) + by)?.let(::goTo)
    }

    fun toggleGoal(goal: UserGoal) = pick(if (goal in goals.value) goals.value - goal else goals.value + goal)

    private fun pick(goals: Set<UserGoal>?) {
        pickedGoals.value = goals
        savedState[KEY_GOALS] = goals?.mapTo(ArrayList(), UserGoal::name)
    }

    /** Moving on without picking anything means "just play my music". */
    private fun answerGoals() {
        if (goals.value.isEmpty()) pick(setOf(UserGoal.MY_MUSIC))
        val answer = pickedGoals.value ?: return
        appScope.launch { runCatching { settingsRepository.answerGoals(answer) } }
    }

    private fun pagesFor(goals: Set<UserGoal>): List<SetupPage> = setupPages(goals, hasSearch, hasSoulseek)

    private fun pageNamed(name: String?, shown: List<SetupPage>): SetupPage =
        shown.firstOrNull { it.name == name } ?: SetupPage.WELCOME

    private fun List<String>.toGoals(): Set<UserGoal> = UserGoal.entries.filterTo(LinkedHashSet()) { it.name in this }

    /** Finishing and skipping both keep everything chosen so far; only the remaining steps are left at defaults. */
    fun complete() {
        if (page.value == SetupPage.ENRICHER) applyAutoEnrich()
        if (page.value == SetupPage.LIBRARY) libraryPageSeen = true
        val current = settings.value
        // Skipping without an answer leaves every starting value alone, so running setup again can't rearrange Home.
        val answer = pickedGoals.value?.takeIf(Set<UserGoal>::isNotEmpty)
        val permissionStepSeen = libraryPageSeen
        appScope.launch(Dispatchers.IO) {
            runCatching {
                // The library step already asked for music and notification access; the shell shouldn't ask again.
                if (permissionStepSeen) markPermissionPromptsHandled(context)
                if (current != null && (current.streamingEnabled || current.soundCloudSearchEnabled || current.soulseekSearchEnabled)) {
                    settingsRepository.setLegalDisclaimerAccepted(true)
                }
                if (answer != null) settingsRepository.answerGoals(answer)
                settingsRepository.finishGoals()
                news.get().startFresh()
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
    fun setWordSyncedLyrics(enabled: Boolean) = update { setWordSyncedLyrics(enabled) }
    fun setAutoTranslate(enabled: Boolean) = update { setAutoTranslateLyrics(enabled) }
    fun setTranslationLanguage(code: String) = update { setTranslationTargetLanguage(code) }
    fun setScrobbling(enabled: Boolean) = update { setScrobblingEnabled(enabled) }

    fun setGapless(enabled: Boolean) = update {
        setGaplessPlaybackEnabled(enabled)
        if (enabled) setCrossfadeEnabled(false)
    }

    fun setCrossfade(enabled: Boolean) = update {
        setCrossfadeEnabled(enabled)
        if (enabled) setGaplessPlaybackEnabled(false)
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
        update { setMetadataSources(group.options.mapTo(HashSet()) { it.first }, enabled) }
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
                if (choice) metadataRepository.get().enrichNewSongs()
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
        const val KEY_PAGE = "setup_page_name"
        const val KEY_GOALS = "setup_goals"
        const val STOP_TIMEOUT_MS = 5_000L
        const val PREVIEW_ARTWORK_CANDIDATES = 12
    }
}

internal fun EnricherGroup.isOn(options: Set<MetadataEnricherOption>): Boolean =
    options.containsAll(this.options.map { it.first })
