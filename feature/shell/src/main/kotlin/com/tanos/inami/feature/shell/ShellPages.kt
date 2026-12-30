package com.tanos.inami.feature.shell

import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.navigation3.runtime.NavKey
import com.tanos.inami.feature.shell.nav.CornerEditor
import com.tanos.inami.feature.shell.nav.MusicInsight
import com.tanos.inami.feature.shell.nav.PlaylistCrossSync
import com.tanos.inami.feature.shell.nav.SongInfoPage
import com.tanos.inami.feature.shell.nav.MusicServers
import com.tanos.inami.feature.shell.nav.TaildriveBrowser
import com.tanos.inami.feature.shell.nav.TranslationProgress
import com.tanos.inami.feature.shell.settings.SettingsCategory
import com.tanos.inami.feature.shell.settings.SettingsLinks
import kotlinx.coroutines.flow.map

/**
 * Which pages lie open above the tabs, and where back leads from them. Survives rotation and a restart of the app.
 *
 * To add a page: add a [subpage] here and show it in [ShellOverlayPages].
 */
@Stable
internal class ShellPages {
    private val saved = mutableListOf<MutableState<Boolean>>()
    private val subpages = mutableListOf<MutableState<Boolean>>()

    private fun flag(): MutableState<Boolean> = mutableStateOf(false).also { saved += it }

    /** A page that lies above settings and search, and closes together with them. */
    private fun subpage(): MutableState<Boolean> = flag().also { subpages += it }

    var showProfileSheet by flag()
    var showFullPlayer by flag()
    var showFreshMixPicker by flag()
    var showPlayerSongOptions by mutableStateOf(false)
    var showSpeedPitch by flag()
    var showTrim by flag()
    var playerCardHidden by mutableStateOf(false)
    var showSettings by flag()
    var settingsSearchActive by flag()
    var showSearch by flag()

    /** Words the search page should start with, once. */
    var searchWords by mutableStateOf<String?>(null)
    var showDownloads by subpage()
    var showProgressStyles by subpage()
    var returnToPlayerLook by flag()
    var showPlayerLook by subpage()
    var showPlayerLookModes by flag()
    var playerLookAdvanced by flag()
    var playerLookOpenedAdvanced by flag()
    var showLyricsAppearance by subpage()
    var showNotificationStyle by subpage()
    var showLogs by subpage()
    var showFloatingLyricsCustomizer by subpage()
    var showDebug by subpage()
    var showPerfLab by subpage()
    var showHeadGestures by subpage()
    var showBpmPredictor by subpage()
    var showRecommendationAnalysis by subpage()
    var showAudioIndex by subpage()
    var showTelemetry by subpage()
    var showLibrarySources by subpage()
    var showLastFmConnect by subpage()
    var showDefaultComments by flag()
    var showMetadataInspector by subpage()
    var showEqualizer by subpage()
    var showStorage by subpage()
    var showDeviceCapabilities by subpage()
    var showRecyclingBin by subpage()
    var returnToSettingsAfterDownloads by flag()
    var returnToSearchAfterDownloads by flag()
    var headGesturesTarget by mutableStateOf<String?>(null)

    /** A page inside a tab is opening below the pages above it, which leave once it is drawn. */
    var handingOver by flag()

    /** Settings or search has finished fading in and hides everything below. */
    var settingsCovers by mutableStateOf(false)
    var searchCovers by mutableStateOf(false)

    /** The page inside the tab has finished opening and hides the tab. */
    var detailShown by mutableStateOf(false)

    var selectedSettingsCategory by mutableStateOf<SettingsCategory?>(null)
    var selectedSettingsTargetId by mutableStateOf<String?>(null)
    var settingsCategoryTrail by mutableStateOf(listOf<String>())

    /** The tab and depth that back must reach before settings or search opens again. */
    var settingsReturnTab by mutableStateOf<String?>(null)
    var settingsReturnDepth by mutableIntStateOf(0)
    var searchReturnTab by mutableStateOf<String?>(null)
    var searchReturnDepth by mutableIntStateOf(0)

    /** A page hides the tabs and the navigation bar. */
    val coverTabs: Boolean get() = showSettings || showSearch || subpages.any { it.value }

    val settingsSubpageOpen: Boolean
        get() = showMetadataInspector || showEqualizer || showStorage || showDeviceCapabilities || showRecyclingBin

    fun closeSettingsSubpages() {
        showMetadataInspector = false
        showEqualizer = false
        showStorage = false
        showDeviceCapabilities = false
        showRecyclingBin = false
    }

    fun closeSubpages() {
        returnToPlayerLook = false
        showPlayerLookModes = false
        returnToSettingsAfterDownloads = false
        returnToSearchAfterDownloads = false
        subpages.forEach { it.value = false }
    }

