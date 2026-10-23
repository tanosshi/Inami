package com.tanos.inami.feature.shell.settings

import androidx.compose.animation.animateColorAsState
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
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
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
import com.tanos.inami.model.UiPreset

@Composable
internal fun PlayerLookPresetPicker(
    settings: AppSettings,
    artworkUri: String?,
    palette: ArtworkPalette?,
    canUndo: Boolean,
    onPresetSelected: (PlayerLookPreset) -> Unit,
    customLook: AppSettings?,
    onCustomSelected: (AppSettings) -> Unit,
    onUndo: () -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
) {
    val haptic = LocalHapticController.current
    val active = remember(settings) { PlayerLookPreset.detect(settings) }
    val presetStyles = remember(settings) { PlayerLookPreset.entries.associateWith { it.applyTo(settings).playerStyle } }
    // The current look while it matches no preset, otherwise the last one that didn't.
    val custom = if (active == null) settings else customLook
    val listState = rememberLazyListState()
    LaunchedEffect(Unit) {
        val index = active?.ordinal ?: return@LaunchedEffect
        listState.scrollToItem(index + if (custom != null) 1 else 0)
    }
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(contentPadding),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text("Presets", style = MaterialTheme.typography.titleMediumEmphasized)
                Text(
                    text = active?.description ?: "Your own look. Trying a preset keeps it under Custom.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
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
                        selected = active == null,
                        onClick = {
                            if (active != null) {
                                haptic.successPulse()
                                onCustomSelected(custom)
                            }
                        },
                        modifier = Modifier.animateItem(),
                    )
                }
            }
            items(PlayerLookPreset.entries, key = { it.name }) { preset ->
                PresetCard(
                    title = preset.title,
                    vendor = preset.vendor,
                    style = presetStyles.getValue(preset),
                    artworkUri = artworkUri,
                    palette = palette,
                    selected = preset == active,
                    onClick = {
                        if (preset != active) {
                            haptic.successPulse()
                            onPresetSelected(preset)
                        }
                    },
                    modifier = Modifier.animateItem(),
                )
            }
        }
    }
}

@Composable
private fun PresetCard(
    title: String,
    vendor: UiPreset,
    style: PlayerStyle,
    artworkUri: String?,
    palette: ArtworkPalette?,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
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
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .semantics { contentDescription = "$title preset" },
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
            maxLines = 1,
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
                    shape = RoundedCornerShape(10.dp),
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
        PlayButtonStyle.SHAPE -> 26.dp to RoundedCornerShape(9.dp)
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
