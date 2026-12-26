package com.tanos.inami.feature.shell.settings

import android.os.Build
import android.os.SystemClock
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Animation
import androidx.compose.material.icons.filled.BlurOn
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.VerticalAlignCenter
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.scrollTopFade
import com.tanos.inami.designsystem.theme.cardShapes
import com.tanos.inami.designsystem.theme.toggleButtonShapesFor
import com.tanos.inami.feature.lyrics.EmbeddedLyricsContent
import com.tanos.inami.feature.lyrics.LyricWordStylePreview
import com.tanos.inami.feature.lyrics.LyricsPlaybackClock
import com.tanos.inami.feature.lyrics.LyricsUiState
import com.tanos.inami.feature.shell.R
import com.tanos.inami.model.LYRICS_BLUR_REACH_MAX_LINES
import com.tanos.inami.model.LYRICS_BLUR_REACH_MIN_LINES
import com.tanos.inami.model.LYRICS_BLUR_STRENGTH_MIN_PERCENT
import com.tanos.inami.model.LYRICS_INACTIVE_OPACITY_MAX_PERCENT
import com.tanos.inami.model.LYRICS_INACTIVE_OPACITY_MIN_PERCENT
import com.tanos.inami.model.LYRICS_LEFT_SHIFT_MAX_DP
import com.tanos.inami.model.LyricLine
import com.tanos.inami.model.Lyrics
import com.tanos.inami.model.LyricsAlignment
import com.tanos.inami.model.LyricsAnchor
import com.tanos.inami.model.LyricsAnimation
import com.tanos.inami.model.LyricsBackground
import com.tanos.inami.model.LyricsLook
import com.tanos.inami.model.LyricsSpacing
import com.tanos.inami.model.LyricsStyle
import com.tanos.inami.model.LyricsTextColor
import com.tanos.inami.model.LyricsWeight
import com.tanos.inami.model.LyricsWordStyle
import com.tanos.inami.model.PLAYER_LYRICS_FONT_SCALE_MAX_PERCENT
import com.tanos.inami.model.PLAYER_LYRICS_FONT_SCALE_MIN_PERCENT
import com.tanos.inami.model.PlaybackPositionState
import com.tanos.inami.model.WordTiming
import com.tanos.inami.model.playerLyricsFontScale
import kotlinx.coroutines.delay

private data class LyricsLookSnapshot(val look: LyricsLook, val style: LyricsStyle, val fontScalePercent: Int)

@Composable
fun LyricsAppearanceRoute(
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    var undoSnapshot by remember { mutableStateOf<LyricsLookSnapshot?>(null) }
    fun rememberUndo() {
        undoSnapshot = LyricsLookSnapshot(settings.lyricsLook, settings.lyricsStyle, settings.playerLyricsFontScalePercent)
    }
    LyricsAppearanceScreen(
        look = settings.lyricsLook,
        style = settings.lyricsStyle,
        fontScalePercent = settings.playerLyricsFontScalePercent,
        canUndo = undoSnapshot != null,
        onUndo = {
            undoSnapshot?.let { snapshot ->
                viewModel.setLyricsLook(snapshot.look)
                viewModel.updateLyricsStyle { snapshot.style }
                viewModel.setPlayerLyricsFontScalePercent(snapshot.fontScalePercent)
            }
            undoSnapshot = null
        },
        onLookChange = { rememberUndo(); viewModel.setLyricsLook(it) },
        onStyleChange = { transform -> rememberUndo(); viewModel.updateLyricsStyle(transform) },
        onFontScaleChange = { rememberUndo(); viewModel.setPlayerLyricsFontScalePercent(it) },
        modifier = modifier,
        contentPadding = contentPadding,
    )
}

private enum class LyricsLookSection(val title: String, val hint: String, val icon: ImageVector) {
    TEXT("Text", "Size, weight and alignment of every line", Icons.Filled.TextFields),
    COLOR("Colour", "Text colour, faded lines and the background behind them", Icons.Filled.Palette),
    LAYOUT("Layout", "Where the current line rests and the room between lines", Icons.Filled.VerticalAlignCenter),
    MOTION("Motion", "How lines move and how the current line stands out", Icons.Filled.Animation),
    BLUR("Blur", "Soften lines that have passed or are still to come", Icons.Filled.BlurOn),
}

