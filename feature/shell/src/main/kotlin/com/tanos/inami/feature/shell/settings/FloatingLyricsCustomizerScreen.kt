package com.tanos.inami.feature.shell.settings

import android.os.Build
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.FormatListBulleted
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Animation
import androidx.compose.material.icons.filled.OpenWith
import androidx.compose.material.icons.filled.Rectangle
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.InamiTooltip
import com.tanos.inami.designsystem.component.RevealColumn
import com.tanos.inami.designsystem.component.scrollTopFade
import com.tanos.inami.designsystem.theme.cardShapes
import com.tanos.inami.designsystem.theme.toggleButtonShapesFor
import com.tanos.inami.feature.lyrics.overlay.FloatingLyricLine
import com.tanos.inami.feature.lyrics.overlay.FloatingLyricsCard
import com.tanos.inami.feature.lyrics.overlay.floatingLyricLines
import com.tanos.inami.feature.shell.R
import com.tanos.inami.model.FLOATING_LYRICS_CORNER_DP
import com.tanos.inami.model.FLOATING_LYRICS_EDGE_GAP_DP
import com.tanos.inami.model.FLOATING_LYRICS_FONT_SP
import com.tanos.inami.model.FLOATING_LYRICS_LINES
import com.tanos.inami.model.FLOATING_LYRICS_OPACITY_PERCENT
import com.tanos.inami.model.FLOATING_LYRICS_OTHER_OPACITY_PERCENT
import com.tanos.inami.model.FLOATING_LYRICS_OTHER_SIZE_PERCENT
import com.tanos.inami.model.FLOATING_LYRICS_PADDING_DP
import com.tanos.inami.model.FLOATING_LYRICS_WIDTH_PERCENT
import com.tanos.inami.model.FloatingLyricAnimation
import com.tanos.inami.model.FloatingLyricsLayout
import com.tanos.inami.model.FloatingLyricsOtherLines
import com.tanos.inami.model.FloatingLyricsSettings
import com.tanos.inami.model.FloatingLyricsSide
import com.tanos.inami.model.FloatingLyricsTextAlign
import com.tanos.inami.model.FloatingLyricsTranslation
import com.tanos.inami.model.LyricLine
import com.tanos.inami.model.LyricsSample
import kotlinx.coroutines.delay

private typealias Change = ((FloatingLyricsSettings) -> FloatingLyricsSettings) -> Unit

private enum class FloatingSection(val title: String, val hint: String, val icon: ImageVector) {
    POSITION("Position", "Where the lyrics rest on the screen. You can also drag them there.", Icons.Filled.OpenWith),
    TEXT("Text", "Font, size, colour and translation", Icons.Filled.TextFields),
    LINES("Lines", "How many lines show and how the ones around the current line look", Icons.AutoMirrored.Filled.FormatListBulleted),
    CARD("Card", "The shape behind the lyrics", Icons.Filled.Rectangle),
    MOTION("Motion", "How one line gives way to the next", Icons.Filled.Animation),
}

@Composable
internal fun FloatingLyricsCustomizerScreen(
    settings: FloatingLyricsSettings,
    sample: LyricsSample?,
    permitted: Boolean,
    canTranslate: Boolean,
    canUndo: Boolean,
    onAllow: () -> Unit,
    onUndo: () -> Unit,
    onDraft: ((FloatingLyricsSettings) -> FloatingLyricsSettings) -> Unit,
    onChange: ((FloatingLyricsSettings) -> FloatingLyricsSettings) -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
) {
    val haptic = LocalHapticController.current
    var selected by rememberSaveable { mutableStateOf(FloatingSection.POSITION) }

    fun select(section: FloatingSection) {
        if (section == selected) return
        haptic.quickClick()
        selected = section
    }

    val controls: @Composable ColumnScope.(FloatingSection) -> Unit = { section ->
        FloatingSectionControls(
            section = section,
            settings = settings,
            canTranslate = canTranslate,
            onDraft = onDraft,
            onChange = onChange,
        )
    }
    val header: @Composable (Modifier) -> Unit = { headerModifier ->
        RevealColumn(headerModifier, spacing = 8.dp) {
            CustomizerHeader(
                settings = settings,
                sample = sample,
                canUndo = canUndo,
                canReset = settings != FloatingLyricsSettings(),
                onUndo = onUndo,
                onReset = { onChange { FloatingLyricsSettings() } },
            )
            PermissionBanner(visible = !permitted, onAllow = onAllow)
        }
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
                Column(Modifier.weight(2f), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    header(Modifier)
                    SectionSelector(selected, ::select)
                }
                Surface(
                    modifier = Modifier.weight(3f).fillMaxHeight(),
                    shape = cardShapes.extraLarge,
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                ) {
                    SectionBody(selected, Modifier.padding(top = 8.dp), controls)
                }
            }
        } else {
            Column(Modifier.fillMaxSize()) {
                header(Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
                SectionSelector(selected, ::select)
                SectionBody(selected, Modifier.weight(1f), controls)
            }
        }
    }
}

