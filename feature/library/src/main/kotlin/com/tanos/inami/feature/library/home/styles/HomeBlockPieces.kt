package com.tanos.inami.feature.library.home.styles

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Indication
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.Button
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.ui.unit.coerceIn
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.ArtworkImage
import com.tanos.inami.designsystem.component.pressScale
import com.tanos.inami.designsystem.component.tabularFigures
import com.tanos.inami.designsystem.theme.cardCorner
import com.tanos.inami.feature.library.R
import com.tanos.inami.feature.library.home.ARRANGE_LABEL
import com.tanos.inami.feature.library.home.ArrangeableSection
import com.tanos.inami.feature.library.home.HomeArrangeActions
import com.tanos.inami.feature.library.home.HomeArranger
import com.tanos.inami.feature.library.home.HomePart
import com.tanos.inami.feature.library.home.LocalArrangeSection
import com.tanos.inami.feature.library.home.homeSongClickable
import com.tanos.inami.feature.library.home.icon
import com.tanos.inami.feature.library.home.settlingFade
import com.tanos.inami.model.HomeSection

/** Colours of a block and of the one button on it that matters. */
@Immutable
internal class BlockTone(val container: Color, val content: Color, val accent: Color, val onAccent: Color)

@Composable
internal fun ToneKind.tone(): BlockTone = with(MaterialTheme.colorScheme) {
    when (this@tone) {
        ToneKind.PRIMARY -> BlockTone(primaryContainer, onPrimaryContainer, primary, onPrimary)
        ToneKind.SECONDARY -> BlockTone(secondaryContainer, onSecondaryContainer, secondary, onSecondary)
        ToneKind.TERTIARY -> BlockTone(tertiaryContainer, onTertiaryContainer, tertiary, onTertiary)
        ToneKind.QUIET -> BlockTone(surfaceContainerHigh, onSurface, primary, onPrimary)
        ToneKind.SOLID -> BlockTone(primary, onPrimary, primaryContainer, onPrimaryContainer)
    }
}

/** The shapes covers take. One of them is sharp in a corner, so a group of round ones keeps some tension. */
internal enum class CoverForm { SOFT, CIRCLE, ARCH, LEAF }

@Composable
internal fun CoverForm.shape(corner: Dp = 28.dp): Shape {
    val soft = CornerSize(cardCorner(corner))
    return when (this) {
        CoverForm.SOFT -> RoundedCornerShape(soft)
        CoverForm.CIRCLE -> CircleShape
        CoverForm.ARCH -> RoundedCornerShape(Half, Half, soft, soft)
        CoverForm.LEAF -> RoundedCornerShape(Half, Half, Half, CornerSize(cardCorner(20.dp)))
    }
}

private val Half = CornerSize(50)

/** People stay round; everything else takes turns. */
internal fun coverForm(cover: BlockCover, index: Int): CoverForm = when {
    cover.round -> CoverForm.CIRCLE
    else -> when (index % 4) {
        1 -> CoverForm.CIRCLE
        3 -> CoverForm.ARCH
        else -> CoverForm.SOFT
    }
}

/** What a style needs to open a section and to let it be moved or hidden. */
@Stable
internal class HomeStyleScope(
    private val shown: List<HomeSection>,
    private val arranger: HomeArranger,
    private val arrange: HomeArrangeActions?,
    val onOpen: (HomePart) -> Unit,
) {
    @Composable
    fun Arranged(block: HomeBlock, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
        ArrangeableSection(block.key, block.part.section, shown, arranger, arrange, modifier.settlingFade(block.settling), content)
    }
}

/** A section as one tappable surface. Holding it opens the menu that moves or hides it. */
@Composable
internal fun BlockSurface(
    onClick: () -> Unit,
    onClickLabel: String,
    shape: Shape,
    tone: BlockTone,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val haptic = LocalHapticController.current
    val interaction = remember { MutableInteractionSource() }
    val arrange = LocalArrangeSection.current
    Surface(
        modifier
            .pressScale(interaction, pressedScale = 0.97f)
            .clip(shape)
            .combinedClickable(
                interactionSource = interaction,
                indication = LocalIndication.current,
                role = Role.Button,
                onClickLabel = onClickLabel,
                onLongClickLabel = ARRANGE_LABEL.takeIf { arrange != null },
                onLongClick = arrange,
            ) {
                haptic.sectionOpen()
                onClick()
            },
        shape = shape,
        color = tone.container,
        contentColor = tone.content,
        content = content,
    )
}

