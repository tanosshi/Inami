package com.tanos.inami.feature.library.home.styles

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.InamiSheet
import com.tanos.inami.designsystem.theme.cardCorner
import com.tanos.inami.feature.library.R
import com.tanos.inami.model.HomeStyle

/** Every Home style as a small picture of itself, with a line about the chosen one. */
@Composable
fun HomeStylePicker(selected: HomeStyle, onSelect: (HomeStyle) -> Unit, modifier: Modifier = Modifier) {
    val perRow = if (LocalDensity.current.fontScale > 1.5f) 2 else 3
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            HomeStyle.entries.chunked(perRow).forEach { row ->
                Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { style -> StyleTile(style, style == selected, { onSelect(style) }, Modifier.weight(1f).fillMaxHeight()) }
                }
            }
        }
        AnimatedContent(selected, transitionSpec = InamiMotion.current.crossfade(), label = "homeStyleNote") { style ->
            Text(
                stringResource(style.note),
                Modifier.fillMaxWidth(),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                minLines = 2,
            )
        }
    }
}

/** The picker on Home itself, so a style can be seen on the page behind it right away. */
@Composable
fun HomeStyleSheet(selected: HomeStyle, onSelect: (HomeStyle) -> Unit, onDismiss: () -> Unit) {
    InamiSheet(
        title = stringResource(R.string.home_style),
        subtitle = stringResource(R.string.home_style_subtitle),
        onDismiss = onDismiss,
    ) { HomeStylePicker(selected, onSelect) }
}

private val HomeStyle.label: Int
    get() = when (this) {
        HomeStyle.STANDARD -> R.string.home_style_standard
        HomeStyle.BIG_BUTTON -> R.string.home_style_big_button
        HomeStyle.TWO_COLUMNS -> R.string.home_style_two_columns
        HomeStyle.TITLE -> R.string.home_style_title
        HomeStyle.SENTENCE -> R.string.home_style_sentence
        HomeStyle.CHART -> R.string.home_style_chart
    }

private val HomeStyle.note: Int
    get() = when (this) {
        HomeStyle.STANDARD -> R.string.home_style_standard_note
        HomeStyle.BIG_BUTTON -> R.string.home_style_big_button_note
        HomeStyle.TWO_COLUMNS -> R.string.home_style_two_columns_note
        HomeStyle.TITLE -> R.string.home_style_title_note
        HomeStyle.SENTENCE -> R.string.home_style_sentence_note
        HomeStyle.CHART -> R.string.home_style_chart_note
    }

