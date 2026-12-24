package com.tanos.inami.feature.shell.settings.accounts

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.FolderShared
import androidx.compose.material.icons.rounded.Healing
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.data.YouTubeMusicConnection
import com.tanos.inami.feature.shell.settings.DiscordLogo
import com.tanos.inami.feature.shell.settings.DiscordSettingsViewModel
import com.tanos.inami.feature.shell.settings.LastFmAccessViewModel
import com.tanos.inami.feature.shell.settings.LastFmLogo
import com.tanos.inami.feature.shell.settings.OnlineAccountActions
import com.tanos.inami.feature.shell.settings.OpenDiscordSignInPages
import com.tanos.inami.feature.shell.settings.SettingsCategory
import com.tanos.inami.feature.shell.settings.SettingsNavigationRow
import com.tanos.inami.feature.shell.settings.SettingsNote
import com.tanos.inami.feature.shell.settings.SettingsSubheader
import com.tanos.inami.feature.shell.settings.SettingsViewModel
import com.tanos.inami.feature.shell.settings.SpotifyLogo
import com.tanos.inami.feature.shell.settings.SwitchRow
import com.tanos.inami.feature.shell.settings.TaildriveSettingsViewModel
import com.tanos.inami.feature.shell.settings.YouTubeLogo
import com.tanos.inami.feature.shell.settings.isAvailable
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.FeatureId
import com.tanos.inami.model.OnlineService
import com.tanos.inami.model.ProfileUiState
import com.tanos.inami.provider.ProviderCapability
import com.tanos.inami.provider.ProviderIds
import com.tanos.inami.provider.ui.LocalProviders
import com.tanos.inami.provider.ui.ServiceStatus
import com.tanos.inami.provider.ui.ServiceStep
import com.tanos.inami.provider.ui.ServiceTone

/** Every service Inami can use, each with its state and the one thing left to do. A row opens all there is to that service. */
@Composable
internal fun AccountsSettings(
    settings: AppSettings,
    profile: ProfileUiState,
    youTube: YouTubeMusicConnection,
    spotify: YouTubeMusicConnection,
    accountActions: (OnlineService) -> OnlineAccountActions,
    onConnectLastFm: () -> Unit,
    onOpen: (SettingsCategory) -> Unit,
    viewModel: SettingsViewModel = hiltViewModel(),
    discord: DiscordSettingsViewModel = hiltViewModel(),
    lastFm: LastFmAccessViewModel = hiltViewModel(),
    taildrive: TaildriveSettingsViewModel = hiltViewModel(),
) {
    val providers = LocalProviders.current
    val turnOnYouTube = rememberTurnOnYouTube(viewModel)
    val taildriveSettings by taildrive.settings.collectAsStateWithLifecycle()
    val lastFmAccess by lastFm.access.collectAsStateWithLifecycle()
    val discordState by discord.state.collectAsStateWithLifecycle()
    val discordProblem by discord.problem.collectAsStateWithLifecycle()
    OpenDiscordSignInPages(discord)

    SettingsNote("All optional. Your own music plays without any of them.")

    SettingsSubheader("Find and play music")
    if (providers.has(ProviderIds.YOUTUBE)) {
        ServiceRow(
            status = youTubeState(settings.streamingEnabled, youTube).status("YouTube", YouTubeLogo) { next ->
                if (next == NextStep.TURN_ON) turnOnYouTube {} else accountActions(OnlineService.YOUTUBE_MUSIC).onBrowserLogin()
            },
            onOpen = { onOpen(SettingsCategory.YOUTUBE_MUSIC) },
        )
    }
    providers.uis.forEachIndexed { index, ui ->
        key(index) {
            ui.serviceStatus()?.let { ServiceRow(status = it, onOpen = { onOpen(SettingsCategory.SOULSEEK) }) }
        }
    }
    if (providers.has(ProviderIds.SPOTIFY)) {
        ServiceRow(
            status = spotifyState(settings.streamingEnabled, spotify).status("Spotify", SpotifyLogo) { next ->
                when {
                    next == NextStep.TURN_ON -> turnOnYouTube {}
                    // The page says that signing in turns YouTube on too, so the first sign-in starts there.
                    settings.streamingEnabled -> accountActions(OnlineService.SPOTIFY).onBrowserLogin()
                    else -> onOpen(SettingsCategory.SPOTIFY)
                }
            },
            onOpen = { onOpen(SettingsCategory.SPOTIFY) },
        )
    }
    ServiceRow(
        status = ServiceStatus(
            title = SettingsCategory.TAILDRIVE.title,
            icon = Icons.Rounded.FolderShared,
            line = taildriveSettings?.startFolder?.segments?.lastOrNull()?.let { "Starts in $it" }
                ?: "Music on your other devices, over Tailscale",
            tone = if (taildriveSettings?.startFolder != null) ServiceTone.ON else ServiceTone.OFF,
        ),
        onOpen = { onOpen(SettingsCategory.TAILDRIVE) },
    )

    SettingsSubheader("Share what you play")
    ServiceRow(
        status = lastFmState(profile, settings.scrobblingEnabled, lastFmAccess.keyProblem).status("Last.fm", LastFmLogo) { next ->
            if (next == NextStep.CONNECT) onConnectLastFm() else onOpen(SettingsCategory.LAST_FM)
        },
        onOpen = { onOpen(SettingsCategory.LAST_FM) },
    )
    ServiceRow(
        status = discordState(discordState, discordProblem).status("Discord", DiscordLogo) { discord.connect() },
        onOpen = { onOpen(SettingsCategory.DISCORD) },
    )

    if (providers.supports(ProviderCapability.SEARCH)) {
        SettingsSubheader("Online search")
        SwitchRow(
            title = "Deezer artist search",
            subtitle = "Up to three online artist matches",
            checked = settings.deezerArtistSearchActive,
            onCheckedChange = viewModel::setDeezerArtistSearchEnabled,
            feature = FeatureId.DEEZER_ARTISTS,
        )
        SwitchRow(
            title = "Show resolving status",
            subtitle = "What Search is resolving or playing",
            checked = settings.showExtraSearchInformation,
            onCheckedChange = viewModel::setShowExtraSearchInformation,
        )
    }

    SettingsSubheader("More")
    listOf(
        SettingsCategory.FALLBACKS to Icons.Rounded.Healing,
        SettingsCategory.CROSS_SYNCING to Icons.Rounded.Sync,
        SettingsCategory.PLUGINS to Icons.Rounded.Extension,
    ).forEach { (page, icon) ->
        if (page.isAvailable(providers)) {
            key(page) {
                SettingsNavigationRow(
                    icon = icon,
                    title = page.title,
                    subtitle = when (page) {
                        SettingsCategory.CROSS_SYNCING -> if (settings.crossSyncEnabled) "On" else "Off"
                        SettingsCategory.FALLBACKS ->
                            if (settings.streamingFallbacks.enabled) "Tries other sources" else "Stays with the song's own source"
                        else -> page.description
                    },
                    onClick = { onOpen(page) },
                )
            }
        }
    }
}

private fun ServiceState.status(title: String, icon: ImageVector, onNext: (NextStep) -> Unit) = ServiceStatus(
    title = title,
    icon = icon,
    line = line,
    tone = tone,
    step = next?.let { ServiceStep(it.label) { onNext(it) } },
    busy = busy,
)
