package com.tanos.inami.feature.shell.setup

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Animation
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.MotionPhotosOff
import androidx.compose.material.icons.rounded.SlowMotionVideo
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.SegmentedListDefaults
import com.tanos.inami.designsystem.theme.cardShapes
import com.tanos.inami.feature.player.PreviewSong
import com.tanos.inami.feature.shell.R
import com.tanos.inami.feature.shell.settings.LookGridGap
import com.tanos.inami.feature.shell.settings.LookPickerSheet
import com.tanos.inami.feature.shell.settings.PresetGrid
import com.tanos.inami.feature.shell.settings.PresetTile
import com.tanos.inami.feature.shell.settings.activeLook
import com.tanos.inami.feature.shell.settings.availablePlayerLooks
import com.tanos.inami.feature.shell.settings.rememberPlayerStills
import com.tanos.inami.model.AnimationSpeed
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.NavMode
import com.tanos.inami.model.PlayerLookPreset
import com.tanos.inami.model.toPlayerLook
import com.tanos.inami.provider.DistributionChannel
import com.tanos.inami.provider.ui.LocalProviders

@Composable
internal fun SetupLayoutPage(
    settings: AppSettings,
    viewModel: SetupViewModel,
    modifier: Modifier = Modifier,
) {
    val previewSong by viewModel.previewSong.collectAsStateWithLifecycle()
    SetupPageLayout(
        page = SetupPage.LAYOUT,
        title = stringResource(R.string.setup_pick_your_layout),
        subtitle = stringResource(R.string.setup_how_you_move_around_inami_and_how),
        modifier = modifier,
    ) {
        SetupGroupTitle(stringResource(R.string.setup_navigation))
        Row(horizontalArrangement = Arrangement.spacedBy(SegmentedListDefaults.Gap), modifier = Modifier.height(IntrinsicSize.Min)) {
            PreviewTile(
                corners = OuterCorners.grid(0, 0, 1, 2),
                selected = settings.navMode == NavMode.TOP_AUXIO,
                title = stringResource(R.string.shell_top_tabs),
                description = stringResource(R.string.setup_swipe_between_tabs),
                onClick = { viewModel.setNavMode(NavMode.TOP_AUXIO) },
                modifier = Modifier.weight(1f).fillMaxHeight(),
            ) { NavPreview(bottom = false) }
            PreviewTile(
                corners = OuterCorners.grid(0, 1, 1, 2),
                selected = settings.navMode == NavMode.BOTTOM,
                title = stringResource(R.string.shell_bottom_bar),
                description = stringResource(R.string.setup_standard_album_colours),
                onClick = { viewModel.setNavMode(NavMode.BOTTOM) },
                modifier = Modifier.weight(1f).fillMaxHeight(),
            ) { NavPreview(bottom = true) }
        }
        SetupGroupTitle(stringResource(R.string.setup_how_your_player_looks))
        PlayerLookPresets(settings = settings, song = previewSong, onSelect = viewModel::applyPlayerLook)
        SetupGroupTitle(stringResource(R.string.setup_motion))
        SetupSegmentedColumn {
            SetupSegment(index = 0, count = 1) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    SetupIconBadge(Icons.Rounded.Animation)
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.setup_animations), style = MaterialTheme.typography.titleSmall)
                        Text(
                            when (settings.animationSpeed) {
                                AnimationSpeed.FAST -> stringResource(R.string.setup_springy_and_quick)
                                AnimationSpeed.SLOW -> stringResource(R.string.setup_slower_calmer_movement)
                                AnimationSpeed.NONE -> stringResource(R.string.setup_everything_snaps_into_place)
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                SetupConnectedChoice(
                    options = listOf(AnimationSpeed.FAST, AnimationSpeed.SLOW, AnimationSpeed.NONE),
                    selected = settings.animationSpeed,
                    onSelect = viewModel::setAnimationSpeed,
                    label = { speed ->
                        when (speed) {
                            AnimationSpeed.FAST -> "Lively"
                            AnimationSpeed.SLOW -> "Calm"
                            AnimationSpeed.NONE -> "Off"
                        }
                    },
                    icon = { speed ->
                        when (speed) {
                            AnimationSpeed.FAST -> Icons.Rounded.Bolt
                            AnimationSpeed.SLOW -> Icons.Rounded.SlowMotionVideo
                            AnimationSpeed.NONE -> Icons.Rounded.MotionPhotosOff
                        }
                    },
                )
            }
        }
    }
}

