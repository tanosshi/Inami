@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
)

package com.tanos.inami.feature.shell.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.theme.cardShape
import com.tanos.inami.feature.shell.R
import com.tanos.inami.model.AnimationSpeed
import com.tanos.inami.model.ArtworkPalette
import com.tanos.inami.model.ClassicPlayerColors
import com.tanos.inami.model.DefaultPlayerLayout
import com.tanos.inami.model.ExpressiveLayout
import com.tanos.inami.model.ExpressiveOption
import com.tanos.inami.model.ExpressiveShape
import com.tanos.inami.model.ExpressiveStyle
import com.tanos.inami.model.ExpressiveTone
import com.tanos.inami.model.LyricLinePosition
import com.tanos.inami.model.PlayButtonStyle
import com.tanos.inami.model.PlayerBackdrop
import com.tanos.inami.model.PlayerCoverShape
import com.tanos.inami.model.PlayerCoverStyle
import com.tanos.inami.model.PlayerLookSnapshot
import com.tanos.inami.model.PlayerTitleSize
import com.tanos.inami.model.ProgressBarStyle
import com.tanos.inami.model.UiPreset
import com.tanos.inami.model.usesSeekBarStyle

private val SimpleLyricSizes = setOf(85, 115, 140)

private val SeekBarOrder = listOf(
    ProgressBarStyle.WAVY,
    ProgressBarStyle.CAPSULE,
    ProgressBarStyle.SLIM,
    ProgressBarStyle.ROUNDED,
    ProgressBarStyle.FLAT,
    ProgressBarStyle.SEGMENTED,
    ProgressBarStyle.DOTS,
    ProgressBarStyle.SPLIT_MARKER,
    ProgressBarStyle.WAVEFORM,
    ProgressBarStyle.RIBBON,
)

