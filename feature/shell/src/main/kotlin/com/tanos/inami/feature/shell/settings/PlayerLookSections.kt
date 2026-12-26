package com.tanos.inami.feature.shell.settings

import android.os.Build
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.tanos.inami.feature.shell.R
import com.tanos.inami.model.HEADER_SCALE_RANGE
import com.tanos.inami.model.HEADER_WEIGHT_RANGE
import com.tanos.inami.model.LyricLinePosition
import com.tanos.inami.model.MAX_DIM_PERCENT
import com.tanos.inami.model.PLAYER_LYRICS_FONT_SCALE_MAX_PERCENT
import com.tanos.inami.model.PLAYER_LYRICS_FONT_SCALE_MIN_PERCENT
import com.tanos.inami.model.PlayerActionPosition
import com.tanos.inami.model.PlayerBackdrop
import com.tanos.inami.model.PlayerCoverShape
import com.tanos.inami.model.PlayerCoverStyle
import com.tanos.inami.model.PlayerHeaderStyle
import com.tanos.inami.model.PlayerLookSnapshot
import com.tanos.inami.model.PlayerTitleSize

internal val PlayerLookDefaults = PlayerLookSnapshot()

@Composable
internal fun PlayerLookSectionBody(
    section: PlayerLookSection,
    editor: LookEditor,
    onOpenProgressStyles: () -> Unit,
    onJump: (PlayerLookSection) -> Unit,
) {
    when (section) {
        PlayerLookSection.LAYOUT -> LayoutSection(editor, onJump)
        PlayerLookSection.COVER -> CoverSection(editor)
        PlayerLookSection.DETAILS -> DetailsSection(editor, onJump)
        PlayerLookSection.PROGRESS -> ProgressSection(editor, onOpenProgressStyles)
        PlayerLookSection.CONTROLS -> ControlsSection(editor, onJump)
        PlayerLookSection.TOP_BAR -> TopBarSection(editor, onJump)
        PlayerLookSection.BOTTOM -> BottomSection(editor, onJump)
        PlayerLookSection.ACTIONS -> ActionsSection(editor)
        PlayerLookSection.OPTIONS -> Unit
    }
}

