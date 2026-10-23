package com.tanos.inami.feature.shell.settings

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.InamiConnectedChoiceGroup
import com.tanos.inami.designsystem.component.scrollTopFade
import com.tanos.inami.designsystem.component.tabularFigures
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.ArtworkPalette
import com.tanos.inami.model.DefaultPlayerLayout
import com.tanos.inami.model.PlayButtonStyle
import com.tanos.inami.model.PlayerLookPreset
import com.tanos.inami.model.PlayerStyle
import com.tanos.inami.model.SavedPlayerLook
import com.tanos.inami.model.PlayerCoverShape
import com.tanos.inami.model.PlayerCoverStyle
import com.tanos.inami.model.PlayerControlStyle
import com.tanos.inami.model.LyricLinePosition
import com.tanos.inami.model.PLAYER_LYRICS_FONT_SCALE_MAX_PERCENT
import com.tanos.inami.model.PLAYER_LYRICS_FONT_SCALE_MIN_PERCENT
import com.tanos.inami.model.PlayerActionPosition
import com.tanos.inami.model.PlayerCustomAction
import com.tanos.inami.model.PlayerTopBarStyle
import com.tanos.inami.model.AnimationSpeed
import com.tanos.inami.model.UiPreset
import kotlin.math.roundToInt

private val GroupOuterCorner = 24.dp
private val GroupInnerCorner = 6.dp
private val GroupGap = 3.dp
private val PresetsClearance = 12.dp
private const val MaxPlayRadiusDp = 36
internal const val DragHandleHint = "The small bar above the player that hints it can be swiped down"

