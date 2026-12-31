package com.tanos.inami.feature.shell

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation3.runtime.NavKey
import com.tanos.inami.app.LocalBackendUiPolicy
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.feature.shell.activity.ActivityKind
import com.tanos.inami.feature.shell.activity.BackgroundActivityHost
import com.tanos.inami.feature.shell.nav.HeadGestures
import com.tanos.inami.feature.shell.nav.PlaylistDetail
import com.tanos.inami.feature.shell.nav.MusicServers
import com.tanos.inami.feature.shell.nav.ResolveProgress
import com.tanos.inami.feature.shell.nav.SettingsCategoryDetail
import com.tanos.inami.feature.shell.nav.SongInfoPage
import com.tanos.inami.feature.shell.nav.TopLevelBackStack
import com.tanos.inami.feature.shell.nav.TranslationProgress
import com.tanos.inami.feature.shell.news.CoversHint
import com.tanos.inami.feature.shell.news.HardwareQuestion
import com.tanos.inami.feature.shell.news.NewsSheetHost
import com.tanos.inami.feature.shell.settings.SettingsCategory
import com.tanos.inami.feature.shell.settings.SettingsSearchId
import com.tanos.inami.feature.shell.settings.songinfo.SongInfoDestination
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.FreshMixPrompt
import com.tanos.inami.provider.ui.HigherQualitySongs

/** What floats above the tabs: running work, fresh mix offers, hints and news. */
@Composable
internal fun ShellNotices(
    settings: AppSettings,
    pages: ShellPages,
    backStack: TopLevelBackStack,
    playerBarViewModel: PlayerBarViewModel,
    miniPlayerActive: Boolean,
    ready: Boolean,
    fromNotification: Boolean,
    onOpenDownloads: () -> Unit,
    onCloseOverlays: () -> Unit,
    onOpenPage: (NavKey) -> Unit,
) {
    val haptic = LocalHapticController.current
    BackgroundActivityHost(
        style = settings.activityIndicatorStyle,
        miniPlayerActive = miniPlayerActive,
        hidden = pages.showFullPlayer,
        navBarCovered = pages.coverTabs,
        onOpen = { kind ->
            haptic.screenTransition()
            when (kind) {
                ActivityKind.DOWNLOADS, ActivityKind.SOULSEEK -> onOpenDownloads()
                ActivityKind.LIBRARY_SCAN -> {
                    onCloseOverlays()
                    pages.showLibrarySources = true
                }
                else -> {
                    onOpenPage(
                        when (kind) {
                            ActivityKind.PLAYLIST_RESOLVE -> ResolveProgress
                            ActivityKind.TRANSLATION -> TranslationProgress
                            ActivityKind.QUALITY_UPGRADE -> HigherQualitySongs
                            ActivityKind.LYRICS_INDEX -> SettingsCategoryDetail(SettingsCategory.LYRICS)
                            ActivityKind.LAST_FM -> SettingsCategoryDetail(SettingsCategory.LAST_FM)
                            ActivityKind.SERVER_LIBRARY -> MusicServers
                            ActivityKind.STREAMING_REPAIR ->
                                SettingsCategoryDetail(SettingsCategory.YOUTUBE_MUSIC, SettingsSearchId.YOUTUBE_AUTO_UPDATE.name)
                            ActivityKind.METADATA_APPLY -> SongInfoPage(SongInfoDestination.FILES)
                            else -> SettingsCategoryDetail(SettingsCategory.METADATA)
                        },
                    )
                }
            }
        },
        accessory = { placement, menuOpen ->
            val freshMixPrompt by playerBarViewModel.freshMixPrompt.collectAsStateWithLifecycle()
            FreshMixChip(
                prompt = freshMixPrompt,
                hidden = pages.showFullPlayer || menuOpen || pages.showFreshMixPicker,
                onOpenPicker = { pages.showFreshMixPicker = true },
                onDismiss = playerBarViewModel::dismissFreshMix,
                modifier = placement,
            )
            if (ready) {
                val hintsFit = !pages.showFullPlayer && !menuOpen && !pages.showFreshMixPicker && !pages.coverTabs &&
                    freshMixPrompt == FreshMixPrompt.Hidden && backStack.currentTop == backStack.topLevelRoute
                CoversHint(
                    quiet = hintsFit && !LocalBackendUiPolicy.current.remote,
                    onChooseSources = {
                        haptic.screenTransition()
                        backStack.add(SongInfoPage(SongInfoDestination.COVERS))
                    },
                    modifier = placement,
                )
                HabitQuickAction(
                    hidden = pages.showFullPlayer || menuOpen || pages.showFreshMixPicker || pages.coverTabs ||
                        freshMixPrompt != FreshMixPrompt.Hidden || backStack.currentTop != backStack.topLevelRoute,
                    onOpenPlaylist = { id ->
                        haptic.screenTransition()
                        backStack.add(PlaylistDetail(id))
                    },
                    modifier = placement,
                )
            }
        },
    )

    ResolvePickerHost()

    if (ready) {
        NewsSheetHost(
            quiet = !pages.showFullPlayer && !pages.coverTabs && !fromNotification && !pages.showProfileSheet &&
                !pages.showFreshMixPicker && !pages.showPlayerSongOptions && backStack.currentTop == backStack.topLevelRoute,
            onOpenPlace = { place ->
                haptic.screenTransition()
                backStack.add(SettingsCategoryDetail(place.category, place.settingId))
            },
            onSetUp = { question ->
                haptic.screenTransition()
                backStack.add(
                    when (question) {
                        is HardwareQuestion.UsbDac -> SettingsCategoryDetail(SettingsCategory.EXTERNAL_AUDIO)
                        is HardwareQuestion.GalaxyBuds -> HeadGestures()
                    },
                )
            },
        )
    }
}
