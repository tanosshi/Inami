package com.tanos.inami.feature.shell.settings

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.model.ArtistPageStyle
import com.tanos.inami.model.CollectionLayout
import com.tanos.inami.model.LibraryDisplaySettings
import com.tanos.inami.model.PlaylistScreenStyle

/** Emits direct children of [SettingsGroupedColumn]: the playlist page style, the tab layout and the cover switch. */
@Composable
internal fun PlaylistDisplaySettings(
    showCovers: Boolean,
    onShowCoversChange: (Boolean) -> Unit,
    viewModel: LibraryDisplaySettingsViewModel = hiltViewModel(),
) {
    val display by viewModel.display.collectAsStateWithLifecycle()
    val current = display ?: LibraryDisplaySettings()
    val haptic = LocalHapticController.current
    val motion = InamiMotion.current
    PickerBlock("Playlist page", "How a playlist or album looks once you open it.") {
        MotionChoiceGrid(
            options = PlaylistScreenStyle.entries,
            selected = current.playlistScreenStyle,
            label = { it.label },
            description = { it.description },
            preview = { style, modifier -> PlaylistStylePreview(style, modifier) },
            onSelect = { style ->
                haptic.toggleSwitch()
                viewModel.update { it.copy(playlistScreenStyle = style) }
            },
            previewHeight = 96.dp,
        )
    }
    AnimatedVisibility(
        visible = current.playlistScreenStyle == PlaylistScreenStyle.CLASSIC,
        enter = fadeIn(motion.effects()) + expandVertically(motion.spatial()),
        exit = fadeOut(motion.fastEffects()) + shrinkVertically(motion.spatial()),
    ) {
        SwitchRow(
            title = "Show album covers",
            subtitle = "Show each song's cover in playlists instead of its number. Poster always shows both.",
            checked = showCovers,
            onCheckedChange = onShowCoversChange,
        )
    }
    CollectionLayoutPicker(
        title = "Playlists tab",
        selected = current.playlistsLayout,
        round = false,
        onSelect = { layout -> viewModel.update { it.copy(playlistsLayout = layout) } },
    )
}

/** Emits direct children of [SettingsGroupedColumn]: album and artist tab layouts and the artist page style. */
@Composable
internal fun LibraryLayoutSettings(viewModel: LibraryDisplaySettingsViewModel = hiltViewModel()) {
    val display by viewModel.display.collectAsStateWithLifecycle()
    val current = display ?: LibraryDisplaySettings()
    val haptic = LocalHapticController.current
    val motion = InamiMotion.current
    CollectionLayoutPicker(
        title = "Albums tab",
        selected = current.albumsLayout,
        round = false,
        onSelect = { layout -> viewModel.update { it.copy(albumsLayout = layout) } },
    )
    CollectionLayoutPicker(
        title = "Artists tab",
        selected = current.artistsLayout,
        round = true,
        onSelect = { layout -> viewModel.update { it.copy(artistsLayout = layout) } },
    )
    PickerBlock("Artist page", "The look of an artist once you open them.") {
        MotionChoiceGrid(
            options = ArtistPageStyle.entries,
            selected = current.artistPageStyle,
            label = { it.label },
            description = { it.description },
            preview = { style, modifier -> ArtistStylePreview(style, modifier) },
            onSelect = { style ->
                haptic.toggleSwitch()
                viewModel.update { it.copy(artistPageStyle = style) }
            },
            previewHeight = 96.dp,
        )
    }
    AnimatedVisibility(
        visible = current.artistPageStyle == ArtistPageStyle.APPLE,
        enter = fadeIn(motion.effects()) + expandVertically(motion.spatial()),
        exit = fadeOut(motion.fastEffects()) + shrinkVertically(motion.spatial()),
    ) {
        SwitchRow(
            title = "Artist logos",
            subtitle = "Show the artist's logo or signature over their photo when one can be found online.",
            checked = current.artistLogos,
            enabled = display != null,
            onCheckedChange = { enabled -> viewModel.update { it.copy(artistLogos = enabled) } },
        )
    }
}