@Composable
internal fun openLabel(block: HomeBlock): String = stringResource(R.string.home_block_open, block.title)

@Composable
internal fun Modifier.coverClickable(cover: BlockCover, interaction: MutableInteractionSource, indication: Indication? = null): Modifier {
    if (cover.song != null) return homeSongClickable(cover.song, cover.onClick, interaction, indication)
    val haptic = LocalHapticController.current
    val arrange = LocalArrangeSection.current
    return combinedClickable(
        interactionSource = interaction,
        indication = indication,
        role = Role.Button,
        onLongClickLabel = ARRANGE_LABEL.takeIf { arrange != null },
        onLongClick = arrange,
    ) {
        haptic.quickClick()
        cover.onClick()
    }
}

/** A cover filling its tile. [named] writes the title on it, for things a picture alone can't tell apart. */
@Composable
internal fun CoverTile(
    cover: BlockCover,
    shape: Shape,
    modifier: Modifier = Modifier,
    large: Boolean = false,
    named: Boolean = false,
) {
    val interaction = remember { MutableInteractionSource() }
    val description = if (cover.subtitle.isEmpty()) cover.title else "${cover.title}, ${cover.subtitle}"
    Box(
        modifier
            .pressScale(interaction)
            .clip(shape)
            .semantics(mergeDescendants = true) { contentDescription = description }
            .coverClickable(cover, interaction),
    ) {
        CoverPicture(cover, RectangleShape, Modifier.fillMaxSize(), large)
        if (named) {
            Surface(
                Modifier.align(Alignment.BottomCenter).padding(8.dp),
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceContainerHighest,
                contentColor = MaterialTheme.colorScheme.onSurface,
            ) {
                Text(
                    cover.title,
                    Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    style = MaterialTheme.typography.labelMediumEmphasized,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
internal fun CoverPicture(cover: BlockCover, shape: Shape, modifier: Modifier = Modifier, large: Boolean = false) {
    Box(modifier) {
        ArtworkImage(
            model = cover.artwork,
            contentDescription = null,
            modifier = Modifier.fillMaxSize(),
            shape = shape,
            requestSizePx = if (large) LargeCoverPx else SmallCoverPx,
            fallbackModel = cover.fallback,
        )
        AnimatedVisibility(
            visible = cover.resolving,
            modifier = Modifier.align(Alignment.Center),
            enter = fadeIn(InamiMotion.current.effects()),
            exit = fadeOut(InamiMotion.current.effects()),
        ) { ContainedLoadingIndicator(Modifier.size(44.dp)) }
    }
}

private const val LargeCoverPx = 768
private const val SmallCoverPx = 384

/** A chunky button that turns squarer under the finger. With [text] it says what it does, otherwise TalkBack does. */
@Composable
internal fun BlockButton(
    action: BlockAction,
    container: Color,
    content: Color,
    modifier: Modifier = Modifier,
    corner: Dp = 28.dp,
    iconSize: Dp = 28.dp,
    text: String? = null,
    caption: String? = null,
) {
    val haptic = LocalHapticController.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val arrange = LocalArrangeSection.current
    val round by animateDpAsState(cardCorner(if (pressed) 12.dp else corner), InamiMotion.current.fastSpatial(), label = "blockButtonCorner")
    val shape = RoundedCornerShape(round.coerceAtLeast(0.dp))
    Box(
        modifier
            .clip(shape)
            .background(container, shape)
            .combinedClickable(
                interactionSource = interaction,
                indication = LocalIndication.current,
                role = Role.Button,
                onLongClickLabel = ARRANGE_LABEL.takeIf { arrange != null },
                onLongClick = arrange,
            ) {
                if (!action.busy) {
                    haptic.quickClick()
                    action.onClick()
                }
            }
            .semantics(mergeDescendants = true) { if (text == null && caption == null) contentDescription = action.label },
        contentAlignment = Alignment.Center,
    ) {
        CompositionLocalProvider(LocalContentColor provides content) {
            Column(
                Modifier.padding(horizontal = if (text == null && caption == null) 0.dp else 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Crossfade(action.busy, animationSpec = InamiMotion.current.fastEffects(), label = "blockButtonBusy") { busy ->
                        if (busy) LoadingIndicator(Modifier.size(iconSize), color = content) else Icon(action.icon, null, Modifier.size(iconSize))
                    }
                    if (text != null) {
                        Text(text, style = MaterialTheme.typography.titleLargeEmphasized, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                if (caption != null) {
                    Text(
                        caption,
                        style = MaterialTheme.typography.labelLargeEmphasized,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
internal fun WeekBars(bars: List<BlockBar>, idle: Color, longest: Color, today: Color, modifier: Modifier = Modifier) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.Bottom) {
        bars.forEach { bar ->
            val color = when {
                bar.today -> today
                bar.longest -> longest
                else -> idle
            }
            Box(Modifier.weight(1f).fillMaxHeight(bar.fraction.coerceIn(0.14f, 1f)).clip(CircleShape).background(color))
        }
    }
}

@Composable
internal fun BlockWeekBars(block: HomeBlock, tone: BlockTone, modifier: Modifier = Modifier) {
    WeekBars(block.bars, tone.content.copy(alpha = 0.32f), MaterialTheme.colorScheme.tertiaryContainer, tone.content, modifier)
}

/** A figure that shrinks rather than losing its last digit. */
@Composable
internal fun BlockFigure(figure: AnnotatedString, modifier: Modifier = Modifier, style: TextStyle = MaterialTheme.typography.displayMediumEmphasized) {
    Text(
        figure,
        modifier,
        style = style.tabularFigures(),
        maxLines = 1,
        softWrap = false,
        autoSize = TextAutoSize.StepBased(minFontSize = 8.sp, maxFontSize = style.fontSize),
    )
}

/** Icon or figure at the top, name at the bottom, and the play button in the corner between them. */
@Composable
internal fun BlockInfo(block: HomeBlock, tone: BlockTone, modifier: Modifier = Modifier, playSize: Dp = 52.dp) {
    Column(modifier.padding(16.dp), verticalArrangement = Arrangement.SpaceBetween) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Top) {
            Box(Modifier.weight(1f)) {
                if (block.figure != null) {
                    BlockFigure(block.figure, style = MaterialTheme.typography.displaySmallEmphasized)
                } else {
                    Icon(block.icon, null, Modifier.size(32.dp))
                }
            }
            if (block.play != null) {
                BlockButton(block.play, tone.accent, tone.onAccent, Modifier.size(playSize), corner = 20.dp)
            }
        }
        if (block.bars.isNotEmpty()) BlockWeekBars(block, tone, Modifier.weight(1f).fillMaxWidth().padding(vertical = 10.dp))
        val title = block.words.firstOrNull()?.text ?: block.title
        // A name on two lines takes the room of the line under it, and so does very large text.
        var wrapped by remember(title) { mutableStateOf(false) }
        Column {
            Text(
                title,
                style = MaterialTheme.typography.titleLargeEmphasized,
                maxLines = if (block.bars.isEmpty()) 2 else 1,
                autoSize = TextAutoSize.StepBased(minFontSize = 10.sp, maxFontSize = MaterialTheme.typography.titleLargeEmphasized.fontSize),
                overflow = TextOverflow.Ellipsis,
                onTextLayout = { wrapped = it.lineCount > 1 },
            )
            val line = if (block.words.isNotEmpty()) block.title else block.unit ?: block.line
            if (line != null && block.bars.isEmpty() && !wrapped && LocalDensity.current.fontScale <= 1.5f) {
                Text(line, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** A lyric set large, with the song it is from. */
@Composable
internal fun BlockQuote(block: HomeBlock, tone: BlockTone, modifier: Modifier = Modifier, large: Boolean = true) {
    Column(modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(
            block.quote.orEmpty(),
            style = if (large) MaterialTheme.typography.headlineLargeEmphasized else MaterialTheme.typography.headlineSmallEmphasized,
            maxLines = 6,
            overflow = TextOverflow.Ellipsis,
        )
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (large) block.covers.firstOrNull()?.let { CoverPicture(it, CircleShape, Modifier.size(52.dp)) }
            Text(
                block.line.orEmpty(),
                Modifier.weight(1f),
                style = MaterialTheme.typography.titleSmallEmphasized,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (block.play != null) BlockButton(block.play, tone.accent, tone.onAccent, Modifier.size(52.dp), corner = 20.dp)
        }
    }
}

/** Colours the shortcuts take turns in, so four buttons in a row stay apart. */
@Composable
internal fun linkTone(index: Int): BlockTone = when (index % 4) {
    0 -> ToneKind.TERTIARY
    1 -> ToneKind.SECONDARY
    2 -> ToneKind.PRIMARY
    else -> ToneKind.QUIET
}.tone()

internal fun linkCorner(index: Int) = if (index % 2 == 0) 48.dp else 24.dp