    /** Opens a settings category from another one, so back returns to it. */
    fun openSettingsCategory(category: SettingsCategory, targetId: String?) {
        selectedSettingsCategory?.let { current ->
            settingsCategoryTrail = settingsCategoryTrail + "${current.name}|${selectedSettingsTargetId.orEmpty()}"
        }
        selectedSettingsCategory = category
        selectedSettingsTargetId = targetId
    }

    fun closeSettingsCategory() {
        val previous = settingsCategoryTrail.lastOrNull()
        settingsCategoryTrail = settingsCategoryTrail.dropLast(1)
        val parts = previous?.split('|', limit = 2)
        selectedSettingsCategory = parts?.let { SettingsCategory.fromName(it[0]) }
        selectedSettingsTargetId = parts?.getOrNull(1)?.takeIf(String::isNotEmpty)
    }

    companion object {
        val Saver: Saver<ShellPages, Any> = listSaver(
            save = { pages ->
                listOf(
                    pages.saved.map { it.value }.toBooleanArray(),
                    pages.headGesturesTarget,
                    pages.selectedSettingsCategory?.name,
                    pages.selectedSettingsTargetId,
                    ArrayList(pages.settingsCategoryTrail),
                    pages.settingsReturnTab,
                    pages.settingsReturnDepth,
                    pages.searchReturnTab,
                    pages.searchReturnDepth,
                )
            },
            restore = { values ->
                ShellPages().apply {
                    val flags = values[0] as BooleanArray
                    // An update of the app may have added or removed a page; old flags would then open the wrong one.
                    if (flags.size == saved.size) saved.forEachIndexed { index, flag -> flag.value = flags[index] }
                    headGesturesTarget = values[1] as String?
                    selectedSettingsCategory = (values[2] as String?)?.let(SettingsCategory::fromName)
                    selectedSettingsTargetId = values[3] as String?
                    settingsCategoryTrail = (values[4] as List<*>).filterIsInstance<String>()
                    settingsReturnTab = values[5] as String?
                    settingsReturnDepth = values[6] as Int
                    searchReturnTab = values[7] as String?
                    searchReturnDepth = values[8] as Int
                }
            },
        )
    }
}

@Composable
internal fun rememberShellPages(): ShellPages = rememberSaveable(saver = ShellPages.Saver) { ShellPages() }

/** What the links inside settings open. */
@Composable
internal fun rememberSettingsLinks(
    pages: ShellPages,
    openDownloads: () -> Unit,
    openProviderRoute: (NavKey) -> Unit,
): SettingsLinks {
    val openDownloadsNow = rememberUpdatedState(openDownloads)
    return remember {
        SettingsLinks(
            librarySources = { pages.showLibrarySources = true },
            connectLastFm = { pages.showLastFmConnect = true },
            progressStyles = {
                pages.returnToPlayerLook = false
                pages.showProgressStyles = true
            },
            notificationStyle = { pages.showNotificationStyle = true },
            downloads = {
                val fromSettings = pages.showSettings
                openDownloadsNow.value()
                pages.returnToSettingsAfterDownloads = fromSettings
            },
            playerLook = { pages.showPlayerLookModes = true },
            corners = { openProviderRoute(CornerEditor) },
            lyricsAppearance = { pages.showLyricsAppearance = true },
            floatingLyrics = { pages.showFloatingLyricsCustomizer = true },
            metadataInspector = { pages.showMetadataInspector = true },
            songInfo = { openProviderRoute(SongInfoPage(it)) },
            equalizer = { pages.showEqualizer = true },
            storage = { pages.showStorage = true },
            recyclingBin = { pages.showRecyclingBin = true },
            deviceCapabilities = { pages.showDeviceCapabilities = true },
            headGestures = { target ->
                pages.headGesturesTarget = target
                pages.showHeadGestures = true
            },
            taildrive = { openProviderRoute(TaildriveBrowser) },
            musicServers = { openProviderRoute(MusicServers) },
            playlistSync = { openProviderRoute(PlaylistCrossSync(it)) },
            translationProgress = { openProviderRoute(TranslationProgress) },
            musicInsight = { openProviderRoute(MusicInsight) },
            audioIndex = { pages.showAudioIndex = true },
            bpmPredictor = { pages.showBpmPredictor = true },
            recommendationAnalysis = { pages.showRecommendationAnalysis = true },
            stats = { pages.showTelemetry = true },
            logs = { pages.showLogs = true },
            debug = { pages.showDebug = true },
            performanceLab = { pages.showPerfLab = true },
        )
    }
}
