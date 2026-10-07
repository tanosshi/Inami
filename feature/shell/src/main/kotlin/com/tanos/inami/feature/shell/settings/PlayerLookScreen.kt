package com.tanos.inami.feature.shell.settings

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.InamiConnectedChoiceGroup
import com.tanos.inami.designsystem.component.tabularFigures
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.DefaultPlayerLayout
import com.tanos.inami.model.PlayerActionPosition
import com.tanos.inami.model.PlayerCustomAction
import com.tanos.inami.model.PlayerTopBarStyle
import kotlin.math.roundToInt

private val GroupOuterCorner = 24.dp
private val GroupInnerCorner = 6.dp
private val GroupGap = 3.dp
private const val MaxPlayRadiusDp = 36

@Composable
fun PlayerLookScreen(
    settings: AppSettings,
    songTitle: String,
    songArtist: String,
    artworkUri: String?,
    onOpenProgressStyles: () -> Unit,
    canUndo: Boolean,
    onUndo: () -> Unit,
    onLayoutChange: (DefaultPlayerLayout) -> Unit,
    onTopBarStyleChange: (PlayerTopBarStyle) -> Unit,
    onActionPositionChange: (PlayerCustomAction, PlayerActionPosition) -> Unit,
    onMoveAction: (PlayerCustomAction, Int) -> Unit,
    onArtworkTapLyricsChange: (Boolean) -> Unit,
    onAlwaysLyricsChange: (Boolean) -> Unit,
    onCenterTrackInfoChange: (Boolean) -> Unit,
    onPlayCornerRadiusChange: (Int) -> Unit,
    onPlayWideChange: (Boolean) -> Unit,
    onPlayAnimateRadiusChange: (Boolean) -> Unit,
    onPlayPlayingRadiusChange: (Int) -> Unit,
    onOneLineLyricChange: (Boolean) -> Unit,
    onShowSeparatorChange: (Boolean) -> Unit,
    onBackChange: (Boolean) -> Unit,
    onSongPropertiesChange: (Boolean) -> Unit,
    onFallbackChange: (Boolean) -> Unit,
    onFluidChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
) {
    val haptic = LocalHapticController.current
    var selected by rememberSaveable { mutableStateOf(PlayerLookSection.TOP_BAR) }
    var panelOpen by rememberSaveable { mutableStateOf(true) }
    // Slider drafts drive the preview live; settings are written once the drag ends.
    var cornerDraft by remember { mutableStateOf<Int?>(null) }
    var playingCornerDraft by remember { mutableStateOf<Int?>(null) }
    val previewRadius = if (settings.playerPlayButtonAnimateRadius) {
        playingCornerDraft ?: settings.playerPlayButtonPlayingRadiusDp
    } else {
        cornerDraft ?: settings.playerPlayButtonCornerRadiusDp
    }

    fun select(section: PlayerLookSection) {
        if (section == selected && panelOpen) return
        haptic.quickClick()
        selected = section
        if (!panelOpen) {
            panelOpen = true
            haptic.sectionOpen()
        }
    }

    fun togglePanel(open: Boolean) {
        if (open == panelOpen) return
        panelOpen = open
        if (open) haptic.sectionOpen() else haptic.sectionClose()
    }

    val controls: @Composable ColumnScope.() -> Unit = {
        SectionControls(
            section = selected,
            settings = settings,
            onOpenProgressStyles = onOpenProgressStyles,
            onTopBarStyleChange = onTopBarStyleChange,
            onActionPositionChange = onActionPositionChange,
            onMoveAction = onMoveAction,
            onArtworkTapLyricsChange = onArtworkTapLyricsChange,
            onAlwaysLyricsChange = onAlwaysLyricsChange,
            onCenterTrackInfoChange = onCenterTrackInfoChange,
            onPlayCornerDraft = { cornerDraft = it },
            onPlayCornerRadiusChange = { cornerDraft = null; onPlayCornerRadiusChange(it) },
            onPlayWideChange = onPlayWideChange,
            onPlayAnimateRadiusChange = onPlayAnimateRadiusChange,
            onPlayPlayingDraft = { playingCornerDraft = it },
            onPlayPlayingRadiusChange = { playingCornerDraft = null; onPlayPlayingRadiusChange(it) },
            onOneLineLyricChange = onOneLineLyricChange,
            onShowSeparatorChange = onShowSeparatorChange,
            onBackChange = onBackChange,
            onSongPropertiesChange = onSongPropertiesChange,
            onFallbackChange = onFallbackChange,
            onFluidChange = onFluidChange,
        )
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface)
            .padding(contentPadding),
    ) {
        val preview: @Composable (Modifier) -> Unit = { previewModifier ->
            PlayerLookPreview(
                settings = settings,
                songTitle = songTitle,
                songArtist = songArtist,
                artworkUri = artworkUri,
                playButtonRadiusDp = previewRadius,
                selected = selected.takeIf { panelOpen || maxWidth >= 600.dp },
                onSelect = ::select,
                modifier = previewModifier,
            )
        }

        if (maxWidth >= 600.dp) {
            Row(
                modifier = Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(24.dp),
            ) {
                Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    LayoutHeader(settings.defaultPlayerLayout, canUndo, onLayoutChange, onUndo)
                    Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
                        preview(Modifier.fitToHeight().widthIn(max = 420.dp).fillMaxWidth())
                    }
                }
                Surface(
                    modifier = Modifier.width(400.dp).fillMaxHeight(),
                    shape = RoundedCornerShape(28.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                ) {
                    Column {
                        SectionSelector(selected = selected, onSelect = ::select, modifier = Modifier.padding(top = 16.dp))
                        SectionBody(selected, Modifier.weight(1f, fill = false), controls)
                    }
                }
            }
        } else {
            val panelMaxHeight = maxHeight * 0.46f
            Column(Modifier.fillMaxSize()) {
                LayoutHeader(
                    layout = settings.defaultPlayerLayout,
                    canUndo = canUndo,
                    onLayoutChange = onLayoutChange,
                    onUndo = onUndo,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
                Box(
                    modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                    contentAlignment = Alignment.TopCenter,
                ) {
                    preview(Modifier.fitToHeight().widthIn(max = 420.dp).fillMaxWidth())
                }
                ControlsSheet(
                    selected = selected,
                    open = panelOpen,
                    maxBodyHeight = panelMaxHeight,
                    onSelect = ::select,
                    onToggle = ::togglePanel,
                    content = controls,
                )
            }
        }
    }
}

