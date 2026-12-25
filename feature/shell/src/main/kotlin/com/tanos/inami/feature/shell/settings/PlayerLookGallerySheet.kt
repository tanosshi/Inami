package com.tanos.inami.feature.shell.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.Brush
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.InamiConnectedChoiceGroup
import com.tanos.inami.designsystem.component.InamiDropdownMenu
import com.tanos.inami.designsystem.component.InamiDropdownMenuItem
import com.tanos.inami.designsystem.component.ModalBottomSheet
import com.tanos.inami.designsystem.component.rememberModalBottomSheetState
import com.tanos.inami.designsystem.theme.cardShape
import com.tanos.inami.feature.player.PlayerLookPreviewHost
import com.tanos.inami.feature.shell.R
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.ArtworkPalette
import com.tanos.inami.model.PlayerControlStyle
import com.tanos.inami.model.PlayerLookPreset
import com.tanos.inami.model.PlayerLookSnapshot
import com.tanos.inami.model.SavedPlayerLook
import com.tanos.inami.model.UiPreset
import com.tanos.inami.model.toPlayerLook
import com.tanos.inami.model.withPlayerLook

internal data class ActiveLook(val preset: PlayerLookPreset?, val saved: SavedPlayerLook?) {
    val isCustom: Boolean get() = preset == null && saved == null
}

internal fun AppSettings.activeLook(): ActiveLook {
    val preset = PlayerLookPreset.detect(this)
    return ActiveLook(preset, if (preset == null) savedPlayerLooks.firstOrNull { it.matches(this) } else null)
}

internal fun ActiveLook.name(): String = preset?.title ?: saved?.name ?: "Custom look"

internal fun availablePlayerLooks(play: Boolean): List<PlayerLookPreset> =
    if (play) PlayerLookPreset.entries.filterNot { it.isVendor } else PlayerLookPreset.entries

private enum class LookRowAction { APPLY, RENAME, DUPLICATE, SHARE, DELETE }

