package com.tanos.inami.feature.shell.settings.player

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.feature.player.PlayerAppearanceViewModel
import com.tanos.inami.feature.shell.R
import com.tanos.inami.feature.shell.settings.LocalSettingsLinks
import com.tanos.inami.feature.shell.settings.LookPreview
import com.tanos.inami.feature.shell.settings.ManagePlayerStyleRow
import com.tanos.inami.feature.shell.settings.SettingsCategory
import com.tanos.inami.feature.shell.settings.SettingsChoiceCard
import com.tanos.inami.feature.shell.settings.SettingsNavigationRow
import com.tanos.inami.feature.shell.settings.SettingsPlainItem
import com.tanos.inami.feature.shell.settings.SettingsSubheader
import com.tanos.inami.feature.shell.settings.SettingsViewModel
import com.tanos.inami.feature.shell.settings.SwitchRow
import com.tanos.inami.feature.shell.settings.activeLook
import com.tanos.inami.feature.shell.settings.displayName
import com.tanos.inami.feature.shell.settings.name
import com.tanos.inami.feature.shell.settings.readableTreeUri
import com.tanos.inami.feature.shell.settings.searchTargetModifier
import com.tanos.inami.feature.shell.settings.settingsCategoryIcon
import com.tanos.inami.feature.shell.settings.settingsIconFor
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.FeatureId
import com.tanos.inami.model.LikeAction
import com.tanos.inami.model.PlayerSwipeMode
import com.tanos.inami.model.toPlayerLook
import com.tanos.inami.provider.ProviderCapability
import com.tanos.inami.provider.ui.LocalProviders

private const val LOOK_TITLE = "Player look"

@Composable
internal fun PlayerSettings(settings: AppSettings, viewModel: SettingsViewModel, onOpen: (SettingsCategory) -> Unit) {
    val links = LocalSettingsLinks.current

    SettingsPlainItem { CurrentLookCard(settings, links.playerLook) }
    ManagePlayerStyleRow()
    SettingsNavigationRow(
        icon = settingsIconFor(stringResource(R.string.settings_progress_bar_style)),
        title = stringResource(R.string.settings_progress_bar_style),
        subtitle = settings.progressBarStyle.displayName(),
        onClick = links.progressStyles,
    )

    SettingsSubheader(stringResource(R.string.settings_mini_player))
    SwitchRow(
        title = stringResource(R.string.settings_match_album_cover),
        subtitle = stringResource(R.string.settings_takes_the_colours_of_the_cover),
        checked = settings.bottomBarAlbumBackdrop,
        onCheckedChange = viewModel::setBottomBarAlbumBackdrop,
    )
    SwitchRow(
        title = stringResource(R.string.settings_skip_button),
        subtitle = stringResource(R.string.settings_next_to_the_play_button),
        checked = settings.miniPlayerSkipButton,
        onCheckedChange = viewModel::setMiniPlayerSkipButton,
    )
    SwitchRow(
        title = stringResource(R.string.settings_play_circle),
        subtitle = stringResource(R.string.settings_round_circle_behind_the_play_button),
        checked = settings.miniPlayerPlayButtonFilled,
        onCheckedChange = viewModel::setMiniPlayerPlayButtonFilled,
    )

    SettingsSubheader(stringResource(R.string.settings_gestures))
    SettingsChoiceCard(
        title = stringResource(R.string.settings_swipe_to_change_song),
        subtitle = if (settings.playerSwipeMode == PlayerSwipeMode.ARTWORK) stringResource(R.string.settings_swipe_over_the_cover) else stringResource(R.string.settings_swipe_anywhere_on_the_player),
        options = listOf(PlayerSwipeMode.ARTWORK, PlayerSwipeMode.FULL_PAGE),
        selected = settings.playerSwipeMode,
        onSelect = viewModel::setPlayerSwipeMode,
        label = { if (it == PlayerSwipeMode.ARTWORK) "Album art" else "Whole page" },
    )

    SettingsSubheader(stringResource(R.string.settings_when_you_like_a_song))
    if (LocalProviders.current.supports(ProviderCapability.DOWNLOAD)) {
        SwitchRow(
            title = stringResource(R.string.settings_download_liked_songs),
            subtitle = likedDownloadLine(settings.downloadTreeUri?.let(::readableTreeUri), settings.downloadOnWifiOnly),
            checked = LikeAction.DOWNLOAD in settings.likeActions,
            onCheckedChange = { viewModel.setLikeAction(LikeAction.DOWNLOAD, it) },
            feature = FeatureId.LIKE_DOWNLOADS,
        )
    }
    SwitchRow(
        title = stringResource(R.string.settings_love_on_last_fm),
        subtitle = stringResource(R.string.settings_also_marks_the_song_as_loved_on),
        checked = LikeAction.LAST_FM_LOVE in settings.likeActions,
        onCheckedChange = { viewModel.setLikeAction(LikeAction.LAST_FM_LOVE, it) },
        feature = FeatureId.LAST_FM_LOVE,
    )

    SettingsSubheader(stringResource(R.string.settings_notification))
    SettingsNavigationRow(
        icon = settingsCategoryIcon(SettingsCategory.NOTIFICATIONS),
        title = SettingsCategory.NOTIFICATIONS.title,
        subtitle = SettingsCategory.NOTIFICATIONS.description,
        onClick = { onOpen(SettingsCategory.NOTIFICATIONS) },
    )
}

/** Says where a liked song ends up and when, before anyone is surprised by it. */
internal fun likedDownloadLine(folder: String?, wifiOnly: Boolean): String {
    val place = if (folder == null) "Saves online songs to your library" else "Saves online songs to $folder"
    return "$place, ${if (wifiOnly) "on Wi-Fi only" else "on mobile data too"}"
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun CurrentLookCard(
    settings: AppSettings,
    onOpen: () -> Unit,
    appearance: PlayerAppearanceViewModel = hiltViewModel(),
) {
    val artwork by appearance.sampleArtworkUri.collectAsStateWithLifecycle()
    val palette by appearance.samplePalette.collectAsStateWithLifecycle()
    val haptic = LocalHapticController.current
    val look = remember(settings) { settings.toPlayerLook() }
    val name = remember(settings) { settings.activeLook().name() }
    val shape = MaterialTheme.shapes.extraLarge
    Surface(
        shape = shape,
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth().then(searchTargetModifier(LOOK_TITLE, shape, onCard = true)),
    ) {
        Box {
            Row(
                Modifier.padding(16.dp).clearAndSetSemantics {},
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                LookPreview(
                    look = look,
                    settings = settings,
                    artworkUri = artwork,
                    palette = palette,
                    playing = false,
                    modifier = Modifier.weight(1f).height(PREVIEW_HEIGHT),
                )
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(LOOK_TITLE, style = MaterialTheme.typography.labelLargeEmphasized, color = MaterialTheme.colorScheme.primary)
                    Text(name, style = MaterialTheme.typography.headlineMediumEmphasized)
                    Text(
                        stringResource(R.string.settings_tap_to_change_the_style_the_layout),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            // The sample player answers to touch, so the button of this card lies on top of it.
            Box(
                Modifier
                    .matchParentSize()
                    .clickable(onClickLabel = stringResource(R.string.settings_change_the_player_look), role = Role.Button) {
                        haptic.quickClick()
                        onOpen()
                    }
                    .semantics { contentDescription = "$LOOK_TITLE, $name" },
            )
        }
    }
}

private val PREVIEW_HEIGHT = 300.dp