@Composable
private fun LayoutHeader(
    layout: DefaultPlayerLayout,
    canUndo: Boolean,
    onLayoutChange: (DefaultPlayerLayout) -> Unit,
    onUndo: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptic = LocalHapticController.current
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            InamiConnectedChoiceGroup(
                options = DefaultPlayerLayout.entries,
                selected = layout,
                onSelect = {
                    haptic.quickClick()
                    onLayoutChange(it)
                },
                label = { it.label() },
                modifier = Modifier.weight(1f),
            )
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
        Text(
            "Switching layout moves every action to that layout's spots. Tap the preview to fine-tune.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun ControlsSheet(
    selected: PlayerLookSection,
    open: Boolean,
    maxBodyHeight: Dp,
    onSelect: (PlayerLookSection) -> Unit,
    onToggle: (Boolean) -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    val motion = InamiMotion.current
    var dragTotal by remember { mutableStateOf(0f) }
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(Modifier.navigationBarsPadding()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .draggable(
                        state = rememberDraggableState { dragTotal += it },
                        orientation = Orientation.Vertical,
                        onDragStarted = { dragTotal = 0f },
                        onDragStopped = {
                            when {
                                dragTotal > 40f -> onToggle(false)
                                dragTotal < -40f -> onToggle(true)
                            }
                        },
                    )
                    .clickable(onClickLabel = if (open) "Collapse settings" else "Expand settings") { onToggle(!open) }
                    .semantics { stateDescription = if (open) "Expanded" else "Collapsed" },
                contentAlignment = Alignment.Center,
            ) {
                BottomSheetDefaults.DragHandle()
            }
            SectionSelector(selected = selected.takeIf { open }, onSelect = onSelect)
            AnimatedVisibility(
                visible = open,
                enter = expandVertically(motion.spatial()) + fadeIn(motion.effects()),
                exit = shrinkVertically(motion.spatial()) + fadeOut(motion.fastEffects()),
            ) {
                SectionBody(selected, Modifier.heightIn(max = maxBodyHeight), content)
            }
        }
    }
}