/** Cover and backdrop, or the lyric line for a lyrics-first player, or the vendor player's own cover option. */
@Composable
internal fun coverGroups(
    look: PlayerLookSnapshot,
    artworkUri: String?,
    palette: ArtworkPalette?,
    onEdit: ((PlayerLookSnapshot) -> PlayerLookSnapshot) -> Unit,
): List<TileGroup> {
    val haptic = LocalHapticController.current
    fun choose(change: (PlayerLookSnapshot) -> PlayerLookSnapshot) {
        haptic.pillTabSwitch()
        onEdit(change)
    }
    val style = look.playerStyle
    return when (look.uiPreset) {
        UiPreset.CLASSIC -> listOf(
            TileGroup(
                label = stringResource(R.string.settings_cover_colour),
                options = listOf(
                    ClassicPlayerColors.ALBUM to "Album",
                    ClassicPlayerColors.NEUTRAL to "Neutral",
                ).map { (value, label) ->
                    TileSpec(
                        label = label,
                        selected = look.classicPlayerStyle.colors == value,
                        apply = {
                            choose { it.copy(classicPlayerStyle = it.classicPlayerStyle.copy(colors = value)) }
                        },
                        art = { ClassicColorsMini(value == ClassicPlayerColors.ALBUM, palette) },
                    )
                },
            ),
            motionGroup(look, ::choose),
        )

        UiPreset.DISCOD -> listOf(
            TileGroup(
                label = stringResource(R.string.settings_cover_while_paused),
                options = listOf(true to "Resting", false to "Full").map { (shrinks, label) ->
                    TileSpec(
                        label = label,
                        selected = look.discodShrinkCoverOnPause == shrinks,
                        apply = { choose { it.copy(discodShrinkCoverOnPause = shrinks) } },
                        art = { PausedCoverMini(shrinks) },
                    )
                },
            ),
            motionGroup(look, ::choose),
        )

        UiPreset.DEFAULT -> buildList {
            val lyricsFirst = look.defaultPlayerLayout == DefaultPlayerLayout.BOTTOM_PREF || look.playerAlwaysShowLyrics
            if (style.isExpressive) {
                addAll(expressiveGroups(look) { change -> choose { it.withExpressive(change) } })
            } else if (lyricsFirst) {
                add(
                    TileGroup(
                        label = stringResource(R.string.settings_lyric_line),
                        options = listOf(
                            LyricLinePosition.ABOVE_TITLE to "Above title",
                            LyricLinePosition.ABOVE_PROGRESS to "Above bar",
                        ).map { (position, label) ->
                            TileSpec(
                                label = label,
                                selected = look.playerShowOneLineLyric && style.lyricLinePosition == position,
                                apply = {
                                    choose {
                                        it.copy(
                                            playerShowOneLineLyric = true,
                                            playerStyle = it.playerStyle.copy(lyricLinePosition = position),
                                        )
                                    }
                                },
                                art = { LyricMini(aboveProgress = position == LyricLinePosition.ABOVE_PROGRESS) },
                            )
                        } + TileSpec(
                            label = stringResource(R.string.settings_hidden),
                            selected = !look.playerShowOneLineLyric,
                            apply = { choose { it.copy(playerShowOneLineLyric = false) } },
                            art = { LyricMini(aboveProgress = false, shown = false) },
                        ),
                    ),
                )
                add(
                    TileGroup(
                        label = stringResource(R.string.settings_lyric_size),
                        enabled = look.playerShowOneLineLyric,
                        note = if (look.playerShowOneLineLyric) null else stringResource(R.string.settings_show_the_line_first),
                        options = listOf(85 to "Small", 115 to "Medium", 140 to "Large").map { (percent, label) ->
                            TileSpec(
                                label = label,
                                selected = look.playerOneLineLyricsFontScalePercent == percent,
                                apply = {
                                    choose {
                                        it.copy(playerOneLineLyricsFontScalePercent = percent)
                                    }
                                },
                                art = { LyricSizeMini(percent) },
                            )
                        } + listOfNotNull(
                            // A size set in Advanced stays visible as its own tile instead of nothing being selected.
                            look.playerOneLineLyricsFontScalePercent.takeIf { it !in SimpleLyricSizes }?.let { percent ->
                                TileSpec(
                                    label = "$percent%",
                                    selected = true,
                                    apply = {},
                                    art = { LyricSizeMini(percent) },
                                )
                            },
                        ),
                    ),
                )
            } else {
                add(
                    TileGroup(
                        label = stringResource(R.string.settings_cover),
                        options = listOf(
                            PlayerCoverStyle.CARD to "Card",
                            PlayerCoverStyle.FULL_BLEED to "Edge to edge",
                        ).map { (cover, label) ->
                            TileSpec(
                                label = label,
                                selected = style.coverStyle == cover,
                                apply = {
                                    choose {
                                        it.copy(playerStyle = it.playerStyle.copy(coverStyle = cover))
                                    }
                                },
                                art = { CoverMini(edge = cover == PlayerCoverStyle.FULL_BLEED, artworkUri = artworkUri) },
                            )
                        },
                    ),
                )
                val card = style.coverStyle == PlayerCoverStyle.CARD
                add(
                    TileGroup(
                        label = stringResource(R.string.settings_shape),
                        enabled = card,
                        note = if (card) null else stringResource(R.string.settings_card_covers_only),
                        options = PlayerCoverShape.entries.map { shape ->
                            TileSpec(
                                label = when (shape) {
                                    PlayerCoverShape.ROUNDED -> stringResource(R.string.settings_rounded)
                                    PlayerCoverShape.SQUARE -> stringResource(R.string.settings_square)
                                    PlayerCoverShape.CIRCLE -> stringResource(R.string.settings_circle)
                                },
                                selected = style.coverShape == shape,
                                apply = {
                                    choose {
                                        it.copy(playerStyle = it.playerStyle.copy(coverShape = shape))
                                    }
                                },
                                art = { ShapeMini(shape, artworkUri) },
                            )
                        },
                    ),
                )
            }
            add(
                TileGroup(
                    label = stringResource(R.string.settings_backdrop),
                    options = PlayerBackdrop.entries.map { backdrop ->
                        TileSpec(
                            label = when (backdrop) {
                                PlayerBackdrop.THEME -> stringResource(R.string.settings_theme)
                                PlayerBackdrop.MESH -> stringResource(R.string.settings_mesh)
                                PlayerBackdrop.BLUR -> stringResource(R.string.settings_blur)
                                PlayerBackdrop.FLUID -> stringResource(R.string.settings_fluid)
                            },
                            selected = style.backdrop == backdrop,
                            apply = { choose { it.copy(playerStyle = it.playerStyle.copy(backdrop = backdrop)) } },
                            art = { BackdropMini(style.copy(backdrop = backdrop), artworkUri, palette) },
                        )
                    },
                ),
            )
        }
    }
}