@Composable
private fun CollectionLayoutPicker(
    title: String,
    selected: CollectionLayout,
    round: Boolean,
    onSelect: (CollectionLayout) -> Unit,
) {
    val haptic = LocalHapticController.current
    PickerBlock(title, null) {
        MotionChoiceGrid(
            options = CollectionLayout.entries,
            selected = selected,
            label = { it.label },
            description = { it.description },
            preview = { layout, modifier -> CollectionLayoutPreview(layout, round, modifier) },
            onSelect = { layout ->
                haptic.toggleSwitch()
                onSelect(layout)
            },
            previewHeight = 64.dp,
        )
    }
}

@Composable
private fun PickerBlock(title: String, description: String?, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            if (description != null) {
                Text(description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        content()
    }
}

@Composable
private fun PlaylistStylePreview(style: PlaylistScreenStyle, modifier: Modifier) {
    val colors = PreviewColors.current()
    Box(
        modifier.drawBehind {
            val w = size.width
            val h = size.height
            when (style) {
                PlaylistScreenStyle.CLASSIC -> {
                    val cover = h * 0.42f
                    drawRoundRect(colors.cover, size = Size(cover, cover), cornerRadius = CornerRadius(cover * 0.18f))
                    bar(colors.ink, cover + w * 0.08f, cover * 0.3f, w * 0.38f, h * 0.07f)
                    bar(colors.faint, cover + w * 0.08f, cover * 0.58f, w * 0.26f, h * 0.06f)
                    bar(colors.accent, 0f, cover + h * 0.08f, w * 0.48f, h * 0.1f)
                    bar(colors.faint, w * 0.52f, cover + h * 0.08f, w * 0.48f, h * 0.1f)
                    trackLines(colors, top = cover + h * 0.26f, numbered = true, covers = false)
                }
                PlaylistScreenStyle.POSTER -> {
                    val hero = h * 0.56f
                    drawRect(
                        Brush.verticalGradient(0f to colors.cover, 0.7f to colors.cover, 1f to Color.Transparent, endY = hero),
                        size = Size(w, hero),
                    )
                    bar(colors.ink, w * 0.06f, hero * 0.7f, w * 0.5f, h * 0.09f)
                    drawCircle(colors.faint, radius = h * 0.06f, center = Offset(w * 0.68f, hero + h * 0.06f))
                    bar(colors.accent, w * 0.76f, hero, w * 0.22f, h * 0.12f)
                    trackLines(colors, top = hero + h * 0.2f, numbered = true, covers = true)
                }
            }
        },
    )
}

@Composable
private fun CollectionLayoutPreview(layout: CollectionLayout, round: Boolean, modifier: Modifier) {
    val colors = PreviewColors.current()
    Box(
        modifier.drawBehind {
            val w = size.width
            val h = size.height
            fun art(x: Float, y: Float, side: Float) {
                if (round) {
                    drawCircle(colors.cover, radius = side / 2f, center = Offset(x + side / 2f, y + side / 2f))
                } else {
                    drawRoundRect(colors.cover, Offset(x, y), Size(side, side), CornerRadius(side * 0.2f))
                }
            }
            when (layout) {
                CollectionLayout.LIST -> repeat(3) { row ->
                    val y = row * h / 3f + h * 0.04f
                    val side = h / 3f - h * 0.1f
                    art(0f, y, side)
                    bar(colors.ink, side + w * 0.06f, y + side * 0.15f, w * 0.5f, side * 0.3f)
                    bar(colors.faint, side + w * 0.06f, y + side * 0.6f, w * 0.32f, side * 0.25f)
                }
                CollectionLayout.CARDS -> repeat(2) { row ->
                    val y = row * h / 2f
                    val cardHeight = h / 2f - h * 0.05f
                    drawRoundRect(colors.card, Offset(0f, y), Size(w, cardHeight), CornerRadius(cardHeight * 0.3f))
                    val side = cardHeight * 0.7f
                    art(cardHeight * 0.15f, y + cardHeight * 0.15f, side)
                    bar(colors.ink, side + cardHeight * 0.4f, y + cardHeight * 0.3f, w * 0.42f, cardHeight * 0.18f)
                    bar(colors.faint, side + cardHeight * 0.4f, y + cardHeight * 0.58f, w * 0.26f, cardHeight * 0.14f)
                }
                CollectionLayout.GRID -> gridOf(columns = 2, w = w, h = h, ::art)
                CollectionLayout.COMPACT_GRID -> gridOf(columns = 3, w = w, h = h, ::art)
            }
        },
    )
}

@Composable
private fun ArtistStylePreview(style: ArtistPageStyle, modifier: Modifier) {
    val colors = PreviewColors.current()
    Box(
        modifier.drawBehind {
            val w = size.width
            val h = size.height
            when (style) {
                ArtistPageStyle.MATERIAL -> {
                    drawRoundRect(colors.wash, size = Size(w, h * 0.6f), cornerRadius = CornerRadius(h * 0.14f))
                    drawCircle(colors.cover, radius = h * 0.18f, center = Offset(w / 2f, h * 0.27f))
                    bar(colors.ink, w * 0.3f, h * 0.48f, w * 0.4f, h * 0.07f)
                    bar(colors.accent, w * 0.32f, h * 0.68f, w * 0.36f, h * 0.12f)
                    bar(colors.faint, 0f, h * 0.88f, w * 0.7f, h * 0.07f)
                }
                ArtistPageStyle.APPLE -> {
                    drawRect(
                        Brush.verticalGradient(0f to colors.cover, 0.75f to colors.cover, 1f to Color.Transparent, endY = h * 0.72f),
                        size = Size(w, h * 0.72f),
                    )
                    bar(Color.White.copy(alpha = 0.9f), w * 0.06f, h * 0.5f, w * 0.46f, h * 0.1f)
                    drawCircle(colors.accent, radius = h * 0.07f, center = Offset(w * 0.88f, h * 0.55f))
                    bar(colors.faint, 0f, h * 0.82f, w * 0.7f, h * 0.07f)
                }
            }
        },
    )
}

private class PreviewColors(
    val cover: Color,
    val ink: Color,
    val faint: Color,
    val accent: Color,
    val wash: Color,
    val card: Color,
) {
    companion object {
        @Composable
        fun current(): PreviewColors {
            val scheme = MaterialTheme.colorScheme
            return PreviewColors(
                cover = scheme.tertiary.copy(alpha = 0.7f),
                ink = scheme.onSurface.copy(alpha = 0.7f),
                faint = scheme.onSurfaceVariant.copy(alpha = 0.35f),
                accent = scheme.primary,
                wash = scheme.primaryContainer,
                card = scheme.surfaceContainerHighest,
            )
        }
    }
}

private fun DrawScope.bar(color: Color, x: Float, y: Float, width: Float, height: Float) {
    drawRoundRect(color, Offset(x, y), Size(width, height), CornerRadius(height / 2f))
}

private fun DrawScope.trackLines(colors: PreviewColors, top: Float, numbered: Boolean, covers: Boolean, dividers: Boolean = false) {
    val w = size.width
    val rowHeight = (size.height - top) / 2f
    repeat(2) { row ->
        val y = top + row * rowHeight
        var x = 0f
        if (numbered) {
            bar(colors.faint, x, y + rowHeight * 0.3f, w * 0.05f, rowHeight * 0.3f)
            x += w * 0.1f
        }
        if (covers) {
            drawRoundRect(colors.cover, Offset(x, y + rowHeight * 0.1f), Size(rowHeight * 0.7f, rowHeight * 0.7f), CornerRadius(rowHeight * 0.15f))
            x += rowHeight * 0.9f
        }
        bar(colors.ink, x, y + rowHeight * 0.28f, w * 0.45f, rowHeight * 0.32f)
        if (dividers && row == 0) drawLine(colors.faint, Offset(0f, y + rowHeight * 0.95f), Offset(w, y + rowHeight * 0.95f), strokeWidth = 1f)
    }
}

private fun gridOf(columns: Int, w: Float, h: Float, art: (Float, Float, Float) -> Unit) {
    val gap = w * 0.04f
    val side = minOf((w - gap * (columns - 1)) / columns, (h - gap) / 2f)
    val rowWidth = side * columns + gap * (columns - 1)
    val start = (w - rowWidth) / 2f
    repeat(2) { row ->
        repeat(columns) { column ->
            art(start + column * (side + gap), row * (side + gap), side)
        }
    }
}