@Composable
private fun CustomizerHeader(
    settings: FloatingLyricsSettings,
    sample: LyricsSample?,
    canUndo: Boolean,
    canReset: Boolean,
    onUndo: () -> Unit,
    onReset: () -> Unit,
) {
    val haptic = LocalHapticController.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                sample?.title ?: stringResource(R.string.settings_floating_lyrics),
                style = MaterialTheme.typography.titleMediumEmphasized,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                listOfNotNull(sample?.artist?.takeIf(String::isNotBlank), settings.layout.placeLabel()).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        InamiTooltip(stringResource(R.string.settings_reset_floating_lyrics)) {
            FilledTonalIconButton(
                onClick = {
                    haptic.quickClick()
                    onReset()
                },
                enabled = canReset,
                shapes = IconButtonDefaults.shapes(),
            ) {
                Icon(Icons.Filled.RestartAlt, contentDescription = stringResource(R.string.settings_reset_floating_lyrics))
            }
        }
        InamiTooltip(stringResource(R.string.settings_undo_last_change)) {
            FilledTonalIconButton(
                onClick = {
                    haptic.quickClick()
                    onUndo()
                },
                enabled = canUndo,
                shapes = IconButtonDefaults.shapes(),
            ) {
                Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = stringResource(R.string.settings_undo_last_change))
            }
        }
    }
}

@Composable
private fun ColumnScope.PermissionBanner(visible: Boolean, onAllow: () -> Unit) {
    val motion = InamiMotion.current
    val haptic = LocalHapticController.current
    AnimatedVisibility(
        visible = visible,
        enter = expandVertically(motion.spatial()) + fadeIn(motion.effects()),
        exit = shrinkVertically(motion.spatial()) + fadeOut(motion.fastEffects()),
    ) {
        Surface(
            shape = cardShapes.large,
            color = MaterialTheme.colorScheme.errorContainer,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier.padding(start = 16.dp, end = 12.dp, top = 12.dp, bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.settings_lyrics_cant_show_yet), style = MaterialTheme.typography.titleSmallEmphasized)
                    Text(stringResource(R.string.settings_allow_inami_to_display_over_other_apps), style = MaterialTheme.typography.bodyMedium)
                }
                Button(
                    onClick = {
                        haptic.quickClick()
                        onAllow()
                    },
                    shapes = ButtonDefaults.shapes(),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    ),
                ) {
                    Text(stringResource(R.string.shell_allow))
                }
            }
        }
    }
}