@Composable
internal fun styleGroups(
    look: PlayerLookSnapshot,
    onEdit: ((PlayerLookSnapshot) -> PlayerLookSnapshot) -> Unit,
): List<TileGroup> {
    val haptic = LocalHapticController.current
    fun choose(change: (PlayerLookSnapshot) -> PlayerLookSnapshot) {
        haptic.pillTabSwitch()
        onEdit(change)
    }
    val barShown = look.usesSeekBarStyle
    val seek = TileGroup(
        label = stringResource(R.string.settings_seek_bar),
        enabled = barShown,
        note = when {
            barShown -> null
            look.playerStyle.expressive.layout == ExpressiveLayout.DIAL -> stringResource(R.string.settings_the_dial_replaces_it)
            else -> stringResource(R.string.settings_the_picture_replaces_it)
        },
        scroll = true,
        options = SeekBarOrder.map { bar ->
            TileSpec(
                label = bar.simpleLabel(),
                selected = look.progressBarStyle == bar,
                apply = { choose { it.copy(progressBarStyle = bar) } },
                art = { SeekMini(bar) },
            )
        },
    )
    if (look.uiPreset != UiPreset.DEFAULT) return listOf(seek)
    return listOf(
        seek,
        if (look.playerStyle.isExpressive) {
            sizeGroup(look) { change -> choose { it.withExpressive(change) } }
        } else {
            TileGroup(
                label = stringResource(R.string.settings_play_button),
                options = PlayButtonStyle.entries.map { button ->
                    TileSpec(
                        label = when (button) {
                            PlayButtonStyle.SHAPE -> stringResource(R.string.settings_shape)
                            PlayButtonStyle.PILL -> stringResource(R.string.settings_pill)
                            PlayButtonStyle.CIRCLE -> stringResource(R.string.settings_circle)
                            PlayButtonStyle.GLYPH -> stringResource(R.string.settings_icon)
                        },
                        selected = look.playerStyle.playButtonStyle == button,
                        apply = {
                            choose {
                                it.copy(playerStyle = it.playerStyle.copy(playButtonStyle = button))
                            }
                        },
                        art = { PlayButtonMini(button) },
                    )
                },
            )
        },
        TileGroup(
            label = stringResource(R.string.settings_title),
            options = PlayerTitleSize.entries.map { size ->
                TileSpec(
                    label = when (size) {
                        PlayerTitleSize.COMPACT -> stringResource(R.string.settings_compact)
                        PlayerTitleSize.REGULAR -> stringResource(R.string.settings_regular)
                        PlayerTitleSize.LARGE -> stringResource(R.string.settings_large)
                    },
                    selected = look.playerStyle.titleSize == size,
                    apply = {
                        choose {
                            it.copy(playerStyle = it.playerStyle.copy(titleSize = size))
                        }
                    },
                    art = { TitleSizeMini(size) },
                )
            },
        ),
    )
}