@Composable
private fun SectionSelector(
    selected: PlayerLookSection?,
    onSelect: (PlayerLookSection) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        PlayerLookSection.entries.forEach { section ->
            ToggleButton(
                checked = section == selected,
                onCheckedChange = { onSelect(section) },
                shapes = ToggleButtonDefaults.shapes(),
                contentPadding = PaddingValues(horizontal = 14.dp),
            ) {
                Icon(section.icon, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.size(8.dp))
                Text(section.title)
            }
        }
    }
}

@Composable
private fun SectionBody(
    section: PlayerLookSection,
    modifier: Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val motion = InamiMotion.current
    AnimatedContent(
        targetState = section,
        transitionSpec = { fadeIn(motion.effects()) togetherWith fadeOut(motion.fastEffects()) },
        modifier = modifier,
        label = "playerLookSection",
    ) { shown ->
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                shown.hint,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
            content()
        }
    }
}

@Composable
private fun SectionControls(
    section: PlayerLookSection,
    settings: AppSettings,
    onOpenProgressStyles: () -> Unit,
    onTopBarStyleChange: (PlayerTopBarStyle) -> Unit,
    onActionPositionChange: (PlayerCustomAction, PlayerActionPosition) -> Unit,
    onMoveAction: (PlayerCustomAction, Int) -> Unit,
    onArtworkTapLyricsChange: (Boolean) -> Unit,
    onAlwaysLyricsChange: (Boolean) -> Unit,
    onCenterTrackInfoChange: (Boolean) -> Unit,
    onPlayCornerDraft: (Int) -> Unit,
    onPlayCornerRadiusChange: (Int) -> Unit,
    onPlayWideChange: (Boolean) -> Unit,
    onPlayAnimateRadiusChange: (Boolean) -> Unit,
    onPlayPlayingDraft: (Int) -> Unit,
    onPlayPlayingRadiusChange: (Int) -> Unit,
    onOneLineLyricChange: (Boolean) -> Unit,
    onShowSeparatorChange: (Boolean) -> Unit,
    onBackChange: (Boolean) -> Unit,
    onSongPropertiesChange: (Boolean) -> Unit,
    onFallbackChange: (Boolean) -> Unit,
    onFluidChange: (Boolean) -> Unit,
) {
    val actionRow: @Composable (PlayerCustomAction) -> Unit = { action ->
        ActionPlacementRow(action, settings, onActionPositionChange, onMoveAction)
    }
    when (section) {
        PlayerLookSection.TOP_BAR -> {
            LookGroup {
                LookItem {
                    Text("Top actions", style = MaterialTheme.typography.titleSmall)
                    InamiConnectedChoiceGroup(
                        options = listOf(PlayerTopBarStyle.ACTIONS, PlayerTopBarStyle.COLLAPSIBLE),
                        selected = if (settings.playerTopBarStyle == PlayerTopBarStyle.COLLAPSIBLE) {
                            PlayerTopBarStyle.COLLAPSIBLE
                        } else {
                            PlayerTopBarStyle.ACTIONS
                        },
                        onSelect = onTopBarStyleChange,
                        label = { if (it == PlayerTopBarStyle.COLLAPSIBLE) "Collapsible" else "Icons" },
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
                LookSwitch("Back button", null, settings.playerTopShowBack, onBackChange)
                LookSwitch("Song properties", "Overflow button with details and tags", settings.playerTopShowSongProperties, onSongPropertiesChange)
            }
            ActionsAt("In the top bar", settings, listOf(PlayerActionPosition.TOP_BAR), actionRow)
        }
        PlayerLookSection.ARTWORK -> LookGroup {
            LookSwitch("Tap cover for lyrics", "Swap the artwork for synced lyrics", settings.playerArtworkTapShowsLyrics, onArtworkTapLyricsChange)
            LookSwitch("Start with lyrics", "Open the player on lyrics instead of artwork", settings.playerAlwaysShowLyrics, onAlwaysLyricsChange)
            LookSwitch("Artwork when lyrics are missing", "Lyrics-first layout falls back to the cover", settings.playerBottomPrefAutoArtworkFallback, onFallbackChange)
        }
        PlayerLookSection.TRACK_INFO -> {
            LookGroup {
                LookSwitch("Center title and artist", null, settings.playerCenterTrackInfo, onCenterTrackInfoChange)
                LookSwitch("One-line lyric above title", "Shows the current line while artwork is visible", settings.playerShowOneLineLyric, onOneLineLyricChange)
                LookSwitch("Section separator", "Divider under the track details", settings.playerShowSectionSeparator, onShowSeparatorChange)
            }
            ActionsAt(
                "Beside the title",
                settings,
                listOf(PlayerActionPosition.TRACK_INFO_START, PlayerActionPosition.TRACK_INFO),
                actionRow,
            )
        }
        PlayerLookSection.PROGRESS -> LookGroup {
            LookItem(interaction = Modifier.clickable(onClick = onOpenProgressStyles)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Style", style = MaterialTheme.typography.titleSmall)
                        Text(
                            settings.progressBarStyle.displayName(),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    FilledTonalButton(onClick = onOpenProgressStyles, shapes = ButtonDefaults.shapes()) {
                        Text("Browse")
                        Spacer(Modifier.size(6.dp))
                        Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null, modifier = Modifier.size(18.dp))
                    }
                }
            }
            LookSwitch("Fluid movement", "Glide between positions instead of stepping", settings.fluidProgressEnabled, onFluidChange)
        }
        PlayerLookSection.CONTROLS -> {
            LookGroup {
                RadiusSlider(
                    title = if (settings.playerPlayButtonAnimateRadius) "Paused corner radius" else "Play button corner radius",
                    value = settings.playerPlayButtonCornerRadiusDp,
                    onDraft = onPlayCornerDraft,
                    onCommit = onPlayCornerRadiusChange,
                )
                LookSwitch("Wide play button", null, settings.playerPlayButtonWide, onPlayWideChange)
                LookSwitch("Morph while playing", "Animate to a second radius during playback", settings.playerPlayButtonAnimateRadius, onPlayAnimateRadiusChange)
                if (settings.playerPlayButtonAnimateRadius) {
                    RadiusSlider(
                        title = "Playing corner radius",
                        value = settings.playerPlayButtonPlayingRadiusDp,
                        onDraft = onPlayPlayingDraft,
                        onCommit = onPlayPlayingRadiusChange,
                    )
                }
            }
            ActionsAt(
                "Beside play",
                settings,
                listOf(PlayerActionPosition.TRANSPORT_START, PlayerActionPosition.TRANSPORT_END),
                actionRow,
            )
        }
        PlayerLookSection.BOTTOM -> LookGroup {
            PlayerCustomAction.entries.forEach { actionRow(it) }
        }
    }
}

@Composable
private fun ActionsAt(
    title: String,
    settings: AppSettings,
    positions: List<PlayerActionPosition>,
    actionRow: @Composable (PlayerCustomAction) -> Unit,
) {
    val actions = positions.flatMap(settings::actionsAt)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            title,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(horizontal = 4.dp),
        )
        if (actions.isEmpty()) {
            LookGroup {
                LookItem {
                    Text(
                        "Nothing here yet. Move an action here from Actions.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        } else {
            LookGroup { actions.forEach { actionRow(it) } }
        }
    }
}

/** Connected list group: the outer clip rounds the ends, items keep small inner corners between gaps. */
@Composable
private fun LookGroup(content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(GroupOuterCorner)),
        verticalArrangement = Arrangement.spacedBy(GroupGap),
        content = content,
    )
}

