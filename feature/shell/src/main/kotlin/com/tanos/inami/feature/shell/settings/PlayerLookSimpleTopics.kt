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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.theme.badgeShape
import com.tanos.inami.designsystem.theme.cardShape
import com.tanos.inami.feature.shell.R

private val LookCardWidth = 140.dp
private val LookCardMaxWidth = 320.dp
private const val LookCardMaxShare = 0.62f
private val LookCardCorner = 16.dp
private val LookCardSelectedCorner = 8.dp
private val LookCardPadding = 6.dp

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
