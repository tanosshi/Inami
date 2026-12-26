package com.tanos.inami.feature.shell.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.LinearScale
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.component.ReorderHandle
import com.tanos.inami.designsystem.component.rememberReorderState
import com.tanos.inami.designsystem.component.reorderableRow
import com.tanos.inami.designsystem.theme.cardShape
import com.tanos.inami.feature.player.expressive.DotsPerBar
import com.tanos.inami.feature.player.expressive.expressiveShapeSample
import com.tanos.inami.feature.shell.R
import com.tanos.inami.model.EXPRESSIVE_CONTROL_RANGE
import com.tanos.inami.model.EXPRESSIVE_PICTURE_RANGE
import com.tanos.inami.model.EXPRESSIVE_TEXT_RANGE
import com.tanos.inami.model.ExpressiveLayout
import com.tanos.inami.model.ExpressiveOption
import com.tanos.inami.model.ExpressiveSection
import com.tanos.inami.model.ExpressiveShape
import com.tanos.inami.model.ExpressiveStyle
import com.tanos.inami.model.ExpressiveTone
import com.tanos.inami.model.PlayerBackdrop
import com.tanos.inami.model.PlayerLookSnapshot
import com.tanos.inami.model.SOUND_BARS_RANGE

internal fun PlayerLookSnapshot.withExpressive(change: (ExpressiveStyle) -> ExpressiveStyle): PlayerLookSnapshot =
    copy(playerStyle = playerStyle.copy(expressive = change(playerStyle.expressive)))

/** What only the solid-colour players have: the order of their parts, their colour, shape, sides and sizes. */
@Composable
internal fun LayoutSection(editor: LookEditor, onJump: (PlayerLookSection) -> Unit) {
    val style = editor.look.playerStyle.expressive
    val defaults = remember(style.layout) { style.reset() }
    fun commit(change: (ExpressiveStyle) -> ExpressiveStyle) = editor.commit { it.withExpressive(change) }
    fun draft(change: (ExpressiveStyle) -> ExpressiveStyle) = editor.draft { it.withExpressive(change) }

    LookGroupLabel(stringResource(R.string.settings_order_of_the_parts))
    SectionOrder(style) { order -> commit { it.withSections(order) } }
    LookGroup {
        ToneChoice(editor)
        if (style.has(ExpressiveOption.SHAPE)) {
            LookPictureChoice(
                title = stringResource(R.string.settings_shape),
                options = ExpressiveShape.entries.take(4),
                selected = style.shape,
                label = { it.label() },
                onSelect = { shape -> commit { it.copy(shape = shape) } },
                art = { ShapeArt(style, it) },
                modified = style.shape != defaults.shape,
                onReset = { commit { it.copy(shape = defaults.shape) } },
                more = ExpressiveShape.entries.drop(4),
            )
        }
        LookSwitch(
            title = stringResource(R.string.settings_change_shape_when_paused),
            supporting = stringResource(R.string.settings_the_picture_and_buttons_settle_into),
            checked = style.morph,
            onCheckedChange = { on -> commit { it.copy(morph = on) } },
            modified = style.morph != defaults.morph,
            onReset = { commit { it.copy(morph = defaults.morph) } },
        )
        if (style.has(ExpressiveOption.SIDE)) {
            LookSwitch(
                title = stringResource(R.string.settings_swap_sides),
                supporting = stringResource(R.string.settings_what_stands_left_goes_right),
                checked = style.mirrored,
                onCheckedChange = { on -> commit { it.copy(mirrored = on) } },
                modified = style.mirrored != defaults.mirrored,
                onReset = { commit { it.copy(mirrored = defaults.mirrored) } },
            )
        }
        if (style.has(ExpressiveOption.TOUCH_SEEK)) {
            LookSwitch(
                title = stringResource(R.string.settings_slide_anywhere_to_seek),
                supporting = stringResource(R.string.settings_off_brings_back_a_seek_bar),
                checked = style.touchSeek,
                onCheckedChange = { on -> commit { it.copy(touchSeek = on) } },
                modified = style.touchSeek != defaults.touchSeek,
                onReset = { commit { it.copy(touchSeek = defaults.touchSeek) } },
            )
        }
    }
    LookGroup {
        if (style.has(ExpressiveOption.HIDE_BUTTONS)) {
            LookSwitch(
                title = stringResource(R.string.settings_hide_the_buttons),
                supporting = stringResource(R.string.settings_hide_the_buttons_hint),
                checked = style.hideButtons,
                onCheckedChange = { on -> commit { it.copy(hideButtons = on) } },
                modified = style.hideButtons != defaults.hideButtons,
                onReset = { commit { it.copy(hideButtons = defaults.hideButtons) } },
            )
        }
        if (style.has(ExpressiveOption.PICTURE_SIZE)) {
            LookSlider(
                title = if (style.layout == ExpressiveLayout.BIG_BUTTON) {
                    stringResource(R.string.settings_play_button_size)
                } else {
                    stringResource(R.string.settings_picture_size)
                },
                value = style.pictureSizePercent,
                range = EXPRESSIVE_PICTURE_RANGE,
                defaultValue = defaults.pictureSizePercent,
                valueLabel = { "$it%" },
                onPreview = { v -> draft { it.copy(pictureSizePercent = v) } },
                onCommit = { v -> commit { it.copy(pictureSizePercent = v) } },
            )
        }
        if (style.has(ExpressiveOption.TEXT_SIZE)) {
            LookSlider(
                title = stringResource(R.string.settings_big_text_size),
                value = style.textSizePercent,
                range = EXPRESSIVE_TEXT_RANGE,
                defaultValue = defaults.textSizePercent,
                valueLabel = { "$it%" },
                onPreview = { v -> draft { it.copy(textSizePercent = v) } },
                onCommit = { v -> commit { it.copy(textSizePercent = v) } },
            )
        }
        if (style.has(ExpressiveOption.BAR_COUNT)) {
            val dots = style.layout == ExpressiveLayout.DOTS
            LookSlider(
                title = stringResource(if (dots) R.string.settings_number_of_dots else R.string.settings_number_of_bars),
                value = style.barCount,
                range = SOUND_BARS_RANGE,
                defaultValue = defaults.barCount,
                valueLabel = { "${if (dots) it * DotsPerBar else it}" },
                onPreview = { v -> draft { it.copy(barCount = v) } },
                onCommit = { v -> commit { it.copy(barCount = v) } },
            )
        }
        LookSlider(
            title = stringResource(R.string.settings_button_size),
            value = style.controlSizePercent,
            range = EXPRESSIVE_CONTROL_RANGE,
            defaultValue = defaults.controlSizePercent,
            valueLabel = { "$it%" },
            onPreview = { v -> draft { it.copy(controlSizePercent = v) } },
            onCommit = { v -> commit { it.copy(controlSizePercent = v) } },
        )
    }
    LookNote(
        text = stringResource(
            when (style.layout) {
                ExpressiveLayout.BLOCKS, ExpressiveLayout.HEADLINE, ExpressiveLayout.SIDE_BAR -> R.string.settings_buttons_beside_the_title_become_tiles
                ExpressiveLayout.SOUND_BARS -> R.string.settings_buttons_beside_the_title_sit_between
                ExpressiveLayout.ARCH -> R.string.settings_the_first_two_bottom_buttons_join
                ExpressiveLayout.ONE_LINE ->
                    if (style.hideButtons) R.string.settings_hold_the_page_for_the_buttons else R.string.settings_tap_the_page_to_play
                ExpressiveLayout.SPLIT -> R.string.settings_tap_the_upper_half_for_lyrics
                else -> R.string.settings_every_button_can_move_or_go
            },
        ),
        actionLabel = stringResource(R.string.settings_move_buttons),
        onAction = { onJump(PlayerLookSection.ACTIONS) },
    )
}