@Composable
private fun SectionSelector(
    selected: FloatingSection,
    onSelect: (FloatingSection) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        FloatingSection.entries.forEach { section ->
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
private fun SectionBody(
    section: FloatingSection,
    modifier: Modifier,
    content: @Composable ColumnScope.(FloatingSection) -> Unit,
) {
    val motion = InamiMotion.current
    AnimatedContent(
        targetState = section,
        transitionSpec = { fadeIn(motion.effects()) togetherWith fadeOut(motion.fastEffects()) },
        modifier = modifier,
        label = "floatingLyricsSection",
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
            content(shown)
        }
    }
}

@Composable
private fun FloatingSectionControls(
    section: FloatingSection,
    settings: FloatingLyricsSettings,
    canTranslate: Boolean,
    onDraft: Change,
    onChange: Change,
) {
    when (section) {
        FloatingSection.POSITION -> PositionControls(settings, onDraft, onChange)
        FloatingSection.TEXT -> TextControls(settings, canTranslate, onDraft, onChange)
        FloatingSection.LINES -> LineControls(settings, onDraft, onChange)
        FloatingSection.CARD -> CardControls(settings, onDraft, onChange)
        FloatingSection.MOTION -> MotionControls(settings, onChange)
    }
}

private fun Change.layout(transform: (FloatingLyricsLayout) -> FloatingLyricsLayout) =
    invoke { it.copy(layout = transform(it.layout)) }

@Composable
private fun PositionControls(settings: FloatingLyricsSettings, onDraft: Change, onChange: Change) {
    val layout = settings.layout
    LookGroup {
        DockGrid(layout) { side, permille -> onChange.layout { it.copy(side = side, verticalPermille = permille) } }
        LookSlider(
            title = stringResource(R.string.settings_height),
            value = layout.verticalPermille / 10,
            range = 0..100,
            valueLabel = { heightLabel(it * 10) },
            onPreview = { value -> onDraft.layout { it.copy(verticalPermille = value * 10) } },
            onCommit = { value -> onChange.layout { it.copy(verticalPermille = value * 10) } },
        )
        LookReveal(layout.side != FloatingLyricsSide.CENTER) {
            LookSlider(
                title = stringResource(R.string.settings_gap_to_the_edge),
                value = layout.edgeGapDp,
                range = FLOATING_LYRICS_EDGE_GAP_DP,
                valueLabel = { if (it == 0) "None" else "$it dp" },
                onPreview = { value -> onDraft.layout { it.copy(edgeGapDp = value) } },
                onCommit = { value -> onChange.layout { it.copy(edgeGapDp = value) } },
            )
        }
        LookPercentSlider(
            title = stringResource(R.string.settings_widest_size),
            value = layout.maxWidthPercent,
            range = FLOATING_LYRICS_WIDTH_PERCENT,
            onDraft = { value -> onDraft.layout { it.copy(maxWidthPercent = value) } },
            onCommit = { value -> onChange.layout { it.copy(maxWidthPercent = value) } },
        )
        LookSwitch(
            title = stringResource(R.string.settings_lock_in_place),
            supporting = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                stringResource(R.string.settings_touches_go_to_the_app_underneath_android)
            } else {
                stringResource(R.string.settings_touches_go_to_the_app_underneath)
            },
            checked = settings.locked,
            onCheckedChange = { locked -> onChange { it.copy(locked = locked) } },
        )
    }
}

@Composable
private fun TextControls(settings: FloatingLyricsSettings, canTranslate: Boolean, onDraft: Change, onChange: Change) {
    val layout = settings.layout
    LookGroup {
        LookFontRow(settings.font) { font -> onChange { it.copy(font = font) } }
        LookSlider(
            title = stringResource(R.string.settings_text_size),
            value = settings.fontSizeSp,
            range = FLOATING_LYRICS_FONT_SP,
            valueLabel = { "$it sp" },
            onPreview = { value -> onDraft { it.copy(fontSizeSp = value) } },
            onCommit = { value -> onChange { it.copy(fontSizeSp = value) } },
        )
        LookChoice(
            title = stringResource(R.string.settings_alignment),
            options = FloatingLyricsTextAlign.entries,
            selected = layout.textAlign,
            label = { it.label() },
            onSelect = { align -> onChange.layout { it.copy(textAlign = align) } },
            supporting = stringResource(R.string.settings_auto_follows_the_side_the_lyrics_rest),
        )
        LookSwitch(
            title = stringResource(R.string.settings_auto_contrast),
            supporting = if (settings.noBackground) {
                stringResource(R.string.settings_white_text_with_a_dark_outline_readable)
            } else {
                stringResource(R.string.settings_black_or_white_text_whichever_reads_best)
            },
            checked = settings.autoContrast,
            onCheckedChange = { on -> onChange { it.copy(autoContrast = on) } },
        )
        LookColorChoice(
            title = stringResource(R.string.settings_text_colour),
            automaticHint = stringResource(R.string.settings_follows_the_card),
            selected = settings.textColor,
            onDraft = { color -> onDraft { it.copy(textColor = color) } },
            onCommit = { color -> onChange { it.copy(textColor = color) } },
            disabledReason = CONTRAST_OWNS_COLOR.takeIf { settings.autoContrast },
            disabledFix = LookFix(stringResource(R.string.settings_choose_my_own)) { onChange { it.copy(autoContrast = false) } },
        )
        LookChoice(
            title = stringResource(R.string.shell_translation),
            options = FloatingLyricsTranslation.entries,
            selected = layout.translation,
            label = { it.label() },
            onSelect = { translation -> onChange.layout { it.copy(translation = translation) } },
            supporting = if (canTranslate) {
                stringResource(R.string.settings_uses_the_language_chosen_for_lyrics)
            } else {
                stringResource(R.string.settings_shows_saved_translations_only_turn_on_an)
            },
        )
    }
}

