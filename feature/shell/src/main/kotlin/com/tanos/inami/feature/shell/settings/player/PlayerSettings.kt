package com.tanos.inami.feature.shell.settings.player

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.theme.cardShapes
import com.tanos.inami.feature.player.PlayerAppearanceViewModel
import com.tanos.inami.feature.shell.R
import com.tanos.inami.feature.shell.settings.LocalSettingsLinks
import com.tanos.inami.feature.shell.settings.LookPreview
import com.tanos.inami.feature.shell.settings.ManagePlayerStyleRow
import com.tanos.inami.feature.shell.settings.PlayerStill
import com.tanos.inami.feature.shell.settings.SettingsCategory
import com.tanos.inami.feature.shell.settings.SettingsChoiceCard
import com.tanos.inami.feature.shell.settings.SettingsNavigationRow
import com.tanos.inami.feature.shell.settings.SettingsPlainItem
import com.tanos.inami.feature.shell.settings.SettingsSubheader
import com.tanos.inami.feature.shell.settings.SettingsViewModel
import com.tanos.inami.feature.shell.settings.SwitchRow
import com.tanos.inami.feature.shell.settings.activeLook
import com.tanos.inami.feature.shell.settings.displayName
import com.tanos.inami.feature.shell.settings.forStill
import com.tanos.inami.feature.shell.settings.name
import com.tanos.inami.feature.shell.settings.playerReferenceSize
import com.tanos.inami.feature.shell.settings.readableTreeUri
import com.tanos.inami.feature.shell.settings.rememberPlayerStills
import com.tanos.inami.feature.shell.settings.searchTargetModifier
import com.tanos.inami.feature.shell.settings.settingsCategoryIcon
import com.tanos.inami.feature.shell.settings.settingsIconFor
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.FeatureId
import com.tanos.inami.model.LikeAction
import com.tanos.inami.model.PlayerSwipeMode
import com.tanos.inami.model.toPlayerLook
import com.tanos.inami.model.usesSeekBarStyle
import com.tanos.inami.provider.ProviderCapability
import com.tanos.inami.provider.ui.LocalProviders

private const val LOOK_TITLE = "Player look"

@Composable
internal fun PlayerSettings(settings: AppSettings, viewModel: SettingsViewModel, onOpen: (SettingsCategory) -> Unit) {
    val links = LocalSettingsLinks.current
    val barShown = remember(settings) { settings.toPlayerLook().usesSeekBarStyle }

    SettingsPlainItem { CurrentLookCard(settings, links.playerLook) }
    ManagePlayerStyleRow()
    SettingsNavigationRow(
        icon = settingsIconFor(stringResource(R.string.settings_progress_bar_style)),
        title = stringResource(R.string.settings_progress_bar_style),
        subtitle = if (barShown) settings.progressBarStyle.displayName() else stringResource(R.string.settings_this_look_has_its_own_seek_control),
        onClick = links.progressStyles,
        enabled = barShown,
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
        subtitle = stringResource(R.string.settings_filled_shape_behind_the_play_button),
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
    val previewSong by appearance.previewSong.collectAsStateWithLifecycle()
    val haptic = LocalHapticController.current
    val look = remember(settings) { settings.toPlayerLook() }
    val active = remember(settings) { settings.activeLook() }
    val name = active.name()
    val frame = playerReferenceSize()
    val stills = rememberPlayerStills()
    val colors = MaterialTheme.colorScheme
    val interactionSource = remember { MutableInteractionSource() }
    val open = {
        haptic.quickClick()
        onOpen()
    }
    val shape = cardShapes.extraLarge
    Surface(
        onClick = open,
        shape = shape,
        color = MaterialTheme.colorScheme.surfaceContainer,
        interactionSource = interactionSource,
        modifier = Modifier
            .fillMaxWidth()
            .then(searchTargetModifier(LOOK_TITLE, shape, onCard = true))
            .semantics { contentDescription = "$LOOK_TITLE, $name" },
    ) {
        BoxWithConstraints(Modifier.padding(16.dp).clearAndSetSemantics {}) {
            val aspect = frame.width / frame.height
            val previewWidth = minOf(maxWidth * PREVIEW_SHARE, PreviewMaxHeight * aspect)
            Row(horizontalArrangement = Arrangement.spacedBy(20.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(previewWidth, previewWidth / aspect)) {
                    previewSong?.let { song ->
                        PlayerStill(
                            stills = stills,
                            slot = LOOK_TITLE,
                            key = listOf(settings, song, colors.surface, colors.primary, frame),
                            artworkUri = song.artworkUri,
                            modifier = Modifier.fillMaxSize(),
                        ) {
                            LookPreview(
                                look = look,
                                settings = remember(settings, look) { settings.forStill(look) },
                                song = song,
                                playing = false,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                    }
                    // The sample player answers to touch, which belongs to the card.
                    Box(Modifier.matchParentSize().clickable(interactionSource, indication = null, onClick = open))
                }
                Column(Modifier.weight(1f)) {
                    Text(LOOK_TITLE, style = MaterialTheme.typography.labelLargeEmphasized, color = MaterialTheme.colorScheme.primary)
                    Text(name, style = MaterialTheme.typography.headlineSmallEmphasized, modifier = Modifier.padding(top = 4.dp))
                    Text(
                        text = active.preset?.description ?: stringResource(R.string.settings_your_own_mix),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                    FilledTonalButton(onClick = open, shapes = ButtonDefaults.shapes(), modifier = Modifier.padding(top = 16.dp)) {
                        Text(stringResource(R.string.settings_change))
                    }
                }
            }
        }
    }
}

private val PreviewMaxHeight = 380.dp
private const val PREVIEW_SHARE = 0.52f
