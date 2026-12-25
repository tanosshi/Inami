package com.tanos.inami.feature.shell.settings.look

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.InamiTooltip
import com.tanos.inami.designsystem.component.InamiTopBar
import com.tanos.inami.designsystem.component.Slider
import com.tanos.inami.designsystem.component.tabularFigures
import com.tanos.inami.designsystem.rememberSliderDetentHaptics
import com.tanos.inami.designsystem.theme.cardShape
import com.tanos.inami.designsystem.theme.standardCorner
import com.tanos.inami.feature.shell.R
import com.tanos.inami.feature.shell.settings.SettingsGroupedColumn
import com.tanos.inami.feature.shell.settings.SettingsNavigationRow
import com.tanos.inami.feature.shell.settings.SettingsSubheader
import com.tanos.inami.model.CornerArea
import com.tanos.inami.model.CornerPart
import com.tanos.inami.model.CornerSettings
import com.tanos.inami.model.CornerStyle
import com.tanos.inami.model.Song
import kotlin.math.roundToInt

/** Every corner of the app on one page: all of them at once, or part by part, on a picture made of the real components. */
@Composable
fun CornerEditorScreen(
    onNavigateUp: () -> Unit,
    onOpenPlayerLook: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: CornerEditorViewModel = hiltViewModel(),
) {
    val saved by viewModel.corners.collectAsStateWithLifecycle()
    val songs by viewModel.songs.collectAsStateWithLifecycle()
    val canUndo by viewModel.canUndo.collectAsStateWithLifecycle()
    CornerEditorContent(
        saved = saved,
        songs = songs,
        canUndo = canUndo,
        onChange = viewModel::update,
        onUndo = viewModel::undo,
        onNavigateUp = onNavigateUp,
        onOpenPlayerLook = onOpenPlayerLook,
        modifier = modifier,
    )
}

@Composable
internal fun CornerEditorContent(
    saved: CornerSettings?,
    songs: List<Song>,
    canUndo: Boolean,
    onChange: ((CornerSettings) -> CornerSettings) -> Unit,
    onUndo: () -> Unit,
    onNavigateUp: () -> Unit,
    onOpenPlayerLook: () -> Unit,
    modifier: Modifier = Modifier,
    startArea: CornerArea? = null,
) {
    val haptic = LocalHapticController.current
    Scaffold(
        modifier = modifier,
        topBar = {
            InamiTopBar(
                title = stringResource(R.string.settings_corner_radius),
                onNavigateUp = onNavigateUp,
                actions = {
                    InamiTooltip(stringResource(R.string.settings_undo_last_change)) {
                        IconButton(onClick = { haptic.quickClick(); onUndo() }, enabled = canUndo, shapes = IconButtonDefaults.shapes()) {
                            Icon(Icons.AutoMirrored.Rounded.Undo, contentDescription = stringResource(R.string.settings_undo_last_change))
                        }
                    }
                    InamiTooltip(stringResource(R.string.corners_reset)) {
                        IconButton(
                            onClick = { haptic.quickClick(); onChange { CornerSettings() } },
                            enabled = saved?.isStandard == false,
                            shapes = IconButtonDefaults.shapes(),
                        ) {
                            Icon(Icons.Rounded.RestartAlt, contentDescription = stringResource(R.string.corners_reset))
                        }
                    }
                },
            )
        },
    ) { padding ->
        val stored = saved ?: return@Scaffold
        var area by rememberSaveable { mutableStateOf(startArea) }
        var window by rememberSaveable { mutableStateOf(CornerPart.DIALOG) }
        // Only the preview follows a moving slider; the app itself changes once the finger lets go.
        var draft by remember { mutableStateOf<CornerSettings?>(null) }
        var dragging by remember { mutableStateOf(false) }
        LaunchedEffect(stored) { if (!dragging) draft = null }
        val shown = draft ?: stored
        val edit = CornerEdit(
            onDrag = { next -> dragging = true; draft = next },
            onRelease = {
                dragging = false
                draft?.let { next -> if (next == stored) draft = null else onChange { next } }
            },
            onChoose = { next -> draft = next; if (next == stored) draft = null else onChange { next } },
            onTouch = { part -> if (part.area == CornerArea.WINDOWS) window = part },
        )
        val scene = CornerScene(area, if (area == CornerArea.WINDOWS) window else CornerPart.DIALOG)
        val controls = @Composable { controlsModifier: Modifier ->
            Column(controlsModifier) {
                AreaTabs(area) { area = it }
                AnimatedContent(
                    targetState = area,
                    transitionSpec = InamiMotion.current.crossfade(),
                    label = "cornerArea",
                    modifier = Modifier.weight(1f),
                ) { current ->
                    Column(
                        Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 16.dp, vertical = 16.dp)
                            .navigationBarsPadding(),
                    ) {
                        SettingsGroupedColumn {
                            if (current == null) {
                                EverythingControls(shown, edit, onOpenPlayerLook)
                            } else {
                                CornerPart.of(current).forEach { part -> key(part) { CornerPartRow(part, shown, edit) } }
                            }
                        }
                    }
                }
            }
        }

        BoxWithConstraints(Modifier.fillMaxSize().padding(padding)) {
            val sideBySide = maxWidth >= SideBySideFrom && (maxWidth > maxHeight || maxWidth >= WideFrom)
            if (sideBySide) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CornerStage(
                        shown, scene, songs, dragging,
                        Modifier.weight(1f).fillMaxSize().padding(start = 16.dp, bottom = 16.dp).navigationBarsPadding(),
                    )
                    controls(Modifier.weight(1f).fillMaxSize())
                }
            } else {
                val tallest = maxHeight * 0.45f
                val textScale = LocalDensity.current.fontScale.coerceIn(1f, 1.5f)
                Column {
                    CornerStage(
                        shown, scene, songs, dragging,
                        Modifier.fillMaxWidth().padding(horizontal = 16.dp).height(minOf(StageHeight * textScale, tallest)),
                    )
                    controls(Modifier.weight(1f).padding(top = 8.dp))
                }
            }
        }
    }
}

