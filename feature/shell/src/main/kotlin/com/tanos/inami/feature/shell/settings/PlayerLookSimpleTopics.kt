@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
)

package com.tanos.inami.feature.shell.settings

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Comment
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.Speaker
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Waves
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.carousel.HorizontalMultiBrowseCarousel
import androidx.compose.material3.carousel.rememberCarouselState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.tanos.inami.data.toggle
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.health.FeatureLine
import com.tanos.inami.designsystem.health.LocalFeatureHealth
import com.tanos.inami.designsystem.health.rememberFeatureStatus
import com.tanos.inami.designsystem.health.thumbIcon
import com.tanos.inami.designsystem.theme.badgeShape
import com.tanos.inami.designsystem.theme.cardShape
import com.tanos.inami.designsystem.theme.cardShapes
import com.tanos.inami.feature.player.PlayerPreviewTarget
import com.tanos.inami.feature.shell.R
import com.tanos.inami.model.AnimationSpeed
import com.tanos.inami.model.ArtworkPalette
import com.tanos.inami.model.ClassicPlayerColors
import com.tanos.inami.model.DefaultPlayerLayout
import com.tanos.inami.model.FeatureId
import com.tanos.inami.model.LyricLinePosition
import com.tanos.inami.model.PlayButtonStyle
import com.tanos.inami.model.PlayerActionPosition
import com.tanos.inami.model.PlayerBackdrop
import com.tanos.inami.model.PlayerCoverShape
import com.tanos.inami.model.PlayerCoverStyle
import com.tanos.inami.model.PlayerLookSnapshot
import com.tanos.inami.model.PlayerTitleSize
import com.tanos.inami.model.ProgressBarStyle
import com.tanos.inami.model.UiPreset
import com.tanos.inami.provider.ProviderCapability
import com.tanos.inami.provider.ui.LocalProviders

private val LookCardWidth = 140.dp
private val LookCardMaxWidth = 320.dp
private const val LookCardMaxShare = 0.62f
private val SimpleLyricSizes = setOf(85, 115, 140)
private val LookCardCorner = 16.dp
private val LookCardSelectedCorner = 8.dp
private val LookCardPadding = 6.dp

private val TileCorner = 20.dp
private val TileSelectedCorner = 12.dp
private val TilePressedCorner = 8.dp
private val TileMinHeight = 56.dp
private val TileMaxHeight = 76.dp
private val TileRoomyHeight = 96.dp
private val GroupHeaderHeight = 20.dp
private val GroupGap = 12.dp
private val TileGap = 8.dp
private val TileRowBleed = 16.dp

private const val DisabledAlpha = 0.38f

