package com.tanos.inami.feature.shell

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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
 * "Want something different?" above the mini player. An offer that is ignored while on screen dismisses
 * itself; one raised while [hidden] waits until it can be seen.
 */
@Composable
internal fun FreshMixChip(
    prompt: FreshMixPrompt,
    hidden: Boolean,
    onStart: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val motion = InamiMotion.current
    val haptic = LocalHapticController.current
    val currentOnDismiss by rememberUpdatedState(onDismiss)
    var lastShown by remember { mutableStateOf<FreshMixPrompt>(FreshMixPrompt.Starting) }
    if (prompt != FreshMixPrompt.Hidden) lastShown = prompt
    val visible = prompt != FreshMixPrompt.Hidden && !hidden

    val offer = prompt as? FreshMixPrompt.Offer
    LaunchedEffect(offer?.id, visible) {
        if (offer == null || !visible) return@LaunchedEffect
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
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.tertiaryContainer,
            contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
            shadowElevation = 6.dp,
            modifier = Modifier
                .widthIn(max = 440.dp)
                .heightIn(min = 64.dp)
                .semantics { liveRegion = LiveRegionMode.Polite },
        ) {
            Row(
                modifier = Modifier.padding(start = 10.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.tertiary,
                    contentColor = MaterialTheme.colorScheme.onTertiary,
                    modifier = Modifier.size(40.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(22.dp))
                    }
                }
                Column(Modifier.weight(1f, fill = false)) {
                    Text(
                        "Want something different?",
                        style = MaterialTheme.typography.titleSmallEmphasized,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        shown.reason(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onTertiaryContainer.copy(alpha = 0.8f),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                AnimatedContent(
                    targetState = shown is FreshMixPrompt.Starting,
                    transitionSpec = { (fadeIn(motion.effects()) + scaleIn(motion.spatial())) togetherWith fadeOut(motion.fastEffects()) },
                    contentAlignment = Alignment.Center,
                    label = "freshMixAction",
                ) { starting ->
                    if (starting) {
                        Box(Modifier.size(width = 96.dp, height = 40.dp), contentAlignment = Alignment.Center) {
                            LoadingIndicator(
                                color = MaterialTheme.colorScheme.tertiary,
                                modifier = Modifier.size(36.dp),
                            )
                        }
                    } else {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Button(
                                onClick = {
                                    haptic.quickClick()
                                    onStart()
                                },
                                shapes = ButtonDefaults.shapes(),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.tertiary,
                                    contentColor = MaterialTheme.colorScheme.onTertiary,
                                ),
                            ) {
                                Text("Fresh mix", maxLines = 1)
                            }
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
}

private fun FreshMixPrompt.reason(): String = when (this) {
    is FreshMixPrompt.Offer -> when (signal) {
        BoredSignal.CONSECUTIVE_SKIPS -> "You've skipped a few in a row"
        BoredSignal.REPEAT_LOOP -> "This one's been on repeat for a while"
        BoredSignal.LONG_PAUSE, BoredSignal.LONG_IDLE -> "Welcome back. Start fresh from a song you like"
        BoredSignal.NONE -> "Start a mix from a song you like"
    }
    FreshMixPrompt.Starting -> "Picking a song you like by another artist…"
    FreshMixPrompt.Hidden -> ""
}