/** The solid-colour players' own colour, shape and sides. */
@Composable
private fun expressiveGroups(
    look: PlayerLookSnapshot,
    choose: ((ExpressiveStyle) -> ExpressiveStyle) -> Unit,
): List<TileGroup> {
    val style = look.playerStyle.expressive
    val plain = look.playerStyle.backdrop == PlayerBackdrop.THEME
    return buildList {
        add(
            TileGroup(
                label = stringResource(R.string.settings_colour),
                enabled = plain,
                note = if (plain) null else stringResource(R.string.settings_theme_backdrop_only),
                options = ExpressiveTone.entries.map { tone ->
                    TileSpec(tone.label(), style.tone == tone, { choose { it.copy(tone = tone) } }) { ToneArt(style.layout, tone) }
                },
            ),
        )
        if (style.has(ExpressiveOption.SHAPE)) {
            add(
                TileGroup(
                    label = stringResource(R.string.settings_shape),
                    scroll = true,
                    options = ExpressiveShape.entries.map { shape ->
                        TileSpec(shape.label(), style.shape == shape, { choose { it.copy(shape = shape) } }) { ShapeArt(style, shape) }
                    },
                ),
            )
        }
        if (style.has(ExpressiveOption.SIDE)) {
            add(
                TileGroup(
                    label = stringResource(R.string.settings_sides),
                    options = listOf(false to "As designed", true to "Swapped").map { (mirrored, label) ->
                        TileSpec(label, style.mirrored == mirrored, { choose { it.copy(mirrored = mirrored) } }) { SidesMini(mirrored) }
                    },
                ),
            )
        }
    }
}

@Composable
private fun SidesMini(mirrored: Boolean) {
    val colors = MaterialTheme.colorScheme
    Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.CenterVertically) {
        val large: @Composable () -> Unit = { Box(Modifier.weight(2f).fillMaxHeight(0.8f).background(colors.primary, cardShape(6.dp))) }
        if (!mirrored) large()
        Box(Modifier.weight(1f).fillMaxHeight(0.8f).background(colors.tertiary, cardShape(4.dp)))
        if (mirrored) large()
    }
}

@Composable
private fun sizeGroup(look: PlayerLookSnapshot, choose: ((ExpressiveStyle) -> ExpressiveStyle) -> Unit): TileGroup {
    val size = look.playerStyle.expressive.controlSizePercent
    val steps = listOf(80 to "Small", 100 to "Regular", 120 to "Large")
    // A size set in Advanced stays visible as its own tile instead of nothing being selected.
    val own = listOf(size to "$size%").filter { steps.none { (step, _) -> step == size } }
    return TileGroup(
        label = stringResource(R.string.settings_button_size),
        options = (steps + own).map { (percent, label) ->
            TileSpec(label, size == percent, { choose { it.copy(controlSizePercent = percent) } }) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Box(Modifier.fillMaxSize(percent / 150f).background(MaterialTheme.colorScheme.primary, cardShape(10.dp)))
                }
            }
        },
    )
}

/** How a vendor player moves its cover between songs and on pause. */
private fun motionGroup(
    look: PlayerLookSnapshot,
    choose: ((PlayerLookSnapshot) -> PlayerLookSnapshot) -> Unit,
): TileGroup = TileGroup(
    label = "Motion",
    options = listOf(
        AnimationSpeed.FAST to "Brisk",
        AnimationSpeed.SLOW to "Calm",
        AnimationSpeed.NONE to "Off",
    ).map { (speed, label) ->
        TileSpec(
            label = label,
            selected = look.vendorAnimationSpeed == speed,
            apply = { choose { it.copy(vendorAnimationSpeed = speed) } },
            art = { MotionMini(speed) },
        )
    },
)

private fun ProgressBarStyle.simpleLabel(): String = when (this) {
    ProgressBarStyle.WAVY -> "Wavy"
    ProgressBarStyle.CAPSULE -> "Capsule"
    ProgressBarStyle.SLIM -> "Slim"
    ProgressBarStyle.RIBBON -> "Ribbon"
    ProgressBarStyle.FLAT -> "Flat"
    ProgressBarStyle.SEGMENTED -> "Segmented"
    ProgressBarStyle.DOTS -> "Dots"
    ProgressBarStyle.SPLIT_MARKER -> "Split"
    ProgressBarStyle.WAVEFORM -> "Waveform"
    ProgressBarStyle.ROUNDED -> "Rounded"
}
