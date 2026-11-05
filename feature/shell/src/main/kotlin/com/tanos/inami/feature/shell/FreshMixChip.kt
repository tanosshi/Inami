package com.tanos.inami.feature.shell

import com.tanos.inami.designsystem.component.InamiTooltip
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.model.BoredSignal
import com.tanos.inami.model.FreshMixPrompt
import kotlinx.coroutines.delay

private const val OFFER_VISIBLE_MS = 12_000L

/**
 * "Want something different?" above the mini player or over the full player. Offers and failures that are ignored
 * while on screen dismiss themselves; one raised while [hidden] waits until it can be seen. A build in progress
 * stays until it finishes, and tapping it brings the picker back.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun FreshMixChip(
    prompt: FreshMixPrompt,
    hidden: Boolean,
    onOpenPicker: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val motion = InamiMotion.current
    val haptic = LocalHapticController.current
    val currentOnDismiss by rememberUpdatedState(onDismiss)
    var lastShown by remember { mutableStateOf<FreshMixPrompt>(FreshMixPrompt.Starting()) }
    if (prompt != FreshMixPrompt.Hidden) lastShown = prompt
    val visible = prompt != FreshMixPrompt.Hidden && !hidden

    val timedId = when (prompt) {
        is FreshMixPrompt.Offer -> prompt.id
        is FreshMixPrompt.Failed -> -prompt.id
        else -> null
    }
    LaunchedEffect(timedId, visible) {
        if (timedId == null || !visible) return@LaunchedEffect
        haptic.elasticBounce()
        delay(OFFER_VISIBLE_MS)
        currentOnDismiss()
    }

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(motion.effects()) + scaleIn(motion.spatial(), initialScale = 0.9f) +
            slideInVertically(motion.spatial()) { it / 2 },
        exit = fadeOut(motion.fastEffects()) + scaleOut(motion.fastSpatial(), targetScale = 0.95f) +
            slideOutVertically(motion.fastSpatial()) { it / 2 },
        modifier = modifier,
    ) {
        val shown = lastShown
        val failed = shown is FreshMixPrompt.Failed
        Surface(
            onClick = {
                haptic.quickClick()
                onOpenPicker()
            },
            shape = MaterialTheme.shapes.extraLarge,
            color = if (failed) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.tertiaryContainer,
            contentColor = if (failed) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onTertiaryContainer,
            shadowElevation = 6.dp,
            modifier = Modifier
                .widthIn(max = 440.dp)
                .semantics { liveRegion = LiveRegionMode.Polite },
        ) {
            Row(
                modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 12.dp, bottom = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                ChipBadge(shown)
                Column(Modifier.weight(1f).padding(top = 2.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    AnimatedContent(
                        targetState = shown.title() to shown.reason(),
                        transitionSpec = { fadeIn(motion.effects()) togetherWith fadeOut(motion.fastEffects()) },
                        label = "freshMixText",
                    ) { (title, reason) ->
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(title, style = MaterialTheme.typography.titleSmallEmphasized)
                            Text(
                                reason,
                                style = MaterialTheme.typography.bodySmall,
                                color = LocalContentColor.current.copy(alpha = 0.8f),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    if (shown !is FreshMixPrompt.Starting) {
                        Button(
                            onClick = {
                                haptic.quickClick()
                                onOpenPicker()
                            },
                            shapes = ButtonDefaults.shapes(),
                            contentPadding = ButtonDefaults.contentPaddingFor(ButtonDefaults.MinHeight),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.tertiary,
                                contentColor = if (failed) MaterialTheme.colorScheme.onError else MaterialTheme.colorScheme.onTertiary,
                            ),
                            modifier = Modifier.padding(top = 6.dp),
                        ) {
                            Text(if (failed) "Try another song" else "Start a fresh mix", maxLines = 1)
                        }
                    }
                }
                if (shown !is FreshMixPrompt.Starting) {
                    InamiTooltip("Dismiss suggestion") {
                        IconButton(
                            onClick = {
                                haptic.quickClick()
                                onDismiss()
                            },
                            shapes = IconButtonDefaults.shapes(),
                        ) {
                            Icon(Icons.Rounded.Close, contentDescription = "Dismiss suggestion")
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ChipBadge(prompt: FreshMixPrompt) {
    val failed = prompt is FreshMixPrompt.Failed
    Surface(
        shape = MaterialShapes.Cookie9Sided.toShape(),
        color = if (failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.tertiary,
        contentColor = if (failed) MaterialTheme.colorScheme.onError else MaterialTheme.colorScheme.onTertiary,
        modifier = Modifier.size(44.dp),
    ) {
        Box(contentAlignment = Alignment.Center) {
            when (prompt) {
                is FreshMixPrompt.Starting -> LoadingIndicator(color = LocalContentColor.current, modifier = Modifier.size(32.dp))
                is FreshMixPrompt.Failed -> Icon(Icons.Rounded.ErrorOutline, contentDescription = null, modifier = Modifier.size(22.dp))
                else -> Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(22.dp))
            }
        }
    }
}

private fun FreshMixPrompt.title(): String = when (this) {
    is FreshMixPrompt.Starting -> "Building a fresh mix"
    is FreshMixPrompt.Failed -> "Couldn't build a mix"
    else -> "Want something different?"
}

private fun FreshMixPrompt.reason(): String = when (this) {
    is FreshMixPrompt.Offer -> when (signal) {
        BoredSignal.CONSECUTIVE_SKIPS -> "You've skipped a few in a row"
        BoredSignal.REPEAT_LOOP -> "This one's been on repeat for a while"
        BoredSignal.LONG_PAUSE, BoredSignal.LONG_IDLE -> "Welcome back. Start fresh from a song you like"
        BoredSignal.NONE -> "Start a mix from a song you like"
    }
    is FreshMixPrompt.Starting -> seedTitle?.let { "Finding songs that go with “$it”" } ?: "Picking a song you love to start from"
    is FreshMixPrompt.Failed -> message
    FreshMixPrompt.Hidden -> ""
}
