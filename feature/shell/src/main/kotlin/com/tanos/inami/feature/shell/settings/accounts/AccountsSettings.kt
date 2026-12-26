package com.tanos.inami.feature.shell.settings.accounts

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.FolderShared
import androidx.compose.material.icons.rounded.Healing
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.data.YouTubeMusicConnection
import com.tanos.inami.feature.shell.R
import com.tanos.inami.feature.shell.settings.DiscordLogo
import com.tanos.inami.feature.shell.settings.DiscordSettingsViewModel
import com.tanos.inami.feature.shell.settings.LastFmAccessViewModel
import com.tanos.inami.feature.shell.settings.LastFmLogo
import com.tanos.inami.feature.shell.settings.LocalSettingsLinks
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
import com.tanos.inami.feature.streaming.recognition.RecognitionConsentDialog
import com.tanos.inami.provider.ProviderCapability
import com.tanos.inami.provider.ProviderIds
import com.tanos.inami.provider.ui.LocalProviders
import com.tanos.inami.provider.ui.ServiceStatus
import com.tanos.inami.provider.ui.ServiceStep
import com.tanos.inami.provider.ui.ServiceTone

/** Every service Inami can use, each with its state and the one thing left to do. A row opens all there is to that service. */
internal const val MusicServersTitle = "Subsonic and Jellyfin"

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
    servers: MusicServersSettingsViewModel = hiltViewModel(),
) {
    val providers = LocalProviders.current
    val turnOnYouTube = rememberTurnOnYouTube(viewModel)
    val taildriveSettings by taildrive.settings.collectAsStateWithLifecycle()
    val musicServers by servers.servers.collectAsStateWithLifecycle()
    val lastFmAccess by lastFm.access.collectAsStateWithLifecycle()
    val discordState by discord.state.collectAsStateWithLifecycle()
    val discordProblem by discord.problem.collectAsStateWithLifecycle()
    OpenDiscordSignInPages(discord)

    SettingsNote(stringResource(R.string.settings_all_optional_your_own_music_plays_without))

    SettingsSubheader(stringResource(if (providers.hasProviders) R.string.settings_find_and_play_music else R.string.settings_music_on_your_other_devices))
    if (providers.has(ProviderIds.YOUTUBE)) {
        ServiceRow(
            status = youTubeState(settings.streamingEnabled, youTube).status(stringResource(R.string.settings_youtube), YouTubeLogo) { next ->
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
            status = spotifyState(settings.streamingEnabled, spotify).status(stringResource(R.string.settings_spotify), SpotifyLogo) { next ->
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
    val savedServers = musicServers.orEmpty()
    ServiceRow(
        status = ServiceStatus(
            title = MusicServersTitle,
            icon = Icons.Rounded.Dns,
            line = when {
                savedServers.isEmpty() -> stringResource(R.string.settings_music_from_your_own_server)
                savedServers.any { it.needsSignIn } -> stringResource(R.string.settings_sign_in_to_your_server_again)
                else -> savedServers.joinToString { it.name }
            },
            tone = if (savedServers.any { !it.needsSignIn }) ServiceTone.ON else ServiceTone.OFF,
        ),
        onOpen = LocalSettingsLinks.current.musicServers,
    )
    ServiceRow(
        status = ServiceStatus(
            title = SettingsCategory.TAILDRIVE.title,
            icon = Icons.Rounded.FolderShared,
            line = taildriveSettings?.startFolder?.segments?.lastOrNull()?.let { stringResource(R.string.settings_starts_in, it) }
                ?: stringResource(R.string.settings_music_on_your_other_devices_over),
            tone = if (taildriveSettings?.startFolder != null) ServiceTone.ON else ServiceTone.OFF,
        ),
        onOpen = { onOpen(SettingsCategory.TAILDRIVE) },
    )

    SettingsSubheader(stringResource(R.string.settings_share_what_you_play))
    ServiceRow(
        status = lastFmState(profile, settings.scrobblingEnabled, lastFmAccess.keyProblem).status(stringResource(R.string.shell_last_fm), LastFmLogo) { next ->
            if (next == NextStep.CONNECT) onConnectLastFm() else onOpen(SettingsCategory.LAST_FM)
        },
        onOpen = { onOpen(SettingsCategory.LAST_FM) },
    )
    ServiceRow(
        status = discordState(discordState, discordProblem).status(stringResource(R.string.settings_discord), DiscordLogo) { discord.connect() },
        onOpen = { onOpen(SettingsCategory.DISCORD) },
    )

    if (providers.supports(ProviderCapability.SEARCH)) {
        SettingsSubheader(stringResource(R.string.settings_online_search))
        SwitchRow(
            title = stringResource(R.string.settings_deezer_artist_search),
            subtitle = stringResource(R.string.settings_up_to_three_online_artist_matches),
            checked = settings.deezerArtistSearchActive,
            onCheckedChange = viewModel::setDeezerArtistSearchEnabled,
            feature = FeatureId.DEEZER_ARTISTS,
        )
        SwitchRow(
            title = stringResource(R.string.settings_hide_explicit),
            subtitle = stringResource(R.string.settings_hide_explicit_help),
            checked = settings.hideExplicitSongs,
            onCheckedChange = viewModel::setHideExplicitSongs,
        )
        AiMusicSettingsRows(settings.aiMusic, settings.networking.isOffline, onChange = viewModel::setAiMusic)
        SwitchRow(
            title = stringResource(R.string.settings_show_resolving_status),
            subtitle = stringResource(R.string.settings_what_search_is_resolving_or_playing),
            checked = settings.showExtraSearchInformation,
            onCheckedChange = viewModel::setShowExtraSearchInformation,
        )
        if (providers.supports(ProviderCapability.RECOGNITION)) {
            var askConsent by rememberSaveable { mutableStateOf(false) }
            SwitchRow(
                title = stringResource(R.string.settings_song_recognition),
                subtitle = stringResource(R.string.settings_song_recognition_help),
                checked = settings.songRecognitionConsent,
                onCheckedChange = { on -> if (on) askConsent = true else viewModel.setSongRecognitionConsent(false) },
                optimistic = false,
            )
            if (askConsent) {
                RecognitionConsentDialog(
                    agreeLabel = stringResource(R.string.settings_song_recognition_agree),
                    onAgree = {
                        askConsent = false
                        viewModel.setSongRecognitionConsent(true)
                    },
                    onDismiss = { askConsent = false },
                )
            }
        }
    }

    SettingsSubheader(stringResource(R.string.settings_more))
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
                        SettingsCategory.CROSS_SYNCING -> if (settings.crossSyncEnabled) stringResource(R.string.settings_on_2) else stringResource(R.string.settings_off)
                        SettingsCategory.FALLBACKS ->
                            if (settings.streamingFallbacks.enabled) stringResource(R.string.settings_tries_other_sources) else stringResource(R.string.settings_stays_with_the_songs_own_source)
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