@Composable
internal fun LookTopic(
    choices: List<LookChoice>,
    chosenKey: String,
    thumbs: Map<String, LookStill>,
    compact: Boolean,
    onSelect: (LookChoice) -> Unit,
) {
    val chosen = choices.firstOrNull { it.key == chosenKey }
    val reference = playerReferenceSize()
    Column(Modifier.fillMaxSize()) {
        BoxWithConstraints(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
            val labelHeight = 20.dp
            val aspect = reference.width / reference.height
            val roomHeight = (maxHeight - 16.dp).coerceIn(140.dp, 318.dp)
            val roomImageHeight = (roomHeight - labelHeight - LookCardPadding * 3).coerceAtLeast(70.dp)
            // Stills keep the device's own shape: narrow cards on a phone, wide ones on a landscape tablet.
            val cardWidth = (roomImageHeight * aspect + LookCardPadding * 2)
                .coerceIn(LookCardWidth, minOf(maxWidth * LookCardMaxShare, LookCardMaxWidth))
            val imageWidth = minOf(cardWidth - LookCardPadding * 2, roomImageHeight * aspect)
            val imageHeight = minOf(roomImageHeight, imageWidth / aspect)
            val cardHeight = imageHeight + labelHeight + LookCardPadding * 3
            val chosenIndex = choices.indexOfFirst { it.key == chosenKey }
            val state = rememberCarouselState(initialItem = maxOf(0, chosenIndex - 1)) { choices.size }
            var tappedKey by remember { mutableStateOf<String?>(null) }
            LaunchedEffect(chosenKey) {
                val index = choices.indexOfFirst { it.key == chosenKey }
                if (index >= 0 && chosenKey != tappedKey) state.animateScrollToItem(maxOf(0, index - 1))
            }
            HorizontalMultiBrowseCarousel(
                state = state,
                preferredItemWidth = cardWidth,
                itemSpacing = 8.dp,
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp),
                modifier = Modifier.fillMaxWidth().height(cardHeight + 16.dp).padding(vertical = 8.dp),
            ) { index ->
                choices.getOrNull(index)?.let { choice ->
                    LookCard(
                        choice = choice,
                        position = "${index + 1} of ${choices.size}",
                        selected = choice.key == chosenKey,
                        cardWidth = cardWidth,
                        imageWidth = imageWidth,
                        imageHeight = imageHeight,
                        labelHeight = labelHeight,
                        still = thumbs[choice.key],
                        onClick = {
                            tappedKey = choice.key
                            onSelect(choice)
                        },
                    )
                }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                chosen?.caption() ?: stringResource(R.string.settings_pick_a_look_to_start_from),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = if (compact) 1 else 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Text(
                "${choices.size} looks",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

private fun LookChoice.caption(): String = when (kind) {
    LookKind.BUILT_IN -> preset?.description.orEmpty()
    LookKind.SAVED -> "Saved by you. Save again to keep new changes in it."
    LookKind.CUSTOM -> "Your own mix, kept while you try the others."
}

@Composable
private fun LookCard(
    choice: LookChoice,
    position: String,
    selected: Boolean,
    cardWidth: Dp,
    imageWidth: Dp,
    imageHeight: Dp,
    labelHeight: Dp,
    still: LookStill?,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val motion = InamiMotion.current
    val colors = MaterialTheme.colorScheme
    val corner by animateDpAsState(
        if (selected) LookCardSelectedCorner else LookCardCorner,
        motion.spatial(),
        label = "lookCardCorner",
    )
    val container by animateColorAsState(
        if (selected) colors.secondaryContainer else colors.surfaceContainerHigh,
        motion.effects(),
        label = "lookCardColor",
    )
    val checkScale by animateFloatAsState(if (selected) 1f else 0f, motion.spatial(), label = "lookCardCheck")
    Surface(
        onClick = onClick,
        shape = cardShape(corner),
        color = container,
        modifier = modifier
            .width(cardWidth)
            .fillMaxHeight()
            .semantics {
                role = Role.RadioButton
                this.selected = selected
                contentDescription = "${choice.label}, look $position"
            },
    ) {
        Column(
            modifier = Modifier.fillMaxSize().padding(LookCardPadding),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Box(
                modifier = Modifier
                    .width(imageWidth)
                    .height(imageHeight)
                    .clip(cardShape((corner - LookCardPadding).coerceAtLeast(4.dp)))
                    .background(colors.surfaceContainerLowest),
                contentAlignment = Alignment.Center,
            ) {
                AnimatedContent(
                    targetState = still,
                    contentKey = { it?.bitmap },
                    transitionSpec = { fadeIn(motion.effects()) togetherWith fadeOut(motion.fastEffects()) },
                    label = "lookStill",
                    modifier = Modifier.fillMaxSize(),
                ) { shown ->
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        val bitmap = shown?.bitmap
                        when {
                            bitmap != null -> Image(
                                bitmap = bitmap,
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )

                            shown == null -> LoadingIndicator(Modifier.size(32.dp))
                            else -> Icon(
                                Icons.Rounded.Palette,
                                contentDescription = null,
                                tint = colors.onSurfaceVariant,
                            )
                        }
                    }
                }
                if (checkScale > 0f) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(6.dp)
                            .size(24.dp)
                            .graphicsLayer {
                                scaleX = checkScale
                                scaleY = checkScale
                            }
                            .clip(badgeShape)
                            .background(colors.primary),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            Icons.Rounded.Check,
                            contentDescription = null,
                            tint = colors.onPrimary,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }
            Spacer(Modifier.height(LookCardPadding))
            Row(
                modifier = Modifier.heightIn(min = labelHeight).padding(horizontal = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
            ) {
                val ink = if (selected) colors.onSecondaryContainer else colors.onSurface
                if (choice.kind == LookKind.SAVED) {
                    Icon(Icons.Rounded.Bookmark, contentDescription = null, tint = ink, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(2.dp))
                }
                Text(
                    choice.label,
                    style = if (selected) {
                        MaterialTheme.typography.labelLargeEmphasized
                    } else {
                        MaterialTheme.typography.labelLarge
                    },
                    color = ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

/** One picture choice. [apply] runs only when the option is not already the one in use. */
internal data class TileSpec(
    val label: String,
    val selected: Boolean,
    val apply: () -> Unit,
    val art: @Composable () -> Unit,
)

/**
 * A row of picture choices under a label; [note] explains why a disabled row cannot be used now.
 * A [scroll] row keeps tiles at a fixed width and swipes sideways instead of squeezing every option in.
 */
internal data class TileGroup(
    val label: String,
    val options: List<TileSpec>,
    val enabled: Boolean = true,
    val note: String? = null,
    val scroll: Boolean = false,
)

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

@Composable
internal fun OptionGroups(
    groups: List<TileGroup>,
    compact: Boolean,
    footer: (@Composable () -> Unit)? = null,
) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val count = groups.size.coerceAtLeast(1)
        val labels = (GroupHeaderHeight + 6.dp) * count
        val tileHeight = ((maxHeight - 20.dp - labels - GroupGap * (count - 1)) / count)
            .coerceIn(TileMinHeight, if (compact) 64.dp else if (count <= 2) TileRoomyHeight else TileMaxHeight)
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(GroupGap),
        ) {
            groups.forEach { group ->
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth().heightIn(min = GroupHeaderHeight),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            group.label,
                            style = MaterialTheme.typography.labelLargeEmphasized,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            modifier = Modifier.weight(1f),
                        )
                        group.note?.let { note ->
                            Text(
                                note,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    if (group.scroll) {
                        ScrollingTiles(group = group, height = tileHeight)
                    } else {
                        Row(horizontalArrangement = Arrangement.spacedBy(TileGap)) {
                            group.options.forEach { option ->
                                OptionTile(
                                    option = option,
                                    enabled = group.enabled,
                                    height = tileHeight,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }
                }
            }
            footer?.invoke()
        }
    }
}

@Composable
private fun ScrollingTiles(group: TileGroup, height: Dp) {
    val selected = group.options.indexOfFirst { it.selected }
    val state = rememberLazyListState(initialFirstVisibleItemIndex = (selected - 1).coerceAtLeast(0))
    LaunchedEffect(selected) {
        if (selected < 0) return@LaunchedEffect
        val info = state.layoutInfo
        val inView = info.visibleItemsInfo.any {
            it.index == selected && it.offset >= 0 && it.offset + it.size <= info.viewportEndOffset
        }
        if (!inView) state.animateScrollToItem((selected - 1).coerceAtLeast(0))
    }
    BoxWithConstraints(
        Modifier
            .fillMaxWidth()
            .layout { measurable, constraints ->
                val bleed = TileRowBleed.roundToPx()
                val width = constraints.maxWidth + bleed * 2
                val placeable = measurable.measure(constraints.copy(minWidth = width, maxWidth = width))
                layout(constraints.maxWidth, placeable.height) { placeable.place(-bleed, 0) }
            },
    ) {
        val tileWidth = (maxWidth - TileRowBleed - TileGap * 3) / 3.4f
        LazyRow(
            state = state,
            contentPadding = PaddingValues(horizontal = TileRowBleed),
            horizontalArrangement = Arrangement.spacedBy(TileGap),
            modifier = Modifier.fillMaxWidth(),
        ) {
            items(group.options, key = { it.label }) { option ->
                OptionTile(
                    option = option,
                    enabled = group.enabled,
                    height = height,
                    modifier = Modifier.width(tileWidth),
                )
            }
        }
    }
}

@Composable
private fun OptionTile(
    option: TileSpec,
    enabled: Boolean,
    height: Dp,
    modifier: Modifier = Modifier,
) {
    val motion = InamiMotion.current
    val colors = MaterialTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val corner by animateDpAsState(
        when {
            pressed -> TilePressedCorner
            option.selected -> TileSelectedCorner
            else -> TileCorner
        },
        motion.fastSpatial(),
        label = "tileCorner",
    )
    val container by animateColorAsState(
        if (option.selected) colors.secondaryContainer else colors.surfaceContainerHigh,
        motion.effects(),
        label = "tileColor",
    )
    val ink by animateColorAsState(
        if (option.selected) colors.onSecondaryContainer else colors.onSurface,
        motion.effects(),
        label = "tileInk",
    )
    val artSide = (height - 38.dp).coerceIn(18.dp, 48.dp)
    Surface(
        onClick = { if (!option.selected) option.apply() },
        enabled = enabled,
        shape = cardShape(corner),
        color = container,
        contentColor = ink,
        interactionSource = interaction,
        modifier = modifier
            .height(height)
            .graphicsLayer { alpha = if (enabled) 1f else DisabledAlpha }
            .semantics {
                role = Role.RadioButton
                selected = option.selected
                if (!enabled) stateDescription = "Unavailable"
            },
    ) {
        Column(
            modifier = Modifier.fillMaxSize().padding(horizontal = 4.dp, vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
        ) {
            Box(Modifier.size(artSide), contentAlignment = Alignment.Center) { option.art() }
            Text(
                option.label,
                style = if (option.selected) {
                    MaterialTheme.typography.labelMediumEmphasized
                } else {
                    MaterialTheme.typography.labelMedium
                },
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
internal fun AdvancedHint(onOpenAdvanced: () -> Unit) {
    val haptic = LocalHapticController.current
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        TextButton(
            onClick = {
                haptic.quickClick()
                onOpenAdvanced()
            },
            modifier = Modifier.heightIn(min = 48.dp),
        ) {
            Icon(Icons.Rounded.Tune, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
            Spacer(Modifier.width(ButtonDefaults.IconSpacing))
            Text(stringResource(R.string.settings_fine_tune_every_part_in_advanced))
        }
    }
}

/** Cover and backdrop, or the lyric line for a lyrics-first player, or the vendor player's own cover option. */
@Composable
internal fun coverGroups(
    look: PlayerLookSnapshot,
    artworkUri: String?,
    palette: ArtworkPalette?,
    onEdit: ((PlayerLookSnapshot) -> PlayerLookSnapshot) -> Unit,
    onRing: (PlayerPreviewTarget?) -> Unit,
): List<TileGroup> {
    val haptic = LocalHapticController.current
    fun choose(target: PlayerPreviewTarget?, change: (PlayerLookSnapshot) -> PlayerLookSnapshot) {
        haptic.pillTabSwitch()
        onEdit(change)
        onRing(target)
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
                            choose(null) { it.copy(classicPlayerStyle = it.classicPlayerStyle.copy(colors = value)) }
                        },
                        art = { ClassicColorsMini(value == ClassicPlayerColors.ALBUM, palette) },
                    )
                },
            ),
            motionGroup(look) { change -> choose(null, change) },
        )

        UiPreset.DISCOD -> listOf(
            TileGroup(
                label = stringResource(R.string.settings_cover_while_paused),
                options = listOf(true to "Resting", false to "Full").map { (shrinks, label) ->
                    TileSpec(
                        label = label,
                        selected = look.discodShrinkCoverOnPause == shrinks,
                        apply = { choose(PlayerPreviewTarget.COVER) { it.copy(discodShrinkCoverOnPause = shrinks) } },
                        art = { PausedCoverMini(shrinks) },
                    )
                },
            ),
            motionGroup(look) { change -> choose(PlayerPreviewTarget.COVER, change) },
        )

        UiPreset.DEFAULT -> buildList {
            val lyricsFirst = look.defaultPlayerLayout == DefaultPlayerLayout.BOTTOM_PREF || look.playerAlwaysShowLyrics
            if (lyricsFirst) {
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
                                    choose(PlayerPreviewTarget.LYRIC) {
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
                            apply = { choose(null) { it.copy(playerShowOneLineLyric = false) } },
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
                                    choose(PlayerPreviewTarget.LYRIC) {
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
                                    choose(PlayerPreviewTarget.COVER) {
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
                                    choose(PlayerPreviewTarget.COVER) {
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
                            apply = { choose(null) { it.copy(playerStyle = it.playerStyle.copy(backdrop = backdrop)) } },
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
    onRing: (PlayerPreviewTarget?) -> Unit,
): List<TileGroup> {
    val haptic = LocalHapticController.current
    fun choose(target: PlayerPreviewTarget?, change: (PlayerLookSnapshot) -> PlayerLookSnapshot) {
        haptic.pillTabSwitch()
        onEdit(change)
        onRing(target)
    }
    val seek = TileGroup(
        label = stringResource(R.string.settings_seek_bar),
        scroll = true,
        options = SeekBarOrder.map { bar ->
            TileSpec(
                label = bar.simpleLabel(),
                selected = look.progressBarStyle == bar,
                apply = { choose(PlayerPreviewTarget.PROGRESS) { it.copy(progressBarStyle = bar) } },
                art = { SeekMini(bar) },
            )
        },
    )
    if (look.uiPreset != UiPreset.DEFAULT) return listOf(seek)
    return listOf(
        seek,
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
                        choose(PlayerPreviewTarget.CONTROLS) {
                            it.copy(playerStyle = it.playerStyle.copy(playButtonStyle = button))
                        }
                    },
                    art = { PlayButtonMini(button) },
                )
            },
        ),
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
                        choose(PlayerPreviewTarget.DETAILS) {
                            it.copy(playerStyle = it.playerStyle.copy(titleSize = size))
                        }
                    },
                    art = { TitleSizeMini(size) },
                )
            },
        ),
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

private data class ExtraRow(
    val title: String,
    val description: String,
    val icon: ImageVector,
    val on: Boolean,
    val target: PlayerPreviewTarget,
    val group: String,
    val feature: FeatureId? = null,
    val flip: (PlayerLookSnapshot) -> PlayerLookSnapshot,
)

@Composable
internal fun ExtrasTopic(
    look: PlayerLookSnapshot,
    compact: Boolean,
    onEdit: ((PlayerLookSnapshot) -> PlayerLookSnapshot) -> Unit,
    onRing: (PlayerPreviewTarget?) -> Unit,
    onOpenAdvanced: () -> Unit,
) {
    val haptic = LocalHapticController.current
    val health = LocalFeatureHealth.current
    val hasComments = LocalProviders.current.supports(ProviderCapability.COMMENTS)
    val rows = remember(look, hasComments) { extraRows(look).filter { hasComments || it.feature != FeatureId.COMMENTS } }
    val groups = remember(rows) { rows.groupBy { it.group }.toList() }
    val rowHeight = if (compact) 52.dp else 60.dp
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 12.dp),
        verticalArrangement = Arrangement.spacedBy(GroupGap),
    ) {
        groups.forEach { (group, options) ->
            Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
                Text(
                    group,
                    style = MaterialTheme.typography.labelLargeEmphasized,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(bottom = 4.dp),
                )
                options.forEachIndexed { index, row ->
                    SegmentedListItem(
                        checked = row.on,
                        onCheckedChange = {
                            haptic.toggleSwitch()
                            health.toggle(row.feature, !row.on) {
                                onEdit(row.flip)
                                onRing(row.target)
                            }
                        },
                        shapes = ListItemDefaults.segmentedShapes(index = index, count = options.size),
                        modifier = Modifier.fillMaxWidth().heightIn(min = rowHeight),
                        leadingContent = { Icon(row.icon, contentDescription = null) },
                        supportingContent = {
                            Text(
                                row.description,
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                        trailingContent = {
                            Switch(
                                checked = row.on,
                                onCheckedChange = null,
                                thumbContent = if (row.on) {
                                    {
                                        Icon(
                                            row.feature?.let { rememberFeatureStatus(it).value }.thumbIcon,
                                            contentDescription = null,
                                            modifier = Modifier.size(SwitchDefaults.IconSize),
                                        )
                                    }
                                } else {
                                    null
                                },
                            )
                        },
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                    ) {
                        Text(row.title, style = MaterialTheme.typography.bodyLarge, maxLines = 1)
                    }
                    if (row.feature != null && row.on) {
                        FeatureLine(
                            row.feature,
                            Modifier.background(MaterialTheme.colorScheme.surfaceContainerHigh, cardShapes.extraSmall),
                        )
                    }
                }
            }
        }
        AdvancedHint(onOpenAdvanced)
    }
}

private fun extraRows(look: PlayerLookSnapshot): List<ExtraRow> {
    val inPlayer = "In the player"
    val comments = ExtraRow(
        "Comments",
        "A button beside the track",
        Icons.AutoMirrored.Rounded.Comment,
        look.playerCommentButtonEnabled,
        PlayerPreviewTarget.COMMENT,
        inPlayer,
        FeatureId.COMMENTS,
    ) { snapshot ->
        val turningOn = !snapshot.playerCommentButtonEnabled
        snapshot.copy(
            playerCommentButtonEnabled = turningOn,
            playerCommentsPosition = if (turningOn && snapshot.playerCommentsPosition == PlayerActionPosition.HIDDEN) {
                PlayerActionPosition.TRACK_INFO
            } else {
                snapshot.playerCommentsPosition
            },
        )
    }
    val like = ExtraRow(
        "Like",
        "The heart by the title",
        Icons.Rounded.FavoriteBorder,
        look.playerShowLike,
        PlayerPreviewTarget.LIKE,
        inPlayer,
    ) { it.copy(playerShowLike = !it.playerShowLike) }
    if (look.uiPreset != UiPreset.DEFAULT) {
        val edges = "At the edges"
        return buildList {
            add(comments.copy(flip = { it.copy(playerCommentButtonEnabled = !it.playerCommentButtonEnabled) }))
            add(like)
            add(
                ExtraRow("Shuffle", "Shuffle in the transport", Icons.Rounded.Shuffle, look.playerShowShuffle,
                    PlayerPreviewTarget.SHUFFLE, inPlayer) { it.copy(playerShowShuffle = !it.playerShowShuffle) },
            )
            add(
                ExtraRow("Repeat", "Repeat in the transport", Icons.Rounded.Repeat, look.playerShowRepeat,
                    PlayerPreviewTarget.REPEAT, edges) { it.copy(playerShowRepeat = !it.playerShowRepeat) },
            )
            if (look.uiPreset == UiPreset.CLASSIC) {
                add(
                    ExtraRow("Share", "Share in the bottom row", Icons.Rounded.Share, look.playerShowShare,
                        PlayerPreviewTarget.SHARE, edges) { it.copy(playerShowShare = !it.playerShowShare) },
                )
            } else {
                add(
                    ExtraRow("Lyrics", "The lyrics button", Icons.Rounded.Lyrics, look.playerShowLyrics,
                        PlayerPreviewTarget.VENDOR_LYRICS, edges) { it.copy(playerShowLyrics = !it.playerShowLyrics) },
                )
            }
        }
    }
    val lyricsFirst = look.defaultPlayerLayout == DefaultPlayerLayout.BOTTOM_PREF || look.playerAlwaysShowLyrics
    val around = "Around the player"
    return buildList {
        add(comments)
        if (lyricsFirst) {
            add(like.copy(description = "The heart in the top bar"))
        } else {
            add(
                ExtraRow("Lyric line", "The singing line under the title", Icons.Rounded.Lyrics,
                    look.playerShowOneLineLyric, PlayerPreviewTarget.LYRIC, inPlayer) {
                    it.copy(playerShowOneLineLyric = !it.playerShowOneLineLyric)
                },
            )
        }
        add(
            ExtraRow("Volume slider", "A slider under the seek bar", Icons.AutoMirrored.Rounded.VolumeUp,
                look.playerStyle.showVolumeSlider, PlayerPreviewTarget.VOLUME, inPlayer) {
                it.copy(playerStyle = it.playerStyle.copy(showVolumeSlider = !it.playerStyle.showVolumeSlider))
            },
        )
        add(
            ExtraRow("Ambient sound", "Rain and noise in the player", Icons.Rounded.Waves,
                look.playerAmbiencePosition != PlayerActionPosition.HIDDEN, PlayerPreviewTarget.AMBIENT, around) {
                it.copy(
                    playerAmbiencePosition = if (it.playerAmbiencePosition == PlayerActionPosition.HIDDEN) {
                        PlayerActionPosition.TOP_BAR
                    } else {
                        PlayerActionPosition.HIDDEN
                    },
                )
            },
        )
        add(
            ExtraRow("Output device", "Where the music plays", Icons.Rounded.Speaker,
                look.playerStyle.showOutputDevice, PlayerPreviewTarget.OUTPUT, around) {
                it.copy(playerStyle = it.playerStyle.copy(showOutputDevice = !it.playerStyle.showOutputDevice))
            },
        )
    }
}