@Composable
private fun LineControls(settings: FloatingLyricsSettings, onDraft: Change, onChange: Change) {
    val layout = settings.layout
    LookGroup {
        LookStepSlider(
            title = stringResource(R.string.settings_lines_shown),
            value = settings.lineCount,
            range = FLOATING_LYRICS_LINES,
            valueLabel = { if (it == 1) "1 line" else "$it lines" },
            onDraft = { value -> onDraft { it.copy(lineCount = value) } },
            onCommit = { value -> onChange { it.copy(lineCount = value) } },
            supporting = if (settings.lineCount == 1) stringResource(R.string.settings_only_the_current_line_add_more_to) else null,
        )
        LookReveal(settings.lineCount > 1) {
            LookChoice(
                title = stringResource(R.string.settings_other_lines),
                options = FloatingLyricsOtherLines.entries,
                selected = layout.otherLines,
                label = { if (it == FloatingLyricsOtherLines.UPCOMING) "Next ones" else "Both sides" },
                onSelect = { lines -> onChange.layout { it.copy(otherLines = lines) } },
                disabledReason = stringResource(R.string.settings_showing_both_sides_needs_at_least_3).takeIf { settings.lineCount < 3 },
                disabledFix = LookFix(stringResource(R.string.settings_show_3_lines)) {
                    onChange { it.copy(lineCount = 3, layout = it.layout.copy(otherLines = FloatingLyricsOtherLines.AROUND)) }
                },
            )
            LookPercentSlider(
                title = stringResource(R.string.settings_size_of_other_lines),
                value = layout.otherSizePercent,
                range = FLOATING_LYRICS_OTHER_SIZE_PERCENT,
                onDraft = { value -> onDraft.layout { it.copy(otherSizePercent = value) } },
                onCommit = { value -> onChange.layout { it.copy(otherSizePercent = value) } },
            )
            LookPercentSlider(
                title = stringResource(R.string.settings_opacity_of_other_lines),
                value = layout.otherOpacityPercent,
                range = FLOATING_LYRICS_OTHER_OPACITY_PERCENT,
                onDraft = { value -> onDraft.layout { it.copy(otherOpacityPercent = value) } },
                onCommit = { value -> onChange.layout { it.copy(otherOpacityPercent = value) } },
            )
        }
    }
    if (settings.lineCount > 1) {
        LookGroup {
            LookColorChoice(
                title = stringResource(R.string.settings_colour_of_other_lines),
                automaticHint = stringResource(R.string.settings_same_as_the_current_line),
                selected = layout.otherColor,
                onDraft = { color -> onDraft.layout { it.copy(otherColor = color) } },
                onCommit = { color -> onChange.layout { it.copy(otherColor = color) } },
                disabledReason = CONTRAST_OWNS_COLOR.takeIf { settings.autoContrast },
                disabledFix = LookFix(stringResource(R.string.settings_choose_my_own)) { onChange { it.copy(autoContrast = false) } },
            )
        }
    }
}

@Composable
private fun CardControls(settings: FloatingLyricsSettings, onDraft: Change, onChange: Change) {
    LookGroup {
        LookSwitch(
            title = stringResource(R.string.settings_card_behind_the_lyrics),
            supporting = if (settings.noBackground && !settings.autoContrast) {
                stringResource(R.string.settings_without_a_card_auto_contrast_keeps_the)
            } else {
                null
            },
            checked = !settings.noBackground,
            onCheckedChange = { card -> onChange { it.copy(noBackground = !card) } },
        )
        LookReveal(!settings.noBackground) {
            LookColorChoice(
                title = stringResource(R.string.settings_card_colour),
                automaticHint = stringResource(R.string.settings_follows_the_app_theme),
                selected = settings.cardColor,
                onDraft = { color -> onDraft { it.copy(cardColor = color) } },
                onCommit = { color -> onChange { it.copy(cardColor = color) } },
            )
            LookSlider(
                title = stringResource(R.string.settings_corners),
                value = settings.cornerRadiusDp,
                range = FLOATING_LYRICS_CORNER_DP,
                valueLabel = { if (it == 0) "Square" else "$it dp" },
                onPreview = { value -> onDraft { it.copy(cornerRadiusDp = value) } },
                onCommit = { value -> onChange { it.copy(cornerRadiusDp = value) } },
            )
        }
        LookSlider(
            title = stringResource(R.string.settings_padding),
            value = settings.paddingDp,
            range = FLOATING_LYRICS_PADDING_DP,
            valueLabel = { if (it == 0) "None" else "$it dp" },
            onPreview = { value -> onDraft { it.copy(paddingDp = value) } },
            onCommit = { value -> onChange { it.copy(paddingDp = value) } },
        )
        LookPercentSlider(
            title = stringResource(R.string.settings_opacity),
            value = settings.opacityPercent,
            range = FLOATING_LYRICS_OPACITY_PERCENT,
            onDraft = { value -> onDraft { it.copy(opacityPercent = value) } },
            onCommit = { value -> onChange { it.copy(opacityPercent = value) } },
        )
    }
}