/** [interaction] is applied above the fill so its ripple stays visible. */
@Composable
private fun LookItem(
    interaction: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(GroupInnerCorner))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .then(interaction)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        content = content,
    )
}

@Composable
private fun LookSwitch(title: String, supporting: String?, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    val haptic = LocalHapticController.current
    LookItem(
        interaction = Modifier.toggleable(value = checked, role = Role.Switch) {
            haptic.toggleSwitch()
            onCheckedChange(it)
        },
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.bodyLarge)
                if (supporting != null) {
                    Text(supporting, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Switch(
                checked = checked,
                onCheckedChange = null,
                thumbContent = if (checked) {
                    { Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(SwitchDefaults.IconSize)) }
                } else {
                    null
                },
            )
        }
    }
}

@Composable
private fun RadiusSlider(title: String, value: Int, onDraft: (Int) -> Unit, onCommit: (Int) -> Unit) {
    var dragging by remember { mutableStateOf<Float?>(null) }
    val shown = dragging?.roundToInt() ?: value
    LookItem {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            Text(
                "$shown dp",
                style = MaterialTheme.typography.labelLarge.tabularFigures(),
                color = MaterialTheme.colorScheme.primary,
            )
        }
        Slider(
            value = dragging ?: value.toFloat(),
            onValueChange = {
                dragging = it
                onDraft(it.roundToInt())
            },
            onValueChangeFinished = {
                dragging?.let { onCommit(it.roundToInt()) }
                dragging = null
            },
            valueRange = 0f..MaxPlayRadiusDp.toFloat(),
            steps = MaxPlayRadiusDp - 1,
            modifier = Modifier.semantics { contentDescription = title },
        )
    }
}

