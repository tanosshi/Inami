package com.tanos.inami.feature.recap.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Spacer
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.layout
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tanos.inami.designsystem.component.ArtworkImage

@Immutable
data class ChapterContext(
    val tone: RecapTone,
    val number: Int,
    val year: Int,
    val is24Hour: Boolean,
    val insets: PaddingValues,
    val stageHeight: Dp = Dp.Unspecified,
)

val LocalChapter = staticCompositionLocalOf<ChapterContext> { error("No recap chapter context") }

/** False while a chapter is composed ahead of time off screen; entrance motion waits for true. */
val LocalChapterActive = compositionLocalOf { true }

@Composable
fun ChapterColumn(
    modifier: Modifier = Modifier,
    arrangement: Arrangement.Vertical = Arrangement.spacedBy(20.dp),
    fill: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    val context = LocalChapter.current
    val direction = LocalLayoutDirection.current
    val insets = context.insets
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(top = insets.calculateTopPadding())
            .clipToBounds()
            .verticalScroll(rememberScrollState())
            .padding(
                start = insets.calculateStartPadding(direction),
                end = insets.calculateEndPadding(direction),
                bottom = insets.calculateBottomPadding(),
            )
            .then(if (fill && context.stageHeight != Dp.Unspecified) Modifier.heightIn(min = context.stageHeight) else Modifier)
            .padding(horizontal = ChapterGutter)
            .wrapContentWidth()
            .widthIn(max = ChapterMaxWidth),
        verticalArrangement = arrangement,
        content = content,
    )
}

/**
 * A chapter split into a top and a bottom group pinned to the edges of the stage, so short
 * chapters hold the whole screen instead of leaving its lower half empty. Long ones scroll.
 */
@Composable
fun ChapterSpread(
    top: @Composable ColumnScope.() -> Unit,
    bottom: @Composable ColumnScope.() -> Unit,
    modifier: Modifier = Modifier,
    topGap: Dp = 20.dp,
    bottomGap: Dp = 20.dp,
) {
    ChapterColumn(modifier = modifier, arrangement = Arrangement.SpaceBetween, fill = true) {
        Column(verticalArrangement = Arrangement.spacedBy(topGap), content = top)
        Spacer(Modifier.height(32.dp))
        Column(verticalArrangement = Arrangement.spacedBy(bottomGap), content = bottom)
    }
}

/** A flat tonal block: the recap's only container, used where a group of facts needs a boundary. */
@Composable
fun RecapBlock(
    color: Color,
    shape: Shape,
    modifier: Modifier = Modifier,
    padding: Dp = 20.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = modifier.clip(shape).background(color).padding(padding),
        verticalArrangement = Arrangement.spacedBy(6.dp),
        content = content,
    )
}

val ChapterGutter: Dp = 24.dp

val ChapterMaxWidth: Dp = 640.dp

@Composable
fun RecapArt(model: String?, name: String, size: Dp, shape: Shape, modifier: Modifier = Modifier, fallbackModel: String? = null) {
    val tone = LocalChapter.current.tone
    Box(
        modifier = modifier.size(size).clip(shape).background(tone.shape),
        contentAlignment = Alignment.Center,
    ) {
        val initial: @Composable () -> Unit = {
            Text(
                text = name.trim().firstOrNull()?.uppercase() ?: "?",
                style = TextStyle(fontSize = (size.value * 0.42f).sp, fontWeight = FontWeight.Bold),
                color = tone.ink,
            )
        }
        if (model == null) initial() else {
            ArtworkImage(
                model = model,
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                shape = shape,
                fallbackIcon = {
                    if (fallbackModel != null && fallbackModel != model) {
                        RecapArt(fallbackModel, name, size, shape)
                    } else {
                        Box(Modifier.fillMaxSize().background(tone.shape), Alignment.Center) { initial() }
                    }
                },
            )
        }
    }
}

@Composable
fun VerticalText(text: String, style: TextStyle, color: androidx.compose.ui.graphics.Color, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = style,
        color = color,
        maxLines = 1,
        softWrap = false,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier.layout { measurable, constraints ->
            val placeable = measurable.measure(
                Constraints(maxWidth = constraints.maxHeight, maxHeight = constraints.maxWidth),
            )
            layout(placeable.height, placeable.width) {
                placeable.placeWithLayer(
                    x = -(placeable.width - placeable.height) / 2,
                    y = (placeable.width - placeable.height) / 2,
                ) { rotationZ = -90f }
            }
        },
    )
}