@Composable
private fun CoverSection(editor: LookEditor) {
    val look = editor.look
    val style = look.playerStyle
    val modernEffects = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    // The expressive layouts draw the cover their own way; its shape and size are in the Layout section.
    if (!style.isExpressive) LookGroup {
        LookChoice(
            title = stringResource(R.string.settings_cover),
            options = PlayerCoverStyle.entries,
            selected = style.coverStyle,
            label = { if (it == PlayerCoverStyle.CARD) "Card" else "Edge to edge" },
            onSelect = { cover -> editor.commit { it.copy(playerStyle = it.playerStyle.copy(coverStyle = cover)) } },
            supporting = stringResource(R.string.settings_card_keeps_the_artwork_inside_the_page),
            modified = style.coverStyle != PlayerLookDefaults.playerStyle.coverStyle,
            onReset = {
                editor.commit { it.copy(playerStyle = it.playerStyle.copy(coverStyle = PlayerLookDefaults.playerStyle.coverStyle)) }
            },
        )
        LookChoice(
            title = stringResource(R.string.settings_shape),
            options = PlayerCoverShape.entries,
            selected = style.coverShape,
            label = {
                when (it) {
                    PlayerCoverShape.ROUNDED -> "Rounded"
                    PlayerCoverShape.SQUARE -> "Square"
                    PlayerCoverShape.CIRCLE -> "Circle"
                }
            },
            onSelect = { shape -> editor.commit { it.copy(playerStyle = it.playerStyle.copy(coverShape = shape)) } },
            disabledReason = if (style.coverStyle == PlayerCoverStyle.FULL_BLEED) {
                stringResource(R.string.settings_an_edge_to_edge_cover_fills_the)
            } else {
                null
            },
            disabledFix = if (style.coverStyle == PlayerCoverStyle.FULL_BLEED) {
                LookFix(stringResource(R.string.settings_use_a_card_cover)) {
                    editor.commit { it.copy(playerStyle = it.playerStyle.copy(coverStyle = PlayerCoverStyle.CARD)) }
                }
            } else {
                null
            },
            modified = style.coverShape != PlayerLookDefaults.playerStyle.coverShape,
            onReset = {
                editor.commit { it.copy(playerStyle = it.playerStyle.copy(coverShape = PlayerLookDefaults.playerStyle.coverShape)) }
            },
        )
        LookReveal(style.coverStyle == PlayerCoverStyle.FULL_BLEED) {
            LookSlider(
                title = stringResource(R.string.settings_cover_fade),
                value = style.coverFadePercent,
                range = 10..80,
                defaultValue = PlayerLookDefaults.playerStyle.coverFadePercent,
                valueLabel = { "$it%" },
                onPreview = { v -> editor.draft { it.copy(playerStyle = it.playerStyle.copy(coverFadePercent = v)) } },
                onCommit = { v -> editor.commit { it.copy(playerStyle = it.playerStyle.copy(coverFadePercent = v)) } },
            )
        }
    }
    CoverSpinGroup(editor)
    LookGroup {
        LookChoice(
            title = stringResource(R.string.settings_background),
            options = PlayerBackdrop.entries,
            selected = style.backdrop,
            label = { it.label() },
            onSelect = { backdrop -> editor.commit { it.copy(playerStyle = it.playerStyle.copy(backdrop = backdrop)) } },
            supporting = style.backdrop.hint(),
            modified = style.backdrop != PlayerLookDefaults.playerStyle.backdrop,
            onReset = {
                editor.commit { it.copy(playerStyle = it.playerStyle.copy(backdrop = PlayerLookDefaults.playerStyle.backdrop)) }
            },
        )
        LookReveal(style.backdrop == PlayerBackdrop.BLUR || style.backdrop == PlayerBackdrop.FLUID) {
            LookSlider(
                title = stringResource(R.string.settings_blur),
                value = style.blurPercent,
                range = 0..100,
                steps = 9,
                defaultValue = PlayerLookDefaults.playerStyle.blurPercent,
                valueLabel = { "$it%" },
                onPreview = { v -> editor.draft { it.copy(playerStyle = it.playerStyle.copy(blurPercent = v)) } },
                onCommit = { v -> editor.commit { it.copy(playerStyle = it.playerStyle.copy(blurPercent = v)) } },
            )
        }
        LookReveal(style.backdrop != PlayerBackdrop.THEME) {
            LookSlider(
                title = stringResource(R.string.settings_dim),
                value = style.dimPercent,
                range = 0..MAX_DIM_PERCENT,
                defaultValue = PlayerLookDefaults.playerStyle.dimPercent,
                valueLabel = { "$it%" },
                onPreview = { v -> editor.draft { it.copy(playerStyle = it.playerStyle.copy(dimPercent = v)) } },
                onCommit = { v -> editor.commit { it.copy(playerStyle = it.playerStyle.copy(dimPercent = v)) } },
            )
        }
        LookReveal(style.backdrop == PlayerBackdrop.FLUID) {
            LookSwitch(
                title = stringResource(R.string.settings_flowing_motion),
                supporting = stringResource(R.string.settings_keeps_the_background_moving_while_music),
                checked = style.animatedBackdrop && modernEffects,
                onCheckedChange = { on -> editor.commit { it.copy(playerStyle = it.playerStyle.copy(animatedBackdrop = on)) } },
                enabled = modernEffects,
                disabledReason = if (modernEffects) null else stringResource(R.string.settings_needs_android_12),
                modified = style.animatedBackdrop != PlayerLookDefaults.playerStyle.animatedBackdrop,
                onReset = {
                    editor.commit {
                        it.copy(playerStyle = it.playerStyle.copy(animatedBackdrop = PlayerLookDefaults.playerStyle.animatedBackdrop))
                    }
                },
            )
        }
    }
    LookGroup {
        LookSwitch(
            title = stringResource(R.string.settings_tap_cover_for_lyrics),
            supporting = stringResource(R.string.settings_swap_the_artwork_for_synced_lyrics),
            checked = look.playerArtworkTapShowsLyrics,
            onCheckedChange = { on -> editor.commit { it.copy(playerArtworkTapShowsLyrics = on) } },
            modified = look.playerArtworkTapShowsLyrics != PlayerLookDefaults.playerArtworkTapShowsLyrics,
            onReset = { editor.commit { it.copy(playerArtworkTapShowsLyrics = PlayerLookDefaults.playerArtworkTapShowsLyrics) } },
        )
        LookSwitch(
            title = stringResource(R.string.settings_start_with_lyrics),
            supporting = stringResource(R.string.settings_open_the_player_on_lyrics_instead_of),
            checked = look.playerAlwaysShowLyrics,
            onCheckedChange = { on -> editor.commit { it.copy(playerAlwaysShowLyrics = on) } },
            modified = look.playerAlwaysShowLyrics != PlayerLookDefaults.playerAlwaysShowLyrics,
            onReset = { editor.commit { it.copy(playerAlwaysShowLyrics = PlayerLookDefaults.playerAlwaysShowLyrics) } },
        )
    }
}

