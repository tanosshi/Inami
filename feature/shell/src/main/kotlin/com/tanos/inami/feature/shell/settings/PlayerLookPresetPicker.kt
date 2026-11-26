package com.tanos.inami.feature.shell.settings

import androidx.compose.material3.DropdownMenuItem
import com.tanos.inami.designsystem.component.InamiDropdownMenuItem
import com.tanos.inami.designsystem.component.InamiDropdownMenu
import com.tanos.inami.designsystem.component.InamiTooltip
import com.tanos.inami.provider.ui.LocalProviders
import com.tanos.inami.provider.DistributionChannel
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.Brush
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.ArtworkImage
import com.tanos.inami.feature.player.style.PlayerStylePreviewSurface
import com.tanos.inami.feature.player.style.playerGlass
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.ArtworkPalette
import com.tanos.inami.model.PlayButtonStyle
import com.tanos.inami.model.PlayerControlStyle
import com.tanos.inami.model.PlayerCoverStyle
import com.tanos.inami.model.PlayerLookPreset
import com.tanos.inami.model.PlayerStyle
import com.tanos.inami.model.SavedPlayerLook
import com.tanos.inami.model.UiPreset

private enum class SavedLookAction { RENAME, DELETE }

private data class SavedLookDialog(val id: String, val action: SavedLookAction) {
    companion object {
        val Saver = androidx.compose.runtime.saveable.Saver<SavedLookDialog?, List<String>>(
            save = { it?.let { dialog -> listOf(dialog.id, dialog.action.name) } ?: emptyList() },
            restore = { saved -> saved.takeIf { it.size == 2 }?.let { SavedLookDialog(it[0], SavedLookAction.valueOf(it[1])) } },
        )
    }
}

