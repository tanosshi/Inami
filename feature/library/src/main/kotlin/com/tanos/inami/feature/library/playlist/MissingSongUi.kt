package com.tanos.inami.feature.library.playlist

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.pullToRefresh
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tanos.inami.data.MissingSongRecoveryState
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.InamiMotion
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun PlaylistRefreshBox(
    isRefreshing: Boolean,
    onRefresh: (() -> Unit)?,
    modifier: Modifier = Modifier,
    indicatorPadding: PaddingValues = PaddingValues(),
    content: @Composable () -> Unit,
) {
    val haptic = LocalHapticController.current
    val pullState = rememberPullToRefreshState()
    // One tree whether or not refreshing is possible: reordering turns it off, and a second tree would rebuild
    // the list under the finger and end the drag.
    Box(
        modifier.pullToRefresh(
            isRefreshing = isRefreshing,
            state = pullState,
            enabled = onRefresh != null,
            onRefresh = {
                haptic.pullRefreshRelease()
                onRefresh?.invoke()
            },
        ),
    ) {
        content()
        if (onRefresh != null) {
            PullToRefreshDefaults.LoadingIndicator(
                state = pullState,
                isRefreshing = isRefreshing,
                modifier = Modifier.align(Alignment.TopCenter).padding(indicatorPadding),
            )
        }
    }
}

internal fun missingSongStatusText(
    recovery: MissingSongRecoveryState?,
    onRemovedServer: Boolean = false,
    inMenu: Boolean = false,
): String = when (recovery) {
    null -> (if (onRemovedServer) "Server removed" else "Not in your library") + if (inMenu) "" else " · hold for options"
    MissingSongRecoveryState.Searching -> "Looking for a copy…"
    is MissingSongRecoveryState.Downloading -> recovery.progress
        ?.let { "Downloading · ${(it * 100).roundToInt()}%" }
        ?: "Starting download…"
    MissingSongRecoveryState.Adding -> "Adding back to your playlists…"
    is MissingSongRecoveryState.Failed -> recovery.reason
}

/** How strongly the texts and cover of a song that can't play are drawn. */
@Composable
internal fun animateMissingSongAlpha(unavailable: Boolean, recovery: MissingSongRecoveryState?): State<Float> = animateFloatAsState(
    targetValue = when {
        !unavailable -> 1f
        recovery.isRecovering -> 0.6f
        else -> 0.38f
    },
    animationSpec = InamiMotion.current.effects(),
    label = "playlist song availability",
)

internal val MissingSongRecoveryState?.isRecovering: Boolean
    get() = this != null && this !is MissingSongRecoveryState.Failed

@Composable
internal fun MissingSongStatusLine(
    recovery: MissingSongRecoveryState?,
    modifier: Modifier = Modifier,
    onRemovedServer: Boolean = false,
) {
    val motion = InamiMotion.current
    AnimatedContent(
        targetState = missingSongStatusText(recovery, onRemovedServer),
        transitionSpec = { fadeIn(motion.fastEffects()) togetherWith fadeOut(motion.fastEffects()) },
        label = "missingSongStatus",
        modifier = modifier,
    ) { text ->
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = when (recovery) {
                is MissingSongRecoveryState.Failed, null -> MaterialTheme.colorScheme.error
                else -> MaterialTheme.colorScheme.primary
            },
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun MissingSongIndicator(recovery: MissingSongRecoveryState?, modifier: Modifier = Modifier) {
    val indicatorModifier = modifier.padding(horizontal = 8.dp).size(24.dp)
    when (recovery) {
        is MissingSongRecoveryState.Downloading -> {
            val progress = recovery.progress
            if (progress != null) {
                CircularWavyProgressIndicator(progress = { progress }, modifier = indicatorModifier)
            } else {
                CircularWavyProgressIndicator(modifier = indicatorModifier)
            }
        }
        MissingSongRecoveryState.Searching,
        MissingSongRecoveryState.Adding,
        -> CircularWavyProgressIndicator(modifier = indicatorModifier)
        is MissingSongRecoveryState.Failed, null -> Icon(
            imageVector = Icons.Filled.ErrorOutline,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.error,
            modifier = indicatorModifier,
        )
    }
}