@Composable
internal fun PlayerLookScreen(
    settings: AppSettings,
    songTitle: String,
    songArtist: String,
    artworkUri: String?,
    onOpenProgressStyles: () -> Unit,
    canUndo: Boolean,
    onUndo: () -> Unit,
    onPresetSelected: (PlayerLookPreset) -> Unit,
    customLook: AppSettings?,
    onCustomSelected: (AppSettings) -> Unit,
    onSavedSelected: (SavedPlayerLook) -> Unit,
    onRenameSaved: (String, String) -> Unit,
    onDeleteSaved: (String) -> Unit,
    onStyleChange: ((PlayerStyle) -> PlayerStyle) -> Unit,
    onTopBarStyleChange: (PlayerTopBarStyle) -> Unit,
    onPlayerLayoutChange: (DefaultPlayerLayout) -> Unit,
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
    onOneLineLyricSizeChange: (Int) -> Unit,
    onShowSeparatorChange: (Boolean) -> Unit,
    onDragHandleChange: (Boolean) -> Unit,
    onBackChange: (Boolean) -> Unit,
    onSongPropertiesChange: (Boolean) -> Unit,
    onFluidChange: (Boolean) -> Unit,
    onVendorToggle: (VendorPlayerToggle, Boolean) -> Unit,
    onVendorAnimationSpeedChange: (AnimationSpeed) -> Unit,
    onShrinkCoverChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    palette: ArtworkPalette? = null,
) {
    val vendorPlayer = settings.uiPreset != UiPreset.DEFAULT
    val haptic = LocalHapticController.current
    var selected by rememberSaveable { mutableStateOf(PlayerLookSection.STYLE) }
    var styleDraft by remember { mutableStateOf<PlayerStyle?>(null) }
    var lyricSizeDraft by remember { mutableStateOf<Int?>(null) }
    val previewSettings = settings.copy(
        playerStyle = styleDraft ?: settings.playerStyle,
        playerOneLineLyricsFontScalePercent = lyricSizeDraft ?: settings.playerOneLineLyricsFontScalePercent,
    )
    var sheetStop by rememberSaveable { mutableStateOf(LookSheetStop.OPEN) }
    val panelOpen = sheetStop != LookSheetStop.COLLAPSED
    // Slider drafts drive the preview live; settings are written once the drag ends.
    var cornerDraft by remember { mutableStateOf<Int?>(null) }
    var playingCornerDraft by remember { mutableStateOf<Int?>(null) }
    val previewRadius = if (settings.playerPlayButtonAnimateRadius) {
        playingCornerDraft ?: settings.playerPlayButtonPlayingRadiusDp
    } else {
        cornerDraft ?: settings.playerPlayButtonCornerRadiusDp
    }
    LaunchedEffect(settings.playerStyle) { styleDraft = null }
    LaunchedEffect(settings.playerOneLineLyricsFontScalePercent) { lyricSizeDraft = null }
    LaunchedEffect(settings.playerPlayButtonCornerRadiusDp) { cornerDraft = null }
    LaunchedEffect(settings.playerPlayButtonPlayingRadiusDp) { playingCornerDraft = null }

    fun select(section: PlayerLookSection) {
        if (section == selected && panelOpen) return
        haptic.quickClick()
        selected = section
        if (!panelOpen) {
            sheetStop = LookSheetStop.OPEN
            haptic.sectionOpen()
        }
    }

    fun moveSheet(stop: LookSheetStop) {
        if (stop == sheetStop) return
        if (stop.ordinal > sheetStop.ordinal) haptic.sectionOpen() else haptic.sectionClose()
        sheetStop = stop
    }

    val controls: @Composable ColumnScope.() -> Unit = {
        SectionControls(
            section = selected,
            settings = settings,
            onOpenProgressStyles = onOpenProgressStyles,
            onTopBarStyleChange = onTopBarStyleChange,
            onPlayerLayoutChange = onPlayerLayoutChange,
            onActionPositionChange = onActionPositionChange,
            onMoveAction = onMoveAction,
            onArtworkTapLyricsChange = onArtworkTapLyricsChange,
            onAlwaysLyricsChange = onAlwaysLyricsChange,
            onCenterTrackInfoChange = onCenterTrackInfoChange,
            onPlayCornerDraft = { cornerDraft = it },
            onPlayCornerRadiusChange = onPlayCornerRadiusChange,
            onPlayWideChange = onPlayWideChange,
            onPlayAnimateRadiusChange = onPlayAnimateRadiusChange,
            onPlayPlayingDraft = { playingCornerDraft = it },
            onPlayPlayingRadiusChange = onPlayPlayingRadiusChange,
            onOneLineLyricChange = onOneLineLyricChange,
            onOneLineLyricSizeDraft = { lyricSizeDraft = it },
            onOneLineLyricSizeChange = onOneLineLyricSizeChange,
            onShowSeparatorChange = onShowSeparatorChange,
            onDragHandleChange = onDragHandleChange,
            onBackChange = onBackChange,
            onSongPropertiesChange = onSongPropertiesChange,
            onFluidChange = onFluidChange,
            onStyleDraft = { styleDraft = it },
            onStyleChange = { transform ->
                styleDraft = styleDraft?.let(transform)
                onStyleChange(transform)
            },
        )
    }
    val vendorControls: @Composable ColumnScope.() -> Unit = {
        VendorLookControls(
            settings = settings,
            onOpenProgressStyles = onOpenProgressStyles,
            onToggle = onVendorToggle,
            onAnimationSpeedChange = onVendorAnimationSpeedChange,
            onShrinkCoverChange = onShrinkCoverChange,
            onDragHandleChange = onDragHandleChange,
        )
    }
    val presets: @Composable (PaddingValues) -> Unit = { padding ->
        PlayerLookPresetPicker(
            settings = settings,
            artworkUri = artworkUri,
            palette = palette,
            canUndo = canUndo,
            onPresetSelected = onPresetSelected,
            customLook = customLook,
            onCustomSelected = onCustomSelected,
            onSavedSelected = onSavedSelected,
            onRenameSaved = onRenameSaved,
            onDeleteSaved = onDeleteSaved,
            onUndo = onUndo,
            contentPadding = padding,
        )
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface)
            .padding(contentPadding),
    ) {
        val preview: @Composable (Modifier) -> Unit = { previewModifier ->
            if (vendorPlayer) {
                VendorPlayerPreview(
                    settings = settings,
                    songTitle = songTitle,
                    songArtist = songArtist,
                    artworkUri = artworkUri,
                    modifier = previewModifier,
                )
            } else PlayerLookPreview(
                settings = previewSettings,
                palette = palette,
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
                    presets(PaddingValues())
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
                        LookHeader(vendorPlayer, selected, ::select, Modifier.padding(top = 16.dp))
                        if (vendorPlayer) VendorBody(Modifier.weight(1f, fill = false), vendorControls)
                        else SectionBody(selected, Modifier.weight(1f, fill = false), controls)
                    }
                }
            }
        } else {
            val screenHeight = maxHeight
            var sheetReserve by remember { mutableStateOf(0.dp) }
            var presetsHeight by remember { mutableStateOf(0.dp) }
            val density = LocalDensity.current
            Box(Modifier.fillMaxSize()) {
                Column(Modifier.fillMaxSize().padding(bottom = sheetReserve.coerceAtLeast(0.dp))) {
                    Box(
                        Modifier
                            .onSizeChanged { presetsHeight = with(density) { it.height.toDp() } }
                            .padding(vertical = 8.dp),
                    ) { presets(PaddingValues(horizontal = 16.dp)) }
                    Box(
                        modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                        contentAlignment = Alignment.TopCenter,
                    ) {
                        preview(Modifier.fitToHeight().widthIn(max = 420.dp).fillMaxWidth())
                    }
                }
                Box(Modifier.align(Alignment.BottomCenter)) {
                    PlayerLookControlsSheet(
                        stop = sheetStop,
                        openBodyHeight = screenHeight * 0.44f,
                        availableHeight = screenHeight,
                        openTopClearance = presetsHeight + PresetsClearance,
                        onStopChange = ::moveSheet,
                        onReservedHeightChange = { sheetReserve = it.coerceAtLeast(0.dp) },
                        header = { LookHeader(vendorPlayer, selected.takeIf { panelOpen }, ::select) },
                        body = { bodyModifier ->
                            if (vendorPlayer) VendorBody(bodyModifier, vendorControls)
                            else SectionBody(selected, bodyModifier, controls)
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun LookHeader(
    vendorPlayer: Boolean,
    selected: PlayerLookSection?,
    onSelect: (PlayerLookSection) -> Unit,
    modifier: Modifier = Modifier,
) {
    val motion = InamiMotion.current
    AnimatedContent(
        targetState = vendorPlayer,
        transitionSpec = { fadeIn(motion.effects()) togetherWith fadeOut(motion.fastEffects()) },
        modifier = modifier,
        label = "playerLookHeader",
    ) { vendor ->
        if (vendor) {
            Text(
                "Player options",
                style = MaterialTheme.typography.titleMediumEmphasized,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp),
            )
        } else {
            SectionSelector(selected = selected, onSelect = onSelect)
        }
    }
}

@Composable
private fun VendorBody(modifier: Modifier, content: @Composable ColumnScope.() -> Unit) {
    val scrollState = rememberScrollState()
    Column(
        modifier = modifier
            .fillMaxWidth()
            .scrollTopFade(scrollState)
            .verticalScroll(scrollState)
            .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        content = content,
    )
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
        val scrollState = rememberScrollState()
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .scrollTopFade(scrollState)
                .verticalScroll(scrollState)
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
    onPlayerLayoutChange: (DefaultPlayerLayout) -> Unit,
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
    onOneLineLyricSizeDraft: (Int) -> Unit,
    onOneLineLyricSizeChange: (Int) -> Unit,
    onShowSeparatorChange: (Boolean) -> Unit,
    onDragHandleChange: (Boolean) -> Unit,
    onBackChange: (Boolean) -> Unit,
    onSongPropertiesChange: (Boolean) -> Unit,
    onFluidChange: (Boolean) -> Unit,
    onStyleDraft: (PlayerStyle) -> Unit,
    onStyleChange: ((PlayerStyle) -> PlayerStyle) -> Unit,
) {
    val style = settings.playerStyle
    val actionRow: @Composable (PlayerCustomAction) -> Unit = { action ->
        ActionPlacementRow(action, settings, onActionPositionChange, onMoveAction)
    }
    when (section) {
        PlayerLookSection.STYLE -> StyleSectionControls(style, onStyleDraft, onStyleChange)
        PlayerLookSection.TOP_BAR -> {
            LookGroup {
                if (style.controlStyle == PlayerControlStyle.MATERIAL) {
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
                }
                HeaderControls(style, onStyleDraft, onStyleChange)
                LookSwitch("Drag handle", DragHandleHint, settings.playerShowDragHandle, onDragHandleChange)
                LookSwitch("Back button", null, settings.playerTopShowBack, onBackChange)
                LookSwitch("Song properties", "Overflow button with details and tags", settings.playerTopShowSongProperties, onSongPropertiesChange)
                LookReveal(settings.playerTopShowSongProperties) {
                    OverflowPlacementControls(style, onStyleChange)
                }
            }
            ActionsAt("In the top bar", settings, listOf(PlayerActionPosition.TOP_BAR), actionRow)
        }
        PlayerLookSection.ARTWORK -> LookGroup {
            LookChoice(
                title = "Shape",
                options = PlayerCoverShape.entries,
                selected = style.coverShape,
                label = {
                    when (it) {
                        PlayerCoverShape.ROUNDED -> "Rounded"
                        PlayerCoverShape.SQUARE -> "Square"
                        PlayerCoverShape.CIRCLE -> "Circle"
                    }
                },
                onSelect = { shape -> onStyleChange { it.copy(coverShape = shape) } },
                supporting = if (style.coverStyle == PlayerCoverStyle.FULL_BLEED) {
                    "An edge-to-edge cover always fills the width. Pick Card under Style to shape it."
                } else {
                    null
                },
                disabledReason = "Edge-to-edge covers have no shape".takeIf { style.coverStyle == PlayerCoverStyle.FULL_BLEED },
            )
            if (style.controlStyle == PlayerControlStyle.MATERIAL) {
                LookChoice(
                    title = "In front",
                    options = DefaultPlayerLayout.entries,
                    selected = settings.defaultPlayerLayout,
                    label = { if (it == DefaultPlayerLayout.CLASSIC) "Artwork" else "Lyrics" },
                    onSelect = onPlayerLayoutChange,
                    supporting = when (settings.defaultPlayerLayout) {
                        DefaultPlayerLayout.CLASSIC -> "Artwork leads; lyrics are a tap away"
                        DefaultPlayerLayout.BOTTOM_PREF -> "Lyrics lead with compact controls; artwork shows when a song has none"
                    },
                )
            }
            LookSwitch("Tap cover for lyrics", "Swap the artwork for synced lyrics", settings.playerArtworkTapShowsLyrics, onArtworkTapLyricsChange)
            LookSwitch("Start with lyrics", "Open the player on lyrics instead of artwork", settings.playerAlwaysShowLyrics, onAlwaysLyricsChange)
        }
        PlayerLookSection.TRACK_INFO -> {
            LookGroup {
                TitleControls(style, onStyleChange)
                LookSwitch("Center title and artist", null, settings.playerCenterTrackInfo, onCenterTrackInfoChange)
                LookSwitch("One-line lyric", "Shows the current line while artwork is visible", settings.playerShowOneLineLyric, onOneLineLyricChange)
                LookReveal(settings.playerShowOneLineLyric) {
                    LookChoice(
                        title = "Lyric line position",
                        options = LyricLinePosition.entries,
                        selected = style.lyricLinePosition,
                        label = {
                            when (it) {
                                LyricLinePosition.ABOVE_TITLE -> "Above title"
                                LyricLinePosition.ABOVE_PROGRESS -> "Above progress bar"
                            }
                        },
                        onSelect = { position -> onStyleChange { it.copy(lyricLinePosition = position) } },
                    )
                    LookPercentSlider(
                        title = "Lyric line size",
                        value = settings.playerOneLineLyricsFontScalePercent,
                        range = PLAYER_LYRICS_FONT_SCALE_MIN_PERCENT..PLAYER_LYRICS_FONT_SCALE_MAX_PERCENT,
                        onDraft = onOneLineLyricSizeDraft,
                        onCommit = onOneLineLyricSizeChange,
                    )
                }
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
            ProgressExtrasControls(style, onStyleChange)
        }
        PlayerLookSection.CONTROLS -> {
            LookGroup { TransportStyleControls(style, onStyleChange) }
            if (style.playButtonStyle == PlayButtonStyle.SHAPE) LookGroup {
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
                note = "One action fits each side of play. Placing another there moves the current one to the bottom row.",
            )
        }
        PlayerLookSection.BOTTOM -> {
            LookGroup {
                LookSwitch(
                    "Output device",
                    "Shows where audio plays and opens the system output picker",
                    style.showOutputDevice,
                ) { enabled -> onStyleChange { it.copy(showOutputDevice = enabled) } }
                LookReveal(style.showOutputDevice) {
                    OutputDeviceControls(style, onStyleChange)
                }
            }
            when (style.controlStyle) {
                PlayerControlStyle.PLAIN -> LookGroup {
                    LookSwitch(
                        "Separate bottom buttons",
                        "Buttons stand apart, a little faint, instead of sharing one pill",
                        style.separatedBottomActions,
                    ) { enabled -> onStyleChange { it.copy(separatedBottomActions = enabled) } }
                }
                PlayerControlStyle.GLASS -> LookGroup {
                    LookNote("The Poster layout keeps its bottom buttons together on one glass bar.")
                }
                PlayerControlStyle.MATERIAL -> Unit
            }
            LookGroup {
                PlayerCustomAction.entries.forEach { actionRow(it) }
            }
        }
    }
}

@Composable
private fun ActionsAt(
    title: String,
    settings: AppSettings,
    positions: List<PlayerActionPosition>,
    actionRow: @Composable (PlayerCustomAction) -> Unit,
    note: String? = null,
) {
    val actions = positions.flatMap(settings::actionsAt)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            title,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(horizontal = 4.dp),
        )
        if (note != null) {
            Text(
                note,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
        }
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
internal fun LookGroup(content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(GroupOuterCorner)),
        verticalArrangement = Arrangement.spacedBy(GroupGap),
        content = content,
    )
}

/** [interaction] is applied above the fill so its ripple stays visible. */
@Composable
internal fun LookItem(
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
internal fun LookSwitch(title: String, supporting: String?, checked: Boolean, onCheckedChange: (Boolean) -> Unit) =
    LookSwitch(title, supporting, checked, enabled = true, onCheckedChange = onCheckedChange)

@Composable
internal fun LookSwitch(
    title: String,
    supporting: String?,
    checked: Boolean,
    enabled: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    val haptic = LocalHapticController.current
    LookItem(
        interaction = Modifier.toggleable(value = checked, enabled = enabled, role = Role.Switch) {
            haptic.toggleSwitch()
            onCheckedChange(it)
        },
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Column(Modifier.weight(1f)) {
                Text(
                    title,
                    style = MaterialTheme.typography.bodyLarge,
                    color = if (enabled) Color.Unspecified else MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (supporting != null) {
                    Text(supporting, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Switch(
                checked = checked,
                onCheckedChange = null,
                enabled = enabled,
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
    // The draft outlives the drag until the stored value catches up, so the thumb never jumps back.
    var dragging by remember { mutableStateOf<Float?>(null) }
    LaunchedEffect(value) { dragging = null }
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
    // Transport sides draw one action each; an older setup can still hold two.
    val crowdedOut = position.isTransportSide() && index > 0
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
            Column(Modifier.weight(1f)) {
                Text(action.label(), style = MaterialTheme.typography.bodyLarge)
                if (crowdedOut) {
                    Text(
                        "Not shown: ${siblings.first().label()} already sits here",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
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