@Composable
internal fun LyricsAppearanceScreen(
    look: LyricsLook,
    style: LyricsStyle,
    fontScalePercent: Int,
    canUndo: Boolean,
    onUndo: () -> Unit,
    onLookChange: (LyricsLook) -> Unit,
    onStyleChange: ((LyricsStyle) -> LyricsStyle) -> Unit,
    onFontScaleChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
) {
    val haptic = LocalHapticController.current
    var selected by rememberSaveable { mutableStateOf(LyricsLookSection.TEXT) }
    var sheetStop by rememberSaveable { mutableStateOf(LookSheetStop.HALF) }
    val panelOpen = sheetStop != LookSheetStop.PEEK
    var styleDraft by remember { mutableStateOf<LyricsStyle?>(null) }
    var fontDraft by remember { mutableStateOf<Int?>(null) }
    LaunchedEffect(style) { styleDraft = null }
    LaunchedEffect(fontScalePercent) { fontDraft = null }
    val previewStyle = styleDraft ?: style
    val previewFont = fontDraft ?: fontScalePercent

    fun select(section: LyricsLookSection) {
        if (section == selected && panelOpen) return
        haptic.quickClick()
        selected = section
        if (!panelOpen) {
            sheetStop = LookSheetStop.HALF
            haptic.sectionOpen()
        }
    }

    fun moveSheet(stop: LookSheetStop) {
        if (stop == sheetStop) return
        if (stop.ordinal > sheetStop.ordinal) haptic.sectionOpen() else haptic.sectionClose()
        sheetStop = stop
    }

    val controls: @Composable ColumnScope.() -> Unit = {
        LyricsSectionControls(
            section = selected,
            look = look,
            style = previewStyle,
            fontScalePercent = previewFont,
            onStyleDraft = { transform -> styleDraft = transform(styleDraft ?: style) },
            onStyleChange = { transform ->
                styleDraft = styleDraft?.let(transform)
                onStyleChange(transform)
            },
            onFontDraft = { fontDraft = it },
            onFontScaleChange = onFontScaleChange,
        )
    }
    val presets: @Composable (PaddingValues) -> Unit = { padding ->
        LyricsPresetPicker(
            selected = look,
            canUndo = canUndo,
            canReset = style != LyricsStyle(),
            onSelect = onLookChange,
            onUndo = onUndo,
            onReset = { onStyleChange { LyricsStyle() } },
            contentPadding = padding,
        )
    }
    val preview: @Composable (Modifier) -> Unit = { previewModifier ->
        LyricsLivePreview(
            look = look,
            style = previewStyle,
            fontScale = playerLyricsFontScale(previewFont),
            modifier = previewModifier.clip(cardShapes.extraLarge),
        )
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface)
            .padding(contentPadding),
    ) {
        if (maxWidth >= 600.dp) {
            Row(
                modifier = Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(24.dp),
            ) {
                Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    presets(PaddingValues())
                    Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
                        preview(Modifier.widthIn(max = 480.dp).fillMaxSize())
                    }
                }
                Surface(
                    modifier = Modifier.width(400.dp).fillMaxHeight(),
                    shape = cardShapes.extraLarge,
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                ) {
                    Column {
                        LyricsSectionSelector(selected, ::select, Modifier.padding(top = 16.dp))
                        LyricsSectionBody(selected, Modifier.weight(1f, fill = false), controls)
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
                        preview(Modifier.widthIn(max = 480.dp).fillMaxSize())
                    }
                }
                Box(Modifier.align(Alignment.BottomCenter)) {
                    PlayerLookControlsSheet(
                        stop = sheetStop,
                        halfHeight = (screenHeight * 0.42f).coerceIn(260.dp, 400.dp),
                        fullHeight = screenHeight,
                        onStopChange = ::moveSheet,
                        onReservedHeightChange = { sheetReserve = it.coerceAtLeast(0.dp) },
                        header = { LyricsSectionSelector(selected.takeIf { panelOpen }, ::select) },
                        body = { bodyModifier -> LyricsSectionBody(selected, bodyModifier, controls) },
                    )
                }
            }
        }
    }
}