@Composable
private fun ActionPlacementRow(
    action: PlayerCustomAction,
    settings: AppSettings,
    onPositionChange: (PlayerCustomAction, PlayerActionPosition) -> Unit,
    onMoveAction: (PlayerCustomAction, Int) -> Unit,
) {
    val haptic = LocalHapticController.current
    val position = settings.effectivePositionOf(action)
    val siblings = settings.actionsAt(position)
    val index = siblings.indexOf(action)
    val canReorder = position.supportsOrdering() && siblings.size > 1
    var menuOpen by remember { mutableStateOf(false) }
    LookItem(interaction = Modifier.clickable(onClickLabel = "Change placement") { menuOpen = true }) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Icon(
                action.icon(),
                contentDescription = null,
                tint = if (position == PlayerActionPosition.HIDDEN) {
                    MaterialTheme.colorScheme.outline
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
            Text(action.label(), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            Box {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        position.label(),
                        style = MaterialTheme.typography.labelLarge,
                        color = if (position == PlayerActionPosition.HIDDEN) {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        } else {
                            MaterialTheme.colorScheme.primary
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Icon(Icons.Filled.ArrowDropDown, contentDescription = null)
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    if (canReorder) {
                        DropdownMenuItem(
                            text = { Text("Move earlier") },
                            leadingIcon = { Icon(Icons.Filled.ArrowUpward, null) },
                            enabled = index > 0,
                            onClick = {
                                menuOpen = false
                                haptic.quickClick()
                                onMoveAction(action, -1)
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("Move later") },
                            leadingIcon = { Icon(Icons.Filled.ArrowDownward, null) },
                            enabled = index in 0 until siblings.lastIndex,
                            onClick = {
                                menuOpen = false
                                haptic.quickClick()
                                onMoveAction(action, 1)
                            },
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    }
                    PlayerActionPosition.entries.forEach { option ->
                        DropdownMenuItem(
                            text = { Text(option.label()) },
                            leadingIcon = {
                                when {
                                    option == position -> Icon(Icons.Filled.Check, null)
                                    option == PlayerActionPosition.HIDDEN -> Icon(Icons.Filled.VisibilityOff, null)
                                    else -> Spacer(Modifier.size(24.dp))
                                }
                            },
                            onClick = {
                                menuOpen = false
                                if (option != position) {
                                    haptic.quickClick()
                                    onPositionChange(action, option)
                                }
                            },
                        )
                    }
                }
            }
        }
    }
}

private fun DefaultPlayerLayout.label(): String = when (this) {
    DefaultPlayerLayout.CLASSIC -> "Artwork first"
    DefaultPlayerLayout.BOTTOM_PREF -> "Lyrics first"
}