/** What the controls do: [onDrag] while a finger is on a slider, [onRelease] when it lets go, [onChoose] for one tap. */
private class CornerEdit(
    val onDrag: (CornerSettings) -> Unit,
    val onRelease: () -> Unit,
    val onChoose: (CornerSettings) -> Unit,
    val onTouch: (CornerPart) -> Unit,
)

@Composable
private fun AreaTabs(selected: CornerArea?, onSelect: (CornerArea?) -> Unit) {
    val haptic = LocalHapticController.current
    val pages: List<CornerArea?> = remember { listOf(null) + CornerArea.entries }
    PrimaryScrollableTabRow(selectedTabIndex = pages.indexOf(selected), edgePadding = 16.dp) {
        pages.forEach { page ->
            Tab(
                selected = page == selected,
                onClick = { if (page != selected) { haptic.pillTabSwitch(); onSelect(page) } },
                unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                text = { Text(page?.label ?: stringResource(R.string.corners_everything)) },
            )
        }
    }
}

@Composable
private fun EverythingControls(shown: CornerSettings, edit: CornerEdit, onOpenPlayerLook: () -> Unit) {
    val haptic = LocalHapticController.current
    StyleChoice(shown.style) { style -> edit.onChoose(shown.copy(general = style.general)) }
    RadiusRow(
        title = stringResource(R.string.corners_every_corner),
        subtitle = stringResource(R.string.corners_every_corner_note),
        value = shown.general ?: CornerSettings.STANDARD,
        valueLabel = shown.general?.takeIf { shown.style == null }?.let { stringResource(R.string.corners_dp, it) } ?: (shown.style ?: CornerStyle.STANDARD).label,
        largest = CornerSettings.LARGEST,
        onDrag = { radius -> edit.onDrag(shown.copy(general = radius.takeIf { it != CornerSettings.STANDARD })) },
        onRelease = edit.onRelease,
    )
    val motion = InamiMotion.current
    AnimatedVisibility(
        visible = shown.own.isNotEmpty(),
        enter = fadeIn(motion.effects()) + expandVertically(motion.spatial(), expandFrom = Alignment.Top),
        exit = fadeOut(motion.effects()) + shrinkVertically(motion.spatial(), shrinkTowards = Alignment.Top),
    ) {
        // The last count stays while the row folds away.
        val count = remember { mutableStateOf(shown.own.size) }.also { if (shown.own.isNotEmpty()) it.value = shown.own.size }.value
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                pluralStringResource(R.plurals.corners_own_parts, count, count),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            TextButton(
                onClick = { haptic.quickClick(); edit.onChoose(shown.copy(own = emptyMap())) },
                shapes = ButtonDefaults.shapes(),
            ) { Text(stringResource(R.string.corners_let_them_follow)) }
        }
    }
    SettingsSubheader(stringResource(R.string.corners_elsewhere))
    SettingsNavigationRow(
        icon = Icons.Rounded.MusicNote,
        title = stringResource(R.string.corners_full_player),
        subtitle = stringResource(R.string.corners_full_player_note),
        onClick = onOpenPlayerLook,
    )
}