@Composable
private fun StyleTile(style: HomeStyle, selected: Boolean, onClick: () -> Unit, modifier: Modifier) {
    val haptic = LocalHapticController.current
    val motion = InamiMotion.current
    val colors = MaterialTheme.colorScheme
    val container by animateColorAsState(if (selected) colors.secondaryContainer else colors.surfaceContainerHighest, motion.effects(), label = "homeStyleContainer")
    val content by animateColorAsState(if (selected) colors.onSecondaryContainer else colors.onSurfaceVariant, motion.effects(), label = "homeStyleContent")
    val corner by animateDpAsState(cardCorner(if (selected) 12.dp else 20.dp), motion.fastSpatial(), label = "homeStyleCorner")
    val shape = RoundedCornerShape(corner.coerceAtLeast(0.dp))
    Column(
        modifier
            .clip(shape)
            .background(container, shape)
            .selectable(selected, role = Role.RadioButton) {
                if (!selected) {
                    haptic.quickClick()
                    onClick()
                }
            }
            .padding(horizontal = 6.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        StylePicture(style, content, Modifier.size(width = 56.dp, height = 84.dp))
        val name = stringResource(style.label)
        Text(
            name,
            style = if (selected) MaterialTheme.typography.labelMediumEmphasized else MaterialTheme.typography.labelMedium,
            color = content,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Drawn on a page of 40 by 60, in the colours of the tile. */
@Composable
private fun StylePicture(style: HomeStyle, ink: Color, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    val accent = colors.primary
    val second = colors.tertiary
    val soft = ink.copy(alpha = 0.32f)
    val scallop = MaterialShapes.Cookie12Sided.toShape()
    Canvas(modifier) {
        val unit = size.width / 40f
        fun block(x: Float, y: Float, w: Float, h: Float, color: Color, corner: Float = 3f) =
            drawRoundRect(color, Offset(x * unit, y * unit), Size(w * unit, h * unit), CornerRadius(minOf(corner, w / 2, h / 2) * unit))
        fun cookie(x: Float, y: Float, side: Float) = translate(x * unit, y * unit) {
            drawOutline(scallop.createOutline(Size(side * unit, side * unit), LayoutDirection.Ltr, this), accent)
        }
        when (style) {
            HomeStyle.STANDARD -> {
                block(0f, 0f, 24f, 4f, ink)
                block(0f, 8f, 20f, 20f, accent, 5f)
                block(22f, 8f, 12f, 20f, soft, 5f)
                block(36f, 8f, 4f, 20f, soft, 2f)
                block(0f, 33f, 16f, 3f, ink)
                repeat(4) { block(it * 11f, 40f, 9f, 9f, if (it == 0) second else soft, 9f) }
                block(0f, 54f, 40f, 6f, soft)
            }
            HomeStyle.BIG_BUTTON -> {
                cookie(0f, 0f, 27f)
                block(29f, 1f, 11f, 12f, second, 9f)
                block(29f, 15f, 11f, 12f, soft, 5f)
                repeat(3) { block(it * 13.7f, 32f, 12.6f, 13f, if (it == 1) soft else ink.copy(alpha = 0.5f), 2f) }
                block(0f, 47f, 26.3f, 13f, soft, 2f)
                block(27.4f, 47f, 12.6f, 13f, second, 2f)
            }
            HomeStyle.TWO_COLUMNS -> {
                block(0f, 0f, 19f, 26f, accent, 9f)
                block(0f, 28f, 19f, 18f, soft, 5f)
                block(0f, 48f, 19f, 12f, second, 5f)
                block(21f, 0f, 19f, 13f, soft, 5f)
                block(21f, 15f, 19f, 19f, second, 10f)
                block(21f, 36f, 19f, 24f, ink.copy(alpha = 0.5f), 5f)
            }
            HomeStyle.TITLE -> {
                block(0f, 0f, 26f, 7f, ink)
                block(30f, 1f, 6f, 5f, soft, 3f)
                block(0f, 11f, 26f, 22f, soft, 8f)
                block(28f, 11f, 12f, 13f, accent, 5f)
                block(28f, 26f, 12f, 7f, second, 4f)
                repeat(3) { block(0f, 36f + it * 8.3f, 40f, 7.3f, soft, 2f) }
            }
            HomeStyle.SENTENCE -> {
                block(0f, 0f, 30f, 5f, ink)
                block(0f, 8f, 20f, 5f, ink)
                block(22f, 7f, 8f, 7f, second, 2f)
                block(0f, 16f, 36f, 5f, ink)
                block(0f, 24f, 14f, 5f, ink)
                block(0f, 33f, 20f, 9f, accent, 5f)
                block(22f, 33f, 8f, 9f, soft)
                block(32f, 33f, 8f, 9f, second, 5f)
                block(0f, 46f, 40f, 14f, soft, 5f)
            }
            HomeStyle.CHART -> {
                block(0f, 0f, 22f, 5f, ink)
                block(5f, 9f, 5f, 22f, accent, 1f)
                block(16f, 9f, 24f, 22f, soft, 7f)
                block(0f, 34f, 40f, 7f, second, 4f)
                block(0f, 43f, 30f, 7f, ink.copy(alpha = 0.5f), 4f)
                block(0f, 52f, 20f, 7f, soft, 4f)
            }
        }
    }
}
