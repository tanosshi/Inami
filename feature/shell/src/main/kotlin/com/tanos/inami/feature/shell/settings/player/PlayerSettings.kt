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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.feature.player.PlayerAppearanceViewModel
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
        icon = settingsIconFor("Progress bar style"),
        title = "Progress bar style",
        subtitle = settings.progressBarStyle.displayName(),
        onClick = links.progressStyles,
    )

    SettingsSubheader("Mini player")
    SwitchRow(
        title = "Match album cover",
        subtitle = "Takes the colours of the cover",
        checked = settings.bottomBarAlbumBackdrop,
        onCheckedChange = viewModel::setBottomBarAlbumBackdrop,
    )
    SwitchRow(
        title = "Skip button",
        subtitle = "Next to the play button",
        checked = settings.miniPlayerSkipButton,
        onCheckedChange = viewModel::setMiniPlayerSkipButton,
    )
    SwitchRow(
        title = "Play circle",
        subtitle = "Round circle behind the play button",
        checked = settings.miniPlayerPlayButtonFilled,
        onCheckedChange = viewModel::setMiniPlayerPlayButtonFilled,
    )

    SettingsSubheader("Gestures")
    SettingsChoiceCard(
        title = "Swipe to change song",
        subtitle = if (settings.playerSwipeMode == PlayerSwipeMode.ARTWORK) "Swipe over the cover" else "Swipe anywhere on the player",
        options = listOf(PlayerSwipeMode.ARTWORK, PlayerSwipeMode.FULL_PAGE),
        selected = settings.playerSwipeMode,
        onSelect = viewModel::setPlayerSwipeMode,
        label = { if (it == PlayerSwipeMode.ARTWORK) "Album art" else "Whole page" },
    )

    SettingsSubheader("When you like a song")
    if (LocalProviders.current.supports(ProviderCapability.DOWNLOAD)) {
        SwitchRow(
            title = "Download liked songs",
            subtitle = likedDownloadLine(settings.downloadTreeUri?.let(::readableTreeUri), settings.downloadOnWifiOnly),
            checked = LikeAction.DOWNLOAD in settings.likeActions,
            onCheckedChange = { viewModel.setLikeAction(LikeAction.DOWNLOAD, it) },
            feature = FeatureId.LIKE_DOWNLOADS,
        )
    }
    SwitchRow(
        title = "Love on Last.fm",
        subtitle = "Also marks the song as loved on your profile",
        checked = LikeAction.LAST_FM_LOVE in settings.likeActions,
        onCheckedChange = { viewModel.setLikeAction(LikeAction.LAST_FM_LOVE, it) },
        feature = FeatureId.LAST_FM_LOVE,
    )

    SettingsSubheader("Notification")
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
                        "Tap to change the style, the layout and the buttons",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            // The sample player answers to touch, so the button of this card lies on top of it.
            Box(
                Modifier
                    .matchParentSize()
                    .clickable(onClickLabel = "Change the player look", role = Role.Button) {
                        haptic.quickClick()
                        onOpen()
                    }
                    .semantics { contentDescription = "$LOOK_TITLE, $name" },
            )
        }
    }
}

private val PREVIEW_HEIGHT = 300.dp