private val TilePhoneWidth = 411.dp
private val TilePhoneHeight = 914.dp
private val TilePreviewHeight = 190.dp
private val TileWidth = 140.dp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PlayerLookGallerySheet(
    active: ActiveLook,
    savedLooks: List<SavedPlayerLook>,
    presets: List<PlayerLookPreset>,
    customLook: PlayerLookSnapshot?,
    settings: AppSettings,
    title: String,
    artist: String,
    artworkUri: String?,
    palette: ArtworkPalette?,
    controlStyle: PlayerControlStyle,
    onSelectLayout: (PlayerControlStyle) -> Unit,
    onDismiss: () -> Unit,
    onSaveCurrent: () -> Unit,
    onApplyPreset: (PlayerLookPreset) -> Unit,
    onApplySaved: (SavedPlayerLook) -> Unit,
    onApplyCustom: (PlayerLookSnapshot) -> Unit,
    onRenameSaved: (SavedPlayerLook) -> Unit,
    onDuplicateSaved: (SavedPlayerLook) -> Unit,
    onShareSaved: (SavedPlayerLook) -> Unit,
    onDeleteSaved: (SavedPlayerLook) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val stills = rememberPlayerStills()
    var menuFor by remember { mutableStateOf<String?>(null) }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        LazyColumn(
            modifier = Modifier.fillMaxWidth().navigationBarsPadding(),
            contentPadding = PaddingValues(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                Column(
                    modifier = Modifier.padding(horizontal = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(stringResource(R.string.settings_looks), style = MaterialTheme.typography.titleLargeEmphasized)
                    Text(
                        stringResource(R.string.settings_pick_a_layout_and_a_look_or),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    FilledTonalButton(onClick = onSaveCurrent, modifier = Modifier.fillMaxWidth().height(52.dp)) {
                        Icon(Icons.Rounded.BookmarkAdd, contentDescription = null, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.size(10.dp))
                        Text(stringResource(R.string.settings_save_current_look))
                    }
                }
            }
            item {
                LayoutChoiceGroup(
                    controlStyle = controlStyle,
                    onSelect = onSelectLayout,
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 2.dp),
                )
            }
            item {
                Text(
                    stringResource(R.string.settings_built_in),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(start = 24.dp, top = 6.dp),
                )
            }
            item {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 24.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(presets, key = { it.name }) { preset ->
                        PresetTile(
                            stills = stills,
                            preset = preset,
                            settings = settings,
                            look = remember(preset, settings) { preset.applyTo(settings).toPlayerLook() },
                            title = title,
                            artist = artist,
                            artworkUri = artworkUri,
                            palette = palette,
                            selected = preset == active.preset,
                            onClick = { if (preset != active.preset) onApplyPreset(preset) },
                        )
                    }
                }
            }
            if (customLook != null) {
                item {
                    GalleryRow(
                        title = stringResource(R.string.settings_custom),
                        subtitle = stringResource(R.string.settings_your_look_before_you_picked_a_preset),
                        selected = active.isCustom,
                        onClick = { if (!active.isCustom) onApplyCustom(customLook) },
                        modifier = Modifier.padding(horizontal = 24.dp),
                    )
                }
            }
            if (savedLooks.isNotEmpty()) {
                item {
                    Text(
                        stringResource(R.string.settings_yours),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(start = 24.dp, top = 6.dp),
                    )
                }
                items(savedLooks, key = { it.id }) { saved ->
                    Box(Modifier.padding(horizontal = 24.dp)) {
                        GalleryRow(
                            title = saved.name,
                            subtitle = stringResource(R.string.settings_saved_preset),
                            selected = active.saved?.id == saved.id,
                            badge = Icons.Rounded.Bookmark,
                            onClick = { if (active.saved?.id != saved.id) onApplySaved(saved) },
                            onMenu = { menuFor = saved.id },
                        )
                        SavedLookMenu(
                            expanded = menuFor == saved.id,
                            applied = active.saved?.id == saved.id,
                            onDismiss = { menuFor = null },
                            onAction = { action ->
                                menuFor = null
                                when (action) {
                                    LookRowAction.APPLY -> if (active.saved?.id != saved.id) onApplySaved(saved)
                                    LookRowAction.RENAME -> onRenameSaved(saved)
                                    LookRowAction.DUPLICATE -> onDuplicateSaved(saved)
                                    LookRowAction.SHARE -> onShareSaved(saved)
                                    LookRowAction.DELETE -> onDeleteSaved(saved)
                                }
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LayoutChoiceGroup(
    controlStyle: PlayerControlStyle,
    onSelect: (PlayerControlStyle) -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptic = LocalHapticController.current
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = cardShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(stringResource(R.string.settings_layout), style = MaterialTheme.typography.titleSmallEmphasized)
            InamiConnectedChoiceGroup(
                options = PlayerControlStyle.entries,
                selected = controlStyle,
                onSelect = { style ->
                    haptic.pillTabSwitch()
                    onSelect(style)
                },
                label = { style ->
                    when (style) {
                        PlayerControlStyle.MATERIAL -> "Material"
                        PlayerControlStyle.GLASS -> "Poster"
                        PlayerControlStyle.PLAIN -> "Desktop"
                    }
                },
            )
            Text(
                controlStyle.description(),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** Everything a look's picture shows; the rest of the settings can change without drawing it again. */
private data class PresetStillKey(
    val look: PlayerLookSnapshot,
    val title: String,
    val artist: String,
    val artworkUri: String?,
    val palette: ArtworkPalette?,
    val paper: Color,
    val accent: Color,
)

@Composable
internal fun PresetTile(
    stills: PlayerStills,
    preset: PlayerLookPreset,
    settings: AppSettings,
    look: PlayerLookSnapshot,
    title: String,
    artist: String,
    artworkUri: String?,
    palette: ArtworkPalette?,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        modifier = Modifier.width(TileWidth),
        shape = cardShape(24.dp),
        color = if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
        border = if (selected) {
            androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.primary)
        } else {
            null
        },
    ) {
        Column(Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val colors = MaterialTheme.colorScheme
            PlayerStill(
                stills = stills,
                slot = preset.name,
                key = PresetStillKey(look, title, artist, artworkUri, palette, colors.surface, colors.primary),
                artworkUri = artworkUri,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(TilePreviewHeight)
                    .clip(cardShape(16.dp))
                    .background(colors.surfaceContainerLowest)
                    .border(1.dp, colors.outlineVariant, cardShape(16.dp)),
            ) {
                Box(
                    modifier = Modifier
                        .requiredSize(TilePhoneWidth, TilePhoneHeight)
                        .scale(TilePreviewHeight.value / TilePhoneHeight.value),
                ) {
                    if (look.uiPreset != UiPreset.DEFAULT) {
                        VendorPlayerPreview(
                            settings = remember(settings, look) { settings.withPlayerLook(look).forStill(look) },
                            songTitle = title,
                            songArtist = artist,
                            artworkUri = artworkUri,
                            palette = palette,
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else {
                        PlayerLookPreviewHost(
                            look = look,
                            title = title,
                            artist = artist,
                            artworkUri = artworkUri,
                            palette = palette,
                            playing = false,
                            onTarget = {},
                            availableHeightDp = TilePhoneHeight.value,
                        )
                    }
                }
            }
            Text(
                preset.title,
                style = if (selected) {
                    MaterialTheme.typography.labelLargeEmphasized
                } else {
                    MaterialTheme.typography.labelLarge
                },
                color = if (selected) {
                    MaterialTheme.colorScheme.onSecondaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
        }
    }
}

@Composable
private fun SavedLookMenu(
    expanded: Boolean,
    applied: Boolean,
    onDismiss: () -> Unit,
    onAction: (LookRowAction) -> Unit,
) {
    InamiDropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        InamiDropdownMenuItem(
            text = if (applied) stringResource(R.string.settings_applied) else stringResource(R.string.settings_apply),
            leadingIcon = { Icon(if (applied) Icons.Filled.Check else Icons.Rounded.Brush, contentDescription = null) },
            enabled = !applied,
            onClick = { onAction(LookRowAction.APPLY) },
        )
        InamiDropdownMenuItem(
            text = stringResource(R.string.settings_rename),
            leadingIcon = { Icon(Icons.Rounded.Edit, contentDescription = null) },
            onClick = { onAction(LookRowAction.RENAME) },
        )
        InamiDropdownMenuItem(
            text = stringResource(R.string.settings_duplicate),
            leadingIcon = { Icon(Icons.Rounded.ContentCopy, contentDescription = null) },
            onClick = { onAction(LookRowAction.DUPLICATE) },
        )
        InamiDropdownMenuItem(
            text = stringResource(R.string.shell_share),
            leadingIcon = { Icon(Icons.Rounded.Share, contentDescription = null) },
            onClick = { onAction(LookRowAction.SHARE) },
        )
        HorizontalDivider()
        InamiDropdownMenuItem(
            text = stringResource(R.string.shell_delete),
            leadingIcon = { Icon(Icons.Rounded.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
            onClick = { onAction(LookRowAction.DELETE) },
        )
    }
}

@Composable
private fun GalleryRow(
    title: String,
    subtitle: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    badge: ImageVector? = null,
    onMenu: (() -> Unit)? = null,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = cardShape(20.dp),
        color = if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .combinedClickable(role = androidx.compose.ui.semantics.Role.RadioButton, onClick = onClick)
                .padding(start = 16.dp, end = 6.dp, top = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (badge != null) {
                        Icon(badge, contentDescription = stringResource(R.string.settings_saved_preset), modifier = Modifier.size(14.dp))
                    }
                    Text(title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (selected) {
                Icon(Icons.Filled.Check, contentDescription = stringResource(R.string.settings_applied), tint = MaterialTheme.colorScheme.primary)
            }
            if (onMenu != null) {
                IconButton(onClick = onMenu) {
                    Icon(Icons.Rounded.MoreVert, contentDescription = stringResource(R.string.settings_more_ways_to_use, title))
                }
            }
        }
    }
}

@Composable
internal fun PlayerLookPresetRail(
    presets: List<PlayerLookPreset>,
    selected: PlayerLookPreset?,
    onApply: (PlayerLookPreset) -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        items(presets, key = { it.name }) { preset ->
            PresetCard(
                title = preset.title,
                selected = preset == selected,
                onClick = { if (preset != selected) onApply(preset) },
            )
        }
    }
}

@Composable
internal fun PresetCard(
    title: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onClick,
        modifier = modifier.width(112.dp).height(56.dp),
        shape = cardShape(16.dp),
        color = if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Box(Modifier.fillMaxSize().padding(horizontal = 14.dp), contentAlignment = Alignment.CenterStart) {
            Text(
                title,
                style = if (selected) MaterialTheme.typography.labelLargeEmphasized else MaterialTheme.typography.labelLarge,
                color = if (selected) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