@Composable
private fun LyricsSectionSelector(
    selected: LyricsLookSection?,
    onSelect: (LyricsLookSection) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        LyricsLookSection.entries.forEach { section ->
            ToggleButton(
                checked = section == selected,
                onCheckedChange = { onSelect(section) },
                shapes = toggleButtonShapesFor(ToggleButtonDefaults.MinHeight),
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
private fun LyricsSectionBody(
    section: LyricsLookSection,
    modifier: Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val motion = InamiMotion.current
    AnimatedContent(
        targetState = section,
        transitionSpec = { fadeIn(motion.effects()) togetherWith fadeOut(motion.fastEffects()) },
        modifier = modifier,
        label = "lyricsLookSection",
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
private fun ColumnScope.LyricsSectionControls(
    section: LyricsLookSection,
    look: LyricsLook,
    style: LyricsStyle,
    fontScalePercent: Int,
    onStyleDraft: ((LyricsStyle) -> LyricsStyle) -> Unit,
    onStyleChange: ((LyricsStyle) -> LyricsStyle) -> Unit,
    onFontDraft: (Int) -> Unit,
    onFontScaleChange: (Int) -> Unit,
) {
    when (section) {
        LyricsLookSection.TEXT -> LookGroup {
            LookPercentSlider(
                title = stringResource(R.string.settings_text_size),
                value = fontScalePercent,
                range = PLAYER_LYRICS_FONT_SCALE_MIN_PERCENT..PLAYER_LYRICS_FONT_SCALE_MAX_PERCENT,
                onDraft = onFontDraft,
                onCommit = onFontScaleChange,
            )
            LookStepSlider(
                title = stringResource(R.string.settings_weight),
                value = style.weight.ordinal,
                range = LyricsWeight.entries.indices,
                valueLabel = { LyricsWeight.entries[it].label() },
                onDraft = { step -> onStyleDraft { it.copy(weight = LyricsWeight.entries[step]) } },
                onCommit = { step -> onStyleChange { it.copy(weight = LyricsWeight.entries[step]) } },
                supporting = stringResource(R.string.settings_auto_follows, look.label),
            )
            LookStepSlider(
                title = stringResource(R.string.settings_other_lines_weight),
                value = style.inactiveWeight.ordinal,
                range = LyricsWeight.entries.indices,
                valueLabel = { LyricsWeight.entries[it].label() },
                onDraft = { step -> onStyleDraft { it.copy(inactiveWeight = LyricsWeight.entries[step]) } },
                onCommit = { step -> onStyleChange { it.copy(inactiveWeight = LyricsWeight.entries[step]) } },
                supporting = stringResource(R.string.settings_lines_that_arent_playing_go_by_this, look.label),
            )
            LookChoice(
                title = stringResource(R.string.settings_alignment),
                options = LyricsAlignment.entries,
                selected = style.alignment,
                label = { it.label() },
                onSelect = { alignment -> onStyleChange { it.copy(alignment = alignment) } },
            )
        }

        LyricsLookSection.COLOR -> LookGroup {
            LookChoice(
                title = stringResource(R.string.settings_text_colour),
                options = LyricsTextColor.entries,
                selected = style.textColor,
                label = { it.label() },
                onSelect = { color ->
                    onStyleChange {
                        it.copy(
                            textColor = color,
                            customTextColor = it.customTextColor ?: LyricsSwatches.first().takeIf { color == LyricsTextColor.CUSTOM },
                        )
                    }
                },
                supporting = if (look == LyricsLook.KARAOKE) stringResource(R.string.settings_karaoke_fills_sung_words_with_your_accent) else null,
            )
            LookReveal(style.textColor == LyricsTextColor.CUSTOM) {
                LookItem {
                    LyricsSwatchPicker(
                        selected = style.customTextColor,
                        onSelect = { color -> onStyleChange { it.copy(customTextColor = color) } },
                    )
                }
            }
            LookPercentSlider(
                title = stringResource(R.string.settings_other_lines),
                value = style.inactiveOpacityPercent,
                range = LYRICS_INACTIVE_OPACITY_MIN_PERCENT..LYRICS_INACTIVE_OPACITY_MAX_PERCENT,
                onDraft = { value -> onStyleDraft { it.copy(inactiveOpacityPercent = value) } },
                onCommit = { value -> onStyleChange { it.copy(inactiveOpacityPercent = value) } },
            )
            LookChoice(
                title = stringResource(R.string.settings_background),
                options = LyricsBackground.entries,
                selected = style.background,
                label = { it.label() },
                onSelect = { background -> onStyleChange { it.copy(background = background) } },
                supporting = stringResource(R.string.settings_auto_adds_a_card_when_needs_one, look.label),
            )
            LookReveal(style.background == LyricsBackground.CARD || style.background == LyricsBackground.TINTED) {
                LookPercentSlider(
                    title = stringResource(R.string.settings_background_opacity),
                    value = style.backgroundOpacityPercent,
                    range = 0..100,
                    onDraft = { value -> onStyleDraft { it.copy(backgroundOpacityPercent = value) } },
                    onCommit = { value -> onStyleChange { it.copy(backgroundOpacityPercent = value) } },
                )
            }
            LookReveal(style.hasNoBackground(look)) {
                LookStepSlider(
                    title = stringResource(R.string.settings_reach_left),
                    supporting = stringResource(R.string.settings_start_further_left_without_a_card),
                    value = style.leftShiftDp / LEFT_SHIFT_STEP_DP,
                    range = 0..(LYRICS_LEFT_SHIFT_MAX_DP / LEFT_SHIFT_STEP_DP),
                    valueLabel = { if (it == 0) "Off" else "${it * LEFT_SHIFT_STEP_DP} dp" },
                    onDraft = { step -> onStyleDraft { it.copy(leftShiftDp = step * LEFT_SHIFT_STEP_DP) } },
                    onCommit = { step -> onStyleChange { it.copy(leftShiftDp = step * LEFT_SHIFT_STEP_DP) } },
                )
            }
        }

        LyricsLookSection.LAYOUT -> LookGroup {
            LookChoice(
                title = stringResource(R.string.settings_current_line_position),
                options = LyricsAnchor.entries,
                selected = style.anchor,
                label = { it.label() },
                onSelect = { anchor -> onStyleChange { it.copy(anchor = anchor) } },
            )
            LookChoice(
                title = stringResource(R.string.settings_line_spacing),
                options = LyricsSpacing.entries,
                selected = style.spacing,
                label = { it.label() },
                onSelect = { spacing -> onStyleChange { it.copy(spacing = spacing) } },
            )
        }

        LyricsLookSection.MOTION -> LookGroup {
            LookItem {
                Text(stringResource(R.string.settings_line_movement), style = MaterialTheme.typography.titleSmall)
                Text(look.animationHint(), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                MotionChoiceGrid(
                    options = LyricsAnimation.entries,
                    selected = style.animation,
                    label = { it.label() },
                    description = { it.description() },
                    preview = { option, modifier -> LineMotionPreview(option, modifier) },
                    onSelect = { animation -> onStyleChange { it.copy(animation = animation) } },
                    modifier = Modifier.padding(top = 12.dp),
                )
            }
            LookItem {
                Text(stringResource(R.string.shell_word_by_word), style = MaterialTheme.typography.titleSmall)
                Text(
                    stringResource(R.string.settings_how_words_light_up_when_sung),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                MotionChoiceGrid(
                    options = LyricsWordStyle.entries,
                    selected = style.wordStyle,
                    label = { it.label() },
                    description = { it.description() },
                    preview = { option, modifier -> LyricWordStylePreview(option, modifier) },
                    onSelect = { word -> onStyleChange { it.copy(wordStyle = word) } },
                    modifier = Modifier.padding(top = 12.dp),
                )
            }
            LookSwitch(
                title = stringResource(R.string.settings_grow_the_current_line),
                supporting = stringResource(R.string.settings_other_lines_shrink_slightly_until_theyre),
                checked = style.growActiveLine,
                onCheckedChange = { grow -> onStyleChange { it.copy(growActiveLine = grow) } },
            )
        }

        LyricsLookSection.BLUR -> LookGroup {
            val blurSupported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
            if (!blurSupported) {
                LookItem {
                    Text(
                        stringResource(R.string.settings_blur_needs_android_12_or_newer_so),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            LookSwitch(
                title = stringResource(R.string.settings_blur_passed_lines),
                supporting = stringResource(R.string.settings_lines_youve_already_heard_go_soft),
                checked = style.blurPassed,
                onCheckedChange = { blur -> onStyleChange { it.copy(blurPassed = blur) } },
            )
            LookSwitch(
                title = stringResource(R.string.settings_blur_upcoming_lines),
                supporting = if (look == LyricsLook.STATIC) stringResource(R.string.settings_softens_the_next_line_under_the_current) else stringResource(R.string.settings_lines_still_to_come_stay_soft_until),
                checked = style.blurUpcoming,
                onCheckedChange = { blur -> onStyleChange { it.copy(blurUpcoming = blur) } },
            )
            LookReveal(style.blurPassed || style.blurUpcoming) {
                LookPercentSlider(
                    title = stringResource(R.string.settings_blur_strength),
                    value = style.blurStrengthPercent,
                    range = LYRICS_BLUR_STRENGTH_MIN_PERCENT..100,
                    onDraft = { value -> onStyleDraft { it.copy(blurStrengthPercent = value) } },
                    onCommit = { value -> onStyleChange { it.copy(blurStrengthPercent = value) } },
                )
                LookStepSlider(
                    title = stringResource(R.string.settings_blur_reach),
                    supporting = stringResource(R.string.settings_lines_until_full_blur),
                    value = style.blurReachLines,
                    range = LYRICS_BLUR_REACH_MIN_LINES..LYRICS_BLUR_REACH_MAX_LINES,
                    valueLabel = { if (it == 1) "1 line" else "$it lines" },
                    onDraft = { value -> onStyleDraft { it.copy(blurReachLines = value) } },
                    onCommit = { value -> onStyleChange { it.copy(blurReachLines = value) } },
                )
            }
        }
    }
}

@Composable
internal fun LyricsLivePreview(
    look: LyricsLook,
    style: LyricsStyle,
    fontScale: Float,
    modifier: Modifier = Modifier,
    state: LyricsUiState = PreviewLyricsState,
    onClick: (() -> Unit)? = null,
) {
    val playback = rememberPreviewPlayback()
    val colors = MaterialTheme.colorScheme
    Box(modifier.background(colors.surface)) {
        EmbeddedLyricsContent(
            state = state,
            positionMs = playback.position.value.positionMs,
            onSeek = playback::seek,
            onLoad = {},
            onToggleTranslate = {},
            modifier = Modifier.fillMaxSize().padding(12.dp),
            containerColor = colors.surfaceContainer.copy(alpha = 0.82f),
            look = look,
            style = style,
            fontScale = fontScale,
            clock = playback.clock,
        )
        if (onClick != null) {
            Box(
                Modifier
                    .matchParentSize()
                    .clickable(onClick = onClick)
                    .semantics { contentDescription = "Lyrics preview. Opens lyrics look." },
            )
        }
    }
}

@Stable
private class PreviewPlayback {
    private var startedAtMs = SystemClock.elapsedRealtime()
    val position = mutableStateOf(sample(startedAtMs))
    val clock = LyricsPlaybackClock(position, mutableStateOf(true))

    fun tick() {
        position.value = sample(SystemClock.elapsedRealtime())
    }

    fun seek(positionMs: Long) {
        startedAtMs = SystemClock.elapsedRealtime() - positionMs
        tick()
    }

    private fun sample(nowMs: Long) = PlaybackPositionState(
        positionMs = (nowMs - startedAtMs).mod(PreviewLoopMs),
        sampledAtElapsedRealtimeMs = nowMs,
    )
}

@Composable
private fun rememberPreviewPlayback(): PreviewPlayback {
    val playback = remember { PreviewPlayback() }
    LaunchedEffect(playback) {
        while (true) {
            playback.tick()
            delay(PreviewTickMs)
        }
    }
    return playback
}

private fun LyricsWeight.label(): String = when (this) {
    LyricsWeight.PRESET -> "Auto"
    LyricsWeight.REGULAR -> "Regular"
    LyricsWeight.MEDIUM -> "Medium"
    LyricsWeight.BOLD -> "Bold"
    LyricsWeight.EXTRA_BOLD -> "Extra bold"
    LyricsWeight.BLACK -> "Black"
}

private fun LyricsAlignment.label(): String = when (this) {
    LyricsAlignment.PRESET -> "Auto"
    LyricsAlignment.START -> "Start"
    LyricsAlignment.CENTER -> "Center"
    LyricsAlignment.END -> "End"
}

private fun LyricsTextColor.label(): String = when (this) {
    LyricsTextColor.PLAYER -> "Player"
    LyricsTextColor.ACCENT -> "Accent"
    LyricsTextColor.CUSTOM -> "Custom"
}

private fun LyricsBackground.label(): String = when (this) {
    LyricsBackground.PRESET -> "Auto"
    LyricsBackground.CARD -> "Card"
    LyricsBackground.TINTED -> "Tinted"
    LyricsBackground.NONE -> "None"
}

private fun LyricsAnchor.label(): String = when (this) {
    LyricsAnchor.TOP -> "Top"
    LyricsAnchor.UPPER -> "Upper"
    LyricsAnchor.CENTER -> "Middle"
}

private fun LyricsSpacing.label(): String = when (this) {
    LyricsSpacing.COMPACT -> "Compact"
    LyricsSpacing.REGULAR -> "Regular"
    LyricsSpacing.RELAXED -> "Relaxed"
}

private fun LyricsAnimation.label(): String = when (this) {
    LyricsAnimation.PRESET -> "Auto"
    LyricsAnimation.SMOOTH -> "Smooth"
    LyricsAnimation.BOUNCY -> "Bouncy"
    LyricsAnimation.SNAPPY -> "Snappy"
    LyricsAnimation.NONE -> "Off"
}

private fun LyricsLook.animationHint(): String = when (this) {
    LyricsLook.STATIC -> "How each new line swaps in. Auto bounces it into place."
    LyricsLook.SCROLLING -> "How lines light up. The view itself always glides with the song."
    LyricsLook.CIRCLE -> "How the wheel turns to the next line. Auto gives it a little bounce."
    LyricsLook.KARAOKE -> "How the view moves to the next line. Auto keeps it quick."
    LyricsLook.DEFAULT, LyricsLook.FADED -> "How the view moves to the next line. Auto glides smoothly."
}

private val PreviewLyricsState = LyricsUiState(
    lyrics = Lyrics.Synced(
        listOf(
            LyricLine(0L, "Neon rivers run beneath the rain"),
            LyricLine(
                3_600L,
                "Every heartbeat sings your name",
                words = listOf(
                    WordTiming(3_600L, 4_050L, "Every "),
                    WordTiming(4_050L, 4_800L, "heartbeat "),
                    WordTiming(4_800L, 5_400L, "sings "),
                    WordTiming(5_400L, 5_900L, "your "),
                    WordTiming(5_900L, 6_900L, "name"),
                ),
            ),
            LyricLine(7_200L, "Hold the light until it fades"),
            LyricLine(10_800L, "We were young and unafraid"),
            LyricLine(14_400L, "Turn the city into gold"),
            LyricLine(18_000L, "Sing it louder, sing it slow"),
        ),
    ),
    songId = 0L,
)

private const val PreviewLoopMs = 21_600L
private const val PreviewTickMs = 250L
private val PresetsClearance: Dp = 12.dp
