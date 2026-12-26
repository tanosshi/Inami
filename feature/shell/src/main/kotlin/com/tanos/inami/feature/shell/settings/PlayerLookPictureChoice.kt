package com.tanos.inami.feature.shell.settings

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.theme.badgeShape
import com.tanos.inami.designsystem.theme.cardShape
import com.tanos.inami.model.TransportIconStyle
import com.tanos.inami.model.TransportShape

/** [LookChoice] with a round preview of each option above its label. */
@Composable
internal fun <T> LookPictureChoice(
    title: String,
    options: List<T>,
    selected: T,
    label: (T) -> String,
    onSelect: (T) -> Unit,
    art: @Composable (T) -> Unit,
    modifier: Modifier = Modifier,
    supporting: String? = null,
    modified: Boolean = false,
    onReset: (() -> Unit)? = null,
    /** Options for a second line, where one would squeeze them; as many as [options] keeps the columns even. */
    more: List<T> = emptyList(),
) {
    LookItem(modifier, verticalPadding = 12.dp) {
        RowTitle(title, modified, onReset)
        if (supporting != null) {
            Text(supporting, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Column(Modifier.selectableGroup()) {
            listOf(options, more).filter { it.isNotEmpty() }.forEach { line ->
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    line.forEach { option ->
                        PictureOption(
                            label = label(option),
                            selected = option == selected,
                            onSelect = { onSelect(option) },
                            modifier = Modifier.weight(1f),
                        ) { art(option) }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun PictureOption(
    label: String,
    selected: Boolean,
    onSelect: () -> Unit,
    modifier: Modifier = Modifier,
    art: @Composable () -> Unit,
) {
    val motion = InamiMotion.current
    val colors = MaterialTheme.colorScheme
    val haptic = LocalHapticController.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val corner by animateDpAsState(
        if (pressed) PressedCorner else DiscSize / 2,
        motion.fastSpatial(),
        label = "pictureCorner",
    )
    val container by animateColorAsState(
        if (selected) colors.secondaryContainer else colors.surfaceContainerHighest,
        motion.effects(),
        label = "pictureContainer",
    )
    val ink by animateColorAsState(
        if (selected) colors.onSecondaryContainer else colors.onSurfaceVariant,
        motion.effects(),
        label = "pictureInk",
    )
    Column(
        modifier = modifier.selectable(
            selected = selected,
            interactionSource = interaction,
            indication = null,
            role = Role.RadioButton,
            onClick = {
                if (!selected) {
                    haptic.quickClick()
                    onSelect()
                }
            },
        ),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .size(DiscSize)
                .clip(cardShape(corner))
                .background(container)
                .indication(interaction, ripple())
                .padding(DiscPadding),
            contentAlignment = Alignment.Center,
        ) {
            CompositionLocalProvider(LocalContentColor provides ink, content = art)
        }
        Text(
            label,
            style = if (selected) MaterialTheme.typography.labelMediumEmphasized else MaterialTheme.typography.labelMedium,
            color = if (selected) colors.onSurface else colors.onSurfaceVariant,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 6.dp),
        )
    }
}

@Composable
internal fun TransportIconMini(icons: TransportIconStyle) {
    Icon(
        when (icons) {
            TransportIconStyle.SKIP -> Icons.Rounded.SkipNext
            TransportIconStyle.SEEK -> Icons.Rounded.FastForward
            TransportIconStyle.SEEK_10 -> Icons.Rounded.Forward10
        },
        contentDescription = null,
        modifier = Modifier.size(ArtSize),
    )
}

/** A skip disc at its relative size: standard sits well inside the preview, large nearly fills it. */
@Composable
internal fun TransportShapeMini(shape: TransportShape) {
    val colors = MaterialTheme.colorScheme
    val disc: Dp = if (shape == TransportShape.LARGE) ArtSize else ArtSize * 0.62f
    Box(
        modifier = Modifier.size(disc).clip(badgeShape).background(colors.primary),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            Icons.Rounded.SkipNext,
            contentDescription = null,
            tint = colors.onPrimary,
            modifier = Modifier.size(disc * 0.56f),
        )
    }
}

private val DiscSize = 56.dp
private val DiscPadding = 12.dp
private val ArtSize = DiscSize - DiscPadding * 2
private val PressedCorner = 16.dp