@Composable
private fun PreviewTile(
    selected: Boolean,
    title: String,
    description: String,
    onClick: () -> Unit,
    corners: OuterCorners,
    modifier: Modifier = Modifier,
    preview: @Composable ColumnScope.() -> Unit,
) {
    val motion = InamiMotion.current
    val haptic = LocalHapticController.current
    val colors = MaterialTheme.colorScheme
    val container by animateColorAsState(
        if (selected) colors.primaryContainer else colors.surfaceContainer,
        motion.effects(),
        label = "setupPreviewContainer",
    )
    val content by animateColorAsState(
        if (selected) colors.onPrimaryContainer else colors.onSurface,
        motion.effects(),
        label = "setupPreviewContent",
    )
    val interactionSource = remember { MutableInteractionSource() }
    Surface(
        onClick = {
            haptic.quickClick()
            onClick()
        },
        shape = pressMorphShape(corners, interactionSource),
        color = container,
        contentColor = content,
        interactionSource = interactionSource,
        modifier = modifier
            .semantics {
                this.selected = selected
                role = Role.RadioButton
            },
    ) {
        Column(Modifier.padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Column(
                modifier = Modifier
                    .fillMaxWidth(0.62f)
                    .aspectRatio(0.56f)
                    .clip(cardShapes.large)
                    .background(colors.surface)
                    .padding(6.dp),
                content = preview,
            )
            Spacer(Modifier.height(10.dp))
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(description, style = MaterialTheme.typography.bodySmall, color = content.copy(alpha = 0.78f))
        }
    }
}

@Composable
private fun ColumnScope.NavPreview(bottom: Boolean) {
    val colors = MaterialTheme.colorScheme
    if (!bottom) TabStrip(colors.primary, colors.outlineVariant)
    Column(Modifier.weight(1f).fillMaxWidth().padding(vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
        repeat(4) { index ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Box(Modifier.size(12.dp).clip(cardShapes.extraSmall).background(colors.secondaryContainer))
                Box(
                    Modifier.height(5.dp).fillMaxWidth(if (index % 2 == 0) 0.8f else 0.6f)
                        .clip(CircleShape).background(colors.outlineVariant),
                )
            }
        }
    }
    if (bottom) {
        Row(
            Modifier.fillMaxWidth().height(16.dp).clip(cardShapes.small).background(colors.surfaceContainerHigh),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            repeat(4) { index ->
                Box(
                    Modifier.size(width = if (index == 0) 14.dp else 6.dp, height = 6.dp)
                        .clip(CircleShape)
                        .background(if (index == 0) colors.primary else colors.outlineVariant),
                )
            }
        }
    }
}

@Composable
private fun TabStrip(active: Color, idle: Color) {
    Row(Modifier.fillMaxWidth().padding(bottom = 2.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        repeat(3) { index ->
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.size(width = 14.dp, height = 4.dp).clip(CircleShape).background(if (index == 0) active else idle))
                Spacer(Modifier.height(2.dp))
                Box(Modifier.size(width = 14.dp, height = 2.dp).background(if (index == 0) active else Color.Transparent))
            }
        }
    }
}

@Composable
private fun PlayerLookPresets(settings: AppSettings, song: PreviewSong, onSelect: (PlayerLookPreset) -> Unit) {
    val haptic = LocalHapticController.current
    val active = remember(settings) { settings.activeLook() }
    val looks = availablePlayerLooks(LocalProviders.current.channel == DistributionChannel.PLAY)
    val stills = rememberPlayerStills()
    var all by rememberSaveable { mutableStateOf(false) }
    // Two lines of looks keep the page short; the chosen one always has a place among them.
    val shown = remember(looks, active.preset) {
        val first = looks.take(SetupLooks)
        val chosen = active.preset
        if (chosen == null || chosen in first || chosen !in looks) first else first.dropLast(1) + chosen
    }
    val tile: @Composable (PlayerLookPreset) -> Unit = { preset ->
        PresetTile(
            stills = stills,
            preset = preset,
            settings = settings,
            look = remember(preset, settings) { preset.applyTo(settings).toPlayerLook() },
            song = song,
            selected = preset == active.preset,
            onClick = {
                all = false
                if (preset != active.preset) {
                    haptic.successPulse()
                    onSelect(preset)
                }
            },
        )
    }
    Column(verticalArrangement = Arrangement.spacedBy(LookGridGap)) {
        shown.chunked(SetupLooksPerLine).forEach { line ->
            Row(horizontalArrangement = Arrangement.spacedBy(LookGridGap)) {
                line.forEach { preset -> key(preset) { Box(Modifier.weight(1f)) { tile(preset) } } }
            }
        }
        FilledTonalButton(
            onClick = {
                haptic.sectionOpen()
                all = true
            },
            shapes = ButtonDefaults.shapes(),
            modifier = Modifier.fillMaxWidth(),
        ) { Text(stringResource(R.string.settings_see_all_looks, looks.size)) }
        Text(
            active.preset?.description ?: stringResource(R.string.setup_your_own_look_pick_a_preset_to),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 8.dp),
        )
    }
    if (all) {
        LookPickerSheet(count = looks.size, onDismiss = { all = false }) {
            PresetGrid(Modifier.fillMaxWidth(), PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp)) {
                items(looks, key = { it.name }) { tile(it) }
            }
        }
    }
}

private const val SetupLooks = 6
private const val SetupLooksPerLine = 3