/** A colour of its own needs the plain page; the cover backdrops paint over it. */
@Composable
private fun ToneChoice(editor: LookEditor) {
    val player = editor.look.playerStyle
    val style = player.expressive
    if (player.backdrop != PlayerBackdrop.THEME) {
        LookNote(
            text = stringResource(R.string.settings_the_page_takes_its_colour_from),
            actionLabel = stringResource(R.string.settings_use_own_colour),
            onAction = { editor.commit { it.copy(playerStyle = it.playerStyle.copy(backdrop = PlayerBackdrop.THEME)) } },
        )
        return
    }
    LookPictureChoice(
        title = stringResource(R.string.settings_colour),
        options = ExpressiveTone.entries,
        selected = style.tone,
        label = { it.label() },
        onSelect = { tone -> editor.commit { it.withExpressive { own -> own.copy(tone = tone) } } },
        art = { ToneArt(style.layout, it) },
        modified = style.tone != ExpressiveTone.AUTO,
        onReset = { editor.commit { it.withExpressive { own -> own.copy(tone = ExpressiveTone.AUTO) } } },
    )
}

@Composable
private fun SectionOrder(style: ExpressiveStyle, onOrder: (List<ExpressiveSection>) -> Unit) {
    val sections = style.sections
    val reorder = rememberReorderState()
    var rowHeight by remember { mutableIntStateOf(0) }
    val gap = with(LocalDensity.current) { 2.dp.toPx() }
    LookGroup {
        sections.forEachIndexed { index, section ->
            key(section) {
                LookItem(
                    modifier = Modifier.onSizeChanged { rowHeight = it.height }.reorderableRow(reorder, index),
                    verticalPadding = 4.dp,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        Icon(section.icon(style.layout), contentDescription = null, modifier = Modifier.size(24.dp))
                        Text(section.label(style.layout), style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                        ReorderHandle(
                            state = reorder,
                            index = index,
                            count = sections.size,
                            rowHeightPx = rowHeight + gap,
                            onMove = { from, to -> onOrder(sections.toMutableList().apply { add(to, removeAt(from)) }) },
                            touchPadding = 12.dp,
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun ToneArt(layout: ExpressiveLayout, tone: ExpressiveTone) {
    val colors = MaterialTheme.colorScheme
    val (page, accent) = when (tone) {
        ExpressiveTone.AUTO -> when (layout) {
            ExpressiveLayout.HEADLINE -> colors.primaryContainer to colors.primary
            ExpressiveLayout.LOUD_LYRICS -> colors.tertiaryContainer to colors.tertiary
            ExpressiveLayout.ONE_LINE -> colors.secondaryContainer to colors.secondary
            else -> colors.surface to colors.primary
        }
        ExpressiveTone.NEUTRAL -> colors.surface to colors.primary
        ExpressiveTone.PRIMARY -> colors.primaryContainer to colors.primary
        ExpressiveTone.SECONDARY -> colors.secondaryContainer to colors.secondary
        ExpressiveTone.TERTIARY -> colors.tertiaryContainer to colors.tertiary
    }
    Box(
        Modifier.fillMaxSize().clip(cardShape(8.dp)).background(page).border(1.dp, colors.outlineVariant, cardShape(8.dp)).padding(6.dp),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Box(Modifier.size(width = 20.dp, height = 10.dp).clip(cardShape(4.dp)).background(accent))
    }
}

@Composable
internal fun ShapeArt(style: ExpressiveStyle, shape: ExpressiveShape) {
    val sample = expressiveShapeSample(style.copy(shape = shape))
    Box(Modifier.fillMaxSize().clip(sample).background(MaterialTheme.colorScheme.primary))
}

internal fun ExpressiveTone.label(): String = when (this) {
    ExpressiveTone.AUTO -> "Auto"
    ExpressiveTone.NEUTRAL -> "Neutral"
    ExpressiveTone.PRIMARY -> "Main"
    ExpressiveTone.SECONDARY -> "Soft"
    ExpressiveTone.TERTIARY -> "Accent"
}

internal fun ExpressiveShape.label(): String = when (this) {
    ExpressiveShape.AUTO -> "Auto"
    ExpressiveShape.COOKIE -> "Cookie"
    ExpressiveShape.SCALLOP -> "Scallop"
    ExpressiveShape.CLOVER -> "Clover"
    ExpressiveShape.FLOWER -> "Flower"
    ExpressiveShape.SUNNY -> "Sunny"
    ExpressiveShape.CIRCLE -> "Circle"
    ExpressiveShape.SQUARE -> "Square"
}

private fun ExpressiveSection.label(layout: ExpressiveLayout): String = when (this) {
    ExpressiveSection.PICTURE -> when (layout) {
        ExpressiveLayout.HEADLINE -> "Big title"
        ExpressiveLayout.BIG_BUTTON -> "Play button"
        ExpressiveLayout.TIDE -> "Time and cover"
        ExpressiveLayout.QUEUE_DECK -> "Song card"
        ExpressiveLayout.LOUD_LYRICS -> "Lyrics"
        ExpressiveLayout.SOUND_BARS -> "Bars"
        ExpressiveLayout.TRAIL -> "Path"
        ExpressiveLayout.DOTS -> "Dots"
        ExpressiveLayout.ONE_LINE -> "Cover and big title"
        else -> "Cover"
    }
    ExpressiveSection.DETAILS -> if (layout == ExpressiveLayout.HEADLINE || layout == ExpressiveLayout.ONE_LINE) "Artist" else "Title and artist"
    ExpressiveSection.PROGRESS -> if (layout.seeksOnPicture && layout != ExpressiveLayout.ONE_LINE) "Times" else "Seek bar"
    ExpressiveSection.CONTROLS -> when (layout) {
        ExpressiveLayout.LOUD_LYRICS -> "Song card"
        ExpressiveLayout.BIG_BUTTON -> "Skip buttons"
        ExpressiveLayout.DIAL -> "Dial and controls"
        ExpressiveLayout.SPLIT -> "Seek bar and controls"
        else -> "Controls"
    }
    ExpressiveSection.UP_NEXT -> "Up next"
    ExpressiveSection.ACTIONS -> "Bottom row"
}

private fun ExpressiveSection.icon(layout: ExpressiveLayout): ImageVector = when (this) {
    ExpressiveSection.PICTURE -> when (layout) {
        ExpressiveLayout.LOUD_LYRICS -> Icons.Rounded.Lyrics
        ExpressiveLayout.BIG_BUTTON -> Icons.Rounded.PlayCircle
        ExpressiveLayout.HEADLINE -> Icons.Rounded.TextFields
        else -> Icons.Rounded.Album
    }
    ExpressiveSection.DETAILS -> Icons.Rounded.TextFields
    ExpressiveSection.PROGRESS -> Icons.Rounded.LinearScale
    ExpressiveSection.CONTROLS -> Icons.Rounded.PlayCircle
    ExpressiveSection.UP_NEXT -> Icons.AutoMirrored.Rounded.QueueMusic
    ExpressiveSection.ACTIONS -> Icons.Rounded.Apps
}