@Composable
private fun MotionControls(settings: FloatingLyricsSettings, onChange: Change) {
    val lines = rememberMotionLines()
    LookGroup {
        LookItem {
            MotionChoiceGrid(
                options = FloatingLyricAnimation.entries,
                selected = settings.animation,
                label = { it.label() },
                description = { it.description() },
                preview = { option, modifier ->
                    Box(modifier.clearAndSetSemantics {}, contentAlignment = Alignment.CenterStart) {
                        FloatingLyricsCard(lines, MOTION_SAMPLE.copy(animation = option, font = settings.font))
                    }
                },
                onSelect = { animation -> onChange { it.copy(animation = animation) } },
                previewHeight = 32.dp,
            )
        }
    }
}

/** Each pass counts as a new song, so starting over still moves forward. */
@Composable
private fun rememberMotionLines(): List<FloatingLyricLine> {
    val decorative = InamiMotion.current.decorative
    var step by remember { mutableIntStateOf(0) }
    LaunchedEffect(decorative) {
        while (decorative) {
            delay(MOTION_STEP_MS)
            step++
        }
    }
    return remember(step) {
        floatingLyricLines(
            lines = MOTION_LINES,
            translated = emptyMap(),
            activeIndex = step % MOTION_LINES.size,
            settings = MOTION_SAMPLE,
            songId = (step / MOTION_LINES.size).toLong(),
        )
    }
}

private val MOTION_LINES = listOf("First line", "Then this", "And on").mapIndexed { index, text -> LyricLine(index.toLong(), text) }

private val MOTION_SAMPLE = FloatingLyricsSettings(
    fontSizeSp = 14,
    cornerRadiusDp = 0,
    paddingDp = 0,
    noBackground = true,
    layout = FloatingLyricsLayout(side = FloatingLyricsSide.LEFT),
)

private fun FloatingLyricsTextAlign.label(): String = when (this) {
    FloatingLyricsTextAlign.AUTO -> "Auto"
    FloatingLyricsTextAlign.LEFT -> "Left"
    FloatingLyricsTextAlign.CENTER -> "Center"
    FloatingLyricsTextAlign.RIGHT -> "Right"
}

private fun FloatingLyricsTranslation.label(): String = when (this) {
    FloatingLyricsTranslation.OFF -> "Off"
    FloatingLyricsTranslation.BELOW -> "Below"
    FloatingLyricsTranslation.REPLACE -> "Instead"
}

private fun FloatingLyricAnimation.label(): String = when (this) {
    FloatingLyricAnimation.CAROUSEL -> "Roll"
    FloatingLyricAnimation.MORPH -> "Morph"
    FloatingLyricAnimation.APPEAR -> "Pop"
    FloatingLyricAnimation.BLOCKY -> "Wipe"
    FloatingLyricAnimation.FADE -> "Fade"
    FloatingLyricAnimation.NONE -> "Off"
}

private fun FloatingLyricAnimation.description(): String = when (this) {
    FloatingLyricAnimation.CAROUSEL -> "Lines roll up into place"
    FloatingLyricAnimation.MORPH -> "One line grows out of the last"
    FloatingLyricAnimation.APPEAR -> "New lines spring up"
    FloatingLyricAnimation.BLOCKY -> "Uncovered from the side"
    FloatingLyricAnimation.FADE -> "A quiet crossfade"
    FloatingLyricAnimation.NONE -> "Changes at once"
}

private const val CONTRAST_OWNS_COLOR = "Auto contrast picks this colour"
private const val MOTION_STEP_MS = 1_600L