/** Long-press menu of a saved preset. */
@Composable
private fun SavedLookMenu(
    expanded: Boolean,
    applied: Boolean,
    onDismiss: () -> Unit,
    onApply: () -> Unit,
    onRename: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit,
) {
    InamiDropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        InamiDropdownMenuItem(
            text = if (applied) "Applied" else "Apply",
            leadingIcon = { Icon(if (applied) Icons.Rounded.Check else Icons.Rounded.Brush, contentDescription = null) },
            enabled = !applied,
            onClick = onApply,
        )
        InamiDropdownMenuItem(
            text = "Rename",
            leadingIcon = { Icon(Icons.Rounded.Edit, contentDescription = null) },
            onClick = onRename,
        )
        InamiDropdownMenuItem(
            text = "Share",
            leadingIcon = { Icon(Icons.Rounded.Share, contentDescription = null) },
            onClick = onShare,
        )
        HorizontalDivider()
        DropdownMenuItem(
            text = { Text("Delete", color = MaterialTheme.colorScheme.error) },
            leadingIcon = { Icon(Icons.Rounded.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
            onClick = onDelete,
        )
    }
}

/** What the picker shows as selected: a built-in look, else a saved one, else neither (a custom look). */
internal data class ActiveLook(val preset: PlayerLookPreset?, val saved: SavedPlayerLook?) {
    val isCustom: Boolean get() = preset == null && saved == null
}

internal fun AppSettings.activeLook(): ActiveLook {
    val preset = PlayerLookPreset.detect(this)
    return ActiveLook(preset, if (preset == null) savedPlayerLooks.firstOrNull { it.matches(this) } else null)
}

internal fun ActiveLook.name(): String = preset?.title ?: saved?.name ?: "Custom look"

@Composable
internal fun PlayerLookPresetPicker(
    settings: AppSettings,
    artworkUri: String?,
    palette: ArtworkPalette?,
    canUndo: Boolean,
    onPresetSelected: (PlayerLookPreset) -> Unit,
    onSavedSelected: (SavedPlayerLook) -> Unit,
    onRenameSaved: (String, String) -> Unit,
    onDeleteSaved: (String) -> Unit,
    customLook: AppSettings?,
    onCustomSelected: (AppSettings) -> Unit,
    onUndo: () -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
) {
    val haptic = LocalHapticController.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var collapsed by rememberSaveable { mutableStateOf(false) }
    var menuFor by remember { mutableStateOf<String?>(null) }
    var dialog by rememberSaveable(stateSaver = SavedLookDialog.Saver) { mutableStateOf<SavedLookDialog?>(null) }
    val active = remember(settings) { settings.activeLook() }
    val looks = availablePlayerLooks()
    val presetStyles = remember(settings, looks) { looks.associateWith { it.applyTo(settings).playerStyle } }
    val saved = settings.savedPlayerLooks
    // The current look while it matches nothing, otherwise the last one that didn't.
    val custom = if (active.isCustom) settings else customLook
    val listState = rememberLazyListState()
    LaunchedEffect(Unit) {
        val leading = if (custom != null) 1 else 0
        val index = when {
            active.saved != null -> leading + saved.indexOf(active.saved)
            active.preset != null -> leading + saved.size + looks.indexOf(active.preset).coerceAtLeast(0)
            else -> return@LaunchedEffect
        }
        listState.scrollToItem(index)
    }
    dialog?.let { open ->
        val target = saved.firstOrNull { it.id == open.id } ?: return@let
        when (open.action) {
            SavedLookAction.RENAME -> LookNameDialog(
                title = "Rename preset",
                intro = "Only the name changes; the look stays as saved.",
                icon = Icons.Rounded.Edit,
                initial = target.name,
                takenNames = saved.filter { it.id != target.id }.map { it.name },
                replaceAllowed = false,
                confirmLabel = "Rename",
                onConfirm = { name ->
                    haptic.successPulse()
                    onRenameSaved(target.id, name)
                    dialog = null
                },
                onDismiss = { dialog = null },
            )
            SavedLookAction.DELETE -> ConfirmLookDialog(
                title = "Delete “${target.name}”?",
                text = if (active.saved?.id == target.id) {
                    "The preset is removed. The player keeps this look until you change it. This can't be undone."
                } else {
                    "The preset is removed from your presets. This can't be undone."
                },
                confirm = "Delete",
                icon = Icons.Rounded.Delete,
                destructive = true,
                onConfirm = {
                    haptic.heavyCameraShutter()
                    onDeleteSaved(target.id)
                    dialog = null
                },
                onDismiss = { dialog = null },
            )
        }
    }
    Column(
        modifier.fillMaxWidth().animateContentSize(InamiMotion.current.spatial()),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(contentPadding),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text("Presets", style = MaterialTheme.typography.titleMediumEmphasized)
                Text(
                    text = when {
                        active.preset != null -> active.preset.description
                        active.saved != null -> "Your saved preset"
                        else -> "What you've made"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            InamiTooltip("Undo last change") {
                FilledTonalIconButton(
                    onClick = {
                        haptic.quickClick()
                        onUndo()
                    },
                    enabled = canUndo,
                    shapes = IconButtonDefaults.shapes(),
                ) {
                    Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = "Undo last change")
                }
            }
            val collapseAngle by animateFloatAsState(
                targetValue = if (collapsed) 0f else 180f,
                animationSpec = InamiMotion.current.fastSpatial(),
                label = "collapseAngle",
            )
            InamiTooltip(if (collapsed) "Show presets" else "Hide presets") {
                FilledTonalIconButton(
                    onClick = {
                        haptic.quickClick()
                        collapsed = !collapsed
                    },
                    shapes = IconButtonDefaults.shapes(),
                ) {
                    Icon(
                        Icons.Rounded.ExpandMore,
                        contentDescription = if (collapsed) "Show presets" else "Hide presets",
                        modifier = Modifier.graphicsLayer { rotationZ = collapseAngle },
                    )
                }
            }
        }
        if (!collapsed) {
            LazyRow(
                state = listState,
                contentPadding = contentPadding,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
            if (custom != null) {
                item(key = "custom") {
                    PresetCard(
                        title = "Custom",
                        vendor = custom.uiPreset,
                        style = custom.playerStyle,
                        artworkUri = artworkUri,
                        palette = palette,
                        selected = active.isCustom,
                        onClick = {
                            if (!active.isCustom) {
                                haptic.successPulse()
                                onCustomSelected(custom)
                            }
                        },
                        modifier = Modifier.animateItem(fadeInSpec = InamiMotion.current.effects(), placementSpec = InamiMotion.current.spatial(), fadeOutSpec = InamiMotion.current.effects()),
                    )
                }
            }
            items(saved, key = { "saved-${it.id}" }) { look ->
                val applied = active.saved?.id == look.id
                val apply = {
                    if (!applied) {
                        haptic.successPulse()
                        onSavedSelected(look)
                    }
                }
                Box(Modifier.animateItem(fadeInSpec = InamiMotion.current.effects(), placementSpec = InamiMotion.current.spatial(), fadeOutSpec = InamiMotion.current.effects())) {
                    PresetCard(
                        title = look.name,
                        vendor = look.look.uiPreset,
                        style = look.look.playerStyle,
                        artworkUri = artworkUri,
                        palette = palette,
                        selected = applied,
                        onClick = apply,
                        onLongClick = {
                            haptic.sectionOpen()
                            menuFor = look.id
                        },
                        badge = Icons.Rounded.Bookmark,
                    )
                    SavedLookMenu(
                        expanded = menuFor == look.id,
                        applied = applied,
                        onDismiss = { menuFor = null },
                        onApply = {
                            menuFor = null
                            apply()
                        },
                        onRename = {
                            menuFor = null
                            haptic.quickClick()
                            dialog = SavedLookDialog(look.id, SavedLookAction.RENAME)
                        },
                        onShare = {
                            menuFor = null
                            haptic.quickClick()
                            scope.launch { shareSavedPlayerLook(context, look) }
                        },
                        onDelete = {
                            menuFor = null
                            haptic.quickClick()
                            dialog = SavedLookDialog(look.id, SavedLookAction.DELETE)
                        },
                    )
                }
            }
            items(looks, key = { it.name }) { preset ->
                PresetCard(
                    title = preset.title,
                    vendor = preset.vendor,
                    style = presetStyles.getValue(preset),
                    artworkUri = artworkUri,
                    palette = palette,
                    selected = preset == active.preset,
                    onClick = {
                        if (preset != active.preset) {
                            haptic.successPulse()
                            onPresetSelected(preset)
                        }
                    },
                    modifier = Modifier.animateItem(fadeInSpec = InamiMotion.current.effects(), placementSpec = InamiMotion.current.spatial(), fadeOutSpec = InamiMotion.current.effects()),
                )
            }
            }
        }
    }
}

@Composable
internal fun PresetCard(
    title: String,
    vendor: UiPreset,
    style: PlayerStyle,
    artworkUri: String?,
    palette: ArtworkPalette?,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    badge: ImageVector? = null,
) {
    val motion = InamiMotion.current
    val corner by animateDpAsState(if (selected) 28.dp else 18.dp, motion.fastSpatial(), label = "presetCorner")
    val scale by animateFloatAsState(if (selected) 1f else 0.94f, motion.spatial(), label = "presetScale")
    val ring by animateColorAsState(
        targetValue = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0f),
        animationSpec = motion.fastEffects(),
        label = "presetRing",
    )
    val shape = RoundedCornerShape(corner)
    Column(
        modifier = modifier
            .width(ThumbWidth)
            .combinedClickable(
                role = Role.RadioButton,
                onClick = onClick,
                onLongClick = onLongClick,
                onLongClickLabel = if (onLongClick != null) "Apply, rename, share or delete" else null,
            )
            .semantics {
                contentDescription = "$title preset"
                this.selected = selected
            },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            Modifier
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                }
                .border(2.dp, ring, shape)
                .padding(3.dp),
        ) {
            val thumbShape = RoundedCornerShape(corner - 3.dp)
            val thumbModifier = Modifier.width(ThumbWidth - 6.dp).height(ThumbHeight)
            if (vendor != UiPreset.DEFAULT) {
                VendorPresetThumbnail(vendor, artworkUri, thumbModifier.clip(thumbShape))
            } else {
                PlayerStylePreviewSurface(
                    style = style,
                    artworkUri = artworkUri,
                    palette = palette,
                    shape = thumbShape,
                    modifier = thumbModifier,
                ) {
                    PresetSchematic(style, artworkUri)
                }
            }
            if (badge != null) {
                Box(
                    Modifier.align(Alignment.TopStart).padding(6.dp).size(22.dp).clip(CircleShape)
                        .background(MaterialTheme.colorScheme.secondaryContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(badge, contentDescription = "Saved preset", tint = MaterialTheme.colorScheme.onSecondaryContainer, modifier = Modifier.size(14.dp))
                }
            }
            androidx.compose.animation.AnimatedVisibility(
                visible = selected,
                modifier = Modifier.align(Alignment.TopEnd).padding(6.dp),
                enter = scaleIn(motion.spatial()) + fadeIn(motion.effects()),
                exit = scaleOut(motion.fastSpatial()) + fadeOut(motion.fastEffects()),
            ) {
                Box(
                    Modifier.size(22.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Filled.Check,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        }
        Text(
            text = title,
            style = if (selected) MaterialTheme.typography.labelLargeEmphasized else MaterialTheme.typography.labelLarge,
            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun PresetSchematic(style: PlayerStyle, artworkUri: String?) {
    val ink = LocalContentColor.current
    Column(Modifier.fillMaxSize().padding(10.dp)) {
        if (style.coverStyle == PlayerCoverStyle.FULL_BLEED) {
            Spacer(Modifier.weight(1f))
        } else {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                ArtworkImage(
                    model = artworkUri,
                    contentDescription = null,
                    modifier = Modifier.fillMaxWidth().height(ThumbWidth - 26.dp),
                    shape = MaterialTheme.shapes.medium,
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Box(Modifier.width(52.dp).height(6.dp).clip(CircleShape).background(ink))
        Spacer(Modifier.height(4.dp))
        Box(Modifier.width(34.dp).height(4.dp).clip(CircleShape).background(ink.copy(alpha = 0.55f)))
        Spacer(Modifier.height(8.dp))
        Box(Modifier.fillMaxWidth().height(3.dp).clip(CircleShape).background(ink.copy(alpha = 0.25f))) {
            Box(Modifier.fillMaxWidth(0.4f).height(3.dp).background(ink))
        }
        Spacer(Modifier.height(8.dp))
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            SchematicPlay(style)
        }
    }
}

@Composable
private fun SchematicPlay(style: PlayerStyle) {
    val scheme = MaterialTheme.colorScheme
    val glass = style.controlStyle == PlayerControlStyle.GLASS
    val (width, shape) = when (style.playButtonStyle) {
        PlayButtonStyle.PILL -> 52.dp to CircleShape
        PlayButtonStyle.SHAPE -> 26.dp to MaterialTheme.shapes.small
        PlayButtonStyle.CIRCLE -> 26.dp to CircleShape
        PlayButtonStyle.GLYPH -> 26.dp to CircleShape
    }
    val container = when {
        style.playButtonStyle == PlayButtonStyle.GLYPH -> Modifier
        glass -> Modifier.playerGlass(shape)
        style.controlStyle == PlayerControlStyle.PLAIN -> Modifier.clip(shape).background(scheme.onSurface)
        else -> Modifier.clip(shape).background(scheme.primaryContainer)
    }
    val iconTint = when {
        style.playButtonStyle == PlayButtonStyle.GLYPH || glass -> scheme.onSurface
        style.controlStyle == PlayerControlStyle.PLAIN -> scheme.surface
        else -> scheme.onPrimaryContainer
    }
    Box(Modifier.width(width).height(26.dp).then(container), contentAlignment = Alignment.Center) {
        Icon(
            Icons.Filled.Pause,
            contentDescription = null,
            tint = iconTint,
            modifier = Modifier.size(if (style.playButtonStyle == PlayButtonStyle.GLYPH) 24.dp else 16.dp),
        )
    }
}

private val ThumbWidth = 96.dp
private val ThumbHeight = 150.dp

/** The player looks this build offers: the play build leaves out the ones modelled on other apps. */
@Composable
internal fun availablePlayerLooks(): List<PlayerLookPreset> {
    val play = LocalProviders.current.channel == DistributionChannel.PLAY
    return remember(play) { if (play) PlayerLookPreset.entries.filterNot { it.isVendor } else PlayerLookPreset.entries }
}