@Composable
private fun DetailsSection(editor: LookEditor, onJump: (PlayerLookSection) -> Unit) {
    val look = editor.look
    val style = look.playerStyle
    LookGroup {
        LookChoice(
            title = stringResource(R.string.settings_title_size),
            options = PlayerTitleSize.entries,
            selected = style.titleSize,
            label = {
                when (it) {
                    PlayerTitleSize.COMPACT -> "Compact"
                    PlayerTitleSize.REGULAR -> "Regular"
                    PlayerTitleSize.LARGE -> "Large"
                }
            },
            onSelect = { size -> editor.commit { it.copy(playerStyle = it.playerStyle.copy(titleSize = size)) } },
            modified = style.titleSize != PlayerLookDefaults.playerStyle.titleSize,
            onReset = {
                editor.commit { it.copy(playerStyle = it.playerStyle.copy(titleSize = PlayerLookDefaults.playerStyle.titleSize)) }
            },
        )
        LookSwitch(
            title = stringResource(R.string.settings_scroll_long_titles),
            supporting = stringResource(R.string.settings_one_line_that_glides_instead_of_wrapping),
            checked = style.marqueeTitle,
            onCheckedChange = { on -> editor.commit { it.copy(playerStyle = it.playerStyle.copy(marqueeTitle = on)) } },
            modified = style.marqueeTitle != PlayerLookDefaults.playerStyle.marqueeTitle,
            onReset = {
                editor.commit { it.copy(playerStyle = it.playerStyle.copy(marqueeTitle = PlayerLookDefaults.playerStyle.marqueeTitle)) }
            },
        )
        LookSwitch(
            title = stringResource(R.string.settings_center_title_and_artist),
            supporting = null,
            checked = look.playerCenterTrackInfo,
            onCheckedChange = { on -> editor.commit { it.copy(playerCenterTrackInfo = on) } },
            modified = look.playerCenterTrackInfo != PlayerLookDefaults.playerCenterTrackInfo,
            onReset = { editor.commit { it.copy(playerCenterTrackInfo = PlayerLookDefaults.playerCenterTrackInfo) } },
        )
        LookSwitch(
            title = stringResource(R.string.settings_one_line_lyric),
            supporting = stringResource(R.string.settings_shows_the_current_line_while_artwork_is),
            checked = look.playerShowOneLineLyric,
            onCheckedChange = { on -> editor.commit { it.copy(playerShowOneLineLyric = on) } },
            modified = look.playerShowOneLineLyric != PlayerLookDefaults.playerShowOneLineLyric,
            onReset = { editor.commit { it.copy(playerShowOneLineLyric = PlayerLookDefaults.playerShowOneLineLyric) } },
        )
        LookReveal(look.playerShowOneLineLyric) {
            LookChoice(
                title = stringResource(R.string.settings_lyric_line_position),
                options = LyricLinePosition.entries,
                selected = style.lyricLinePosition,
                label = {
                    when (it) {
                        LyricLinePosition.ABOVE_TITLE -> "Above title"
                        LyricLinePosition.ABOVE_PROGRESS -> "Above progress bar"
                    }
                },
                onSelect = { position ->
                    editor.commit { it.copy(playerStyle = it.playerStyle.copy(lyricLinePosition = position)) }
                },
                modified = style.lyricLinePosition != PlayerLookDefaults.playerStyle.lyricLinePosition,
                onReset = {
                    editor.commit {
                        it.copy(playerStyle = it.playerStyle.copy(lyricLinePosition = PlayerLookDefaults.playerStyle.lyricLinePosition))
                    }
                },
            )
            LookSlider(
                title = stringResource(R.string.settings_lyric_line_size),
                value = look.playerOneLineLyricsFontScalePercent,
                range = PLAYER_LYRICS_FONT_SCALE_MIN_PERCENT..PLAYER_LYRICS_FONT_SCALE_MAX_PERCENT,
                defaultValue = PlayerLookDefaults.playerOneLineLyricsFontScalePercent,
                valueLabel = { "$it%" },
                onPreview = { v -> editor.draft { it.copy(playerOneLineLyricsFontScalePercent = v) } },
                onCommit = { v -> editor.commit { it.copy(playerOneLineLyricsFontScalePercent = v) } },
            )
        }
        LookSwitch(
            title = stringResource(R.string.settings_section_separator),
            supporting = stringResource(R.string.settings_divider_under_the_track_details),
            checked = look.playerShowSectionSeparator,
            onCheckedChange = { on -> editor.commit { it.copy(playerShowSectionSeparator = on) } },
            modified = look.playerShowSectionSeparator != PlayerLookDefaults.playerShowSectionSeparator,
            onReset = { editor.commit { it.copy(playerShowSectionSeparator = PlayerLookDefaults.playerShowSectionSeparator) } },
        )
    }
    LookGroup {
        LookChoice(
            title = stringResource(R.string.settings_header),
            options = PlayerHeaderStyle.entries,
            selected = style.header,
            label = {
                when (it) {
                    PlayerHeaderStyle.NONE -> "None"
                    PlayerHeaderStyle.NOW_PLAYING -> "Now playing"
                    PlayerHeaderStyle.PLAYING_FROM -> "Playing from"
                    PlayerHeaderStyle.NAME_ONLY -> "Name only"
                }
            },
            onSelect = { header -> editor.commit { it.copy(playerStyle = it.playerStyle.copy(header = header)) } },
            supporting = if (style.header == PlayerHeaderStyle.NAME_ONLY) {
                stringResource(R.string.settings_just_the_album_or_the_artist_when)
            } else {
                stringResource(R.string.settings_the_small_line_above_the_artwork)
            },
            modified = style.header != PlayerLookDefaults.playerStyle.header,
            onReset = {
                editor.commit { it.copy(playerStyle = it.playerStyle.copy(header = PlayerLookDefaults.playerStyle.header)) }
            },
        )
        LookReveal(style.header != PlayerHeaderStyle.NONE) {
            LookSlider(
                title = stringResource(R.string.settings_header_size),
                value = style.headerScalePercent,
                range = HEADER_SCALE_RANGE,
                defaultValue = PlayerLookDefaults.playerStyle.headerScalePercent,
                valueLabel = { "$it%" },
                onPreview = { v -> editor.draft { it.copy(playerStyle = it.playerStyle.copy(headerScalePercent = v)) } },
                onCommit = { v -> editor.commit { it.copy(playerStyle = it.playerStyle.copy(headerScalePercent = v)) } },
            )
            LookSlider(
                title = stringResource(R.string.settings_header_weight),
                value = style.headerWeight,
                range = HEADER_WEIGHT_RANGE,
                steps = HEADER_WEIGHT_RANGE.last - HEADER_WEIGHT_RANGE.first - 1,
                defaultValue = PlayerLookDefaults.playerStyle.headerWeight,
                valueLabel = ::headerWeightLabel,
                onPreview = { v -> editor.draft { it.copy(playerStyle = it.playerStyle.copy(headerWeight = v)) } },
                onCommit = { v -> editor.commit { it.copy(playerStyle = it.playerStyle.copy(headerWeight = v)) } },
            )
        }
    }
    LookPlacedActions(
        title = stringResource(R.string.settings_beside_the_title),
        actions = look.actionsAt(PlayerActionPosition.TRACK_INFO_START) + look.actionsAt(PlayerActionPosition.TRACK_INFO),
        onOpenActions = { onJump(PlayerLookSection.ACTIONS) },
    )
}

private fun headerWeightLabel(step: Int): String = when (step) {
    0 -> "Look's own"
    1 -> "Thin"
    2 -> "Extra light"
    3 -> "Light"
    4 -> "Regular"
    5 -> "Medium"
    6 -> "Semibold"
    7 -> "Bold"
    8 -> "Extra bold"
    else -> "Black"
}