@Composable
private fun StyleChoice(selected: CornerStyle?, onSelect: (CornerStyle) -> Unit) {
    val large = LocalDensity.current.fontScale > 1.3f
    FlowRow(
        modifier = Modifier.fillMaxWidth().selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
        maxItemsInEachRow = if (large) 2 else CornerStyle.entries.size,
    ) {
        CornerStyle.entries.forEach { style -> StyleTile(style, style == selected, Modifier.weight(1f)) { onSelect(style) } }
    }
}

/** A corner drawn as round as the choice makes the app. */
@Composable
private fun StyleTile(style: CornerStyle, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val haptic = LocalHapticController.current
    val motion = InamiMotion.current
    val colors = MaterialTheme.colorScheme
    val container by animateColorAsState(if (selected) colors.secondaryContainer else colors.surfaceContainerHighest, motion.effects(), label = "cornerStyle")
    val mark by animateColorAsState(if (selected) colors.primary else colors.onSurfaceVariant, motion.effects(), label = "cornerStyleMark")
    val sample = StyleSample * ((style.general ?: CornerSettings.STANDARD) / CornerSettings.LARGEST.toFloat())
    Column(
        modifier
            .clip(cardShape(16.dp))
            .background(container)
            .selectable(selected = selected, role = Role.RadioButton) {
                if (!selected) { haptic.pillTabSwitch(); onClick() }
            }
            .heightIn(min = 88.dp)
            .padding(horizontal = 2.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
    ) {
        Box(Modifier.size(StyleSample).background(mark, RoundedCornerShape(topStart = sample)))
        Text(
            style.label,
            style = if (selected) MaterialTheme.typography.labelMediumEmphasized else MaterialTheme.typography.labelMedium,
            color = if (selected) colors.onSecondaryContainer else colors.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun CornerPartRow(part: CornerPart, shown: CornerSettings, edit: CornerEdit) {
    val haptic = LocalHapticController.current
    val radius = shown.radius(part) ?: standardCorner(part).value.roundToInt()
    val own = part in shown.own
    RadiusRow(
        title = part.label,
        subtitle = stringResource(if (own) R.string.corners_own else R.string.corners_follows),
        value = radius,
        valueLabel = when {
            radius == 0 -> stringResource(R.string.corners_square)
            part.pill && radius >= part.largest -> stringResource(R.string.corners_fully_round)
            else -> stringResource(R.string.corners_dp, radius)
        },
        largest = part.largest,
        onDrag = { next -> edit.onTouch(part); edit.onDrag(shown.with(part, next)) },
        onRelease = edit.onRelease,
        action = {
            val label = stringResource(R.string.corners_follow_again, part.label)
            InamiTooltip(label) {
                IconButton(
                    onClick = { haptic.quickClick(); edit.onTouch(part); edit.onChoose(shown.with(part, null)) },
                    enabled = own,
                    shapes = IconButtonDefaults.shapes(),
                ) { Icon(Icons.Rounded.RestartAlt, contentDescription = label) }
            }
        },
    )
}

@Composable
private fun RadiusRow(
    title: String,
    subtitle: String,
    value: Int,
    valueLabel: String,
    largest: Int,
    onDrag: (Int) -> Unit,
    onRelease: () -> Unit,
    action: (@Composable () -> Unit)? = null,
) {
    val range = 0f..largest.toFloat()
    val ticks = rememberSliderDetentHaptics(range, detents = largest / 2)
    // The finger moves between whole values, so the handle keeps the exact place while it is held.
    var held by remember { mutableStateOf<Float?>(null) }
    Column(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text(
                valueLabel,
                style = MaterialTheme.typography.labelLargeEmphasized.tabularFigures(),
                color = MaterialTheme.colorScheme.primary,
            )
            action?.invoke()
        }
        Slider(
            value = held ?: value.toFloat().coerceIn(range),
            onValueChange = { raw ->
                ticks(raw)
                val next = raw.roundToInt()
                if (next != (held?.roundToInt() ?: value)) onDrag(next)
                held = raw
            },
            onValueChangeFinished = { held = null; onRelease() },
            valueRange = range,
            modifier = Modifier.semantics { contentDescription = title; stateDescription = valueLabel },
        )
    }
}

private val StageHeight = 256.dp
private val SideBySideFrom = 600.dp
private val WideFrom = 840.dp
private val StyleSample = 32.dp
