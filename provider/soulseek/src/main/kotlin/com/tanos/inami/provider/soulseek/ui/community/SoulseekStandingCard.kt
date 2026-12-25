package com.tanos.inami.provider.soulseek.ui.community

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.MorphingShapeBadge
import com.tanos.inami.designsystem.component.RevealColumn
import com.tanos.inami.designsystem.component.rememberLastShown
import com.tanos.inami.designsystem.theme.cardShape
import com.tanos.inami.model.SoulseekAccess
import com.tanos.inami.model.SoulseekStanding
import com.tanos.inami.provider.soulseek.presence.PresencePhase

/** What is still to do before Soulseek runs on the person's own share; each step has exactly one button. */
internal enum class SoulseekStep { TURN_ON, SIGN_IN, TURN_SHARING_ON, SHARE_SONGS }

internal fun nextSoulseekStep(enabled: Boolean, standing: SoulseekStanding): SoulseekStep? = when {
    !enabled -> SoulseekStep.TURN_ON
    else -> when (standing.access) {
        SoulseekAccess.SIGNED_OUT -> SoulseekStep.SIGN_IN
        SoulseekAccess.SHARING_OFF -> SoulseekStep.TURN_SHARING_ON
        SoulseekAccess.STARTER -> SoulseekStep.SHARE_SONGS
        SoulseekAccess.OPEN -> null
    }
}

/** The third step in words: how far it is, and what fills in meanwhile. */
internal fun shareStepLine(standing: SoulseekStanding): String {
    val goal = SoulseekStanding.SONGS_TO_SHARE
    val downloads = standing.sharedDownloads
    return when {
        standing.access == SoulseekAccess.SHARING_OFF -> "Sharing is off"
        standing.access == SoulseekAccess.SIGNED_OUT -> "Not needed to start. Until then, good downloads are shared."
        standing.sharedSongs == 0 -> "You share nothing yet. Some people only send to those who share."
        downloads == 0 -> "${standing.ownSongs} of $goal shared"
        else -> "${standing.ownSongs} of $goal are yours. " +
            if (downloads == 1) "1 download fills in until then." else "$downloads downloads fill in until then."
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun SoulseekStandingCard(
    state: CommunityState,
    standing: SoulseekStanding,
    formOpen: Boolean,
    onStep: (SoulseekStep) -> Unit,
    onReclaim: () -> Unit,
    signInForm: @Composable () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val motion = InamiMotion.current
    val haptic = LocalHapticController.current
    val step = nextSoulseekStep(state.enabled, standing)
    val online = step.isRunning && state.phase == PresencePhase.ONLINE
    val locked = step == SoulseekStep.TURN_SHARING_ON
    val corner by animateDpAsState(if (online) 48.dp else 28.dp, motion.spatial(), label = "standingCorner")
    val container by animateColorAsState(
        if (locked) colors.secondaryContainer else colors.surfaceContainerHigh,
        motion.effects(),
        label = "standingFill",
    )
    val supporting = if (locked) colors.onSecondaryContainer else colors.onSurfaceVariant

    var before by remember { mutableStateOf(step) }
    LaunchedEffect(step) {
        if (before != null && step == null) haptic.successPulse()
        before = step
    }

    Surface(
        color = container,
        contentColor = if (locked) colors.onSecondaryContainer else colors.onSurface,
        shape = cardShape(topStart = corner, topEnd = 28.dp, bottomStart = 28.dp, bottomEnd = 28.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        RevealColumn(Modifier.padding(20.dp), spacing = 20.dp) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                ShapeBadge(
                    shape = presenceShape(state.phase, locked = locked),
                    container = if (online) colors.primary else colors.surfaceContainerHighest,
                    size = 64.dp,
                ) {
                    AnimatedContent(
                        targetState = step.isRunning && state.phase == PresencePhase.CONNECTING,
                        transitionSpec = motion.crossfade(),
                        label = "standingIcon",
                    ) { connecting ->
                        if (connecting) {
                            LoadingIndicator(Modifier.size(48.dp))
                        } else {
                            Icon(
                                if (locked) Icons.Rounded.Lock else Icons.Rounded.Hub,
                                contentDescription = null,
                                tint = if (online) colors.onPrimary else colors.onSurfaceVariant,
                                modifier = Modifier.size(32.dp),
                            )
                        }
                    }
                }
                Column(Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite }) {
                    Text(
                        when (step) {
                            SoulseekStep.TURN_ON -> "Soulseek is off"
                            SoulseekStep.SIGN_IN -> "Sign in to start"
                            SoulseekStep.TURN_SHARING_ON -> "Soulseek is locked"
                            SoulseekStep.SHARE_SONGS, null -> state.account.orEmpty()
                        },
                        style = MaterialTheme.typography.headlineSmallEmphasized,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        when (step) {
                            SoulseekStep.TURN_ON -> "Search, stream and download what other listeners share"
                            SoulseekStep.SIGN_IN -> "Search, streaming and downloads work right after"
                            SoulseekStep.TURN_SHARING_ON -> "It works because everyone gives back"
                            SoulseekStep.SHARE_SONGS, null -> presenceLine(state.phase, state.share, state.sharingOn)
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = supporting,
                    )
                }
            }
            AnimatedVisibility(
                visible = step != null,
                enter = fadeIn(motion.effects()) + expandVertically(motion.spatial(), expandFrom = Alignment.Top),
                exit = fadeOut(motion.effects()) + shrinkVertically(motion.spatial(), shrinkTowards = Alignment.Top),
            ) {
                Steps(enabled = state.enabled, standing = standing, current = step)
            }
            AnimatedVisibility(
                visible = step == SoulseekStep.SIGN_IN && formOpen,
                enter = fadeIn(motion.effects()) + expandVertically(motion.spatial(), expandFrom = Alignment.Top),
                exit = fadeOut(motion.effects()) + shrinkVertically(motion.spatial(), shrinkTowards = Alignment.Top),
            ) { signInForm() }
            val elsewhere = step.isRunning && state.phase == PresencePhase.ELSEWHERE
            val buttonStep = step?.takeUnless { it == SoulseekStep.SIGN_IN && formOpen }
            val shownStep = rememberLastShown(buttonStep)
            AnimatedVisibility(
                visible = elsewhere || buttonStep != null,
                enter = fadeIn(motion.effects()) + expandVertically(motion.spatial(), expandFrom = Alignment.Top),
                exit = fadeOut(motion.effects()) + shrinkVertically(motion.spatial(), shrinkTowards = Alignment.Top),
            ) {
                if (elsewhere || shownStep == null) {
                    StepButton("Use this phone", prominent = true, onClick = onReclaim)
                } else {
                    StepButton(
                        label = when (shownStep) {
                            SoulseekStep.TURN_ON -> "Turn on"
                            SoulseekStep.SIGN_IN -> "Sign in"
                            SoulseekStep.TURN_SHARING_ON -> "Turn sharing on"
                            SoulseekStep.SHARE_SONGS -> "Share my music"
                        },
                        // Everything works already in this step, so it invites instead of asking.
                        prominent = shownStep != SoulseekStep.SHARE_SONGS,
                        onClick = { onStep(shownStep) },
                    )
                }
            }
        }
    }
}

/** Soulseek is usable, even if a step is left. */
private val SoulseekStep?.isRunning: Boolean get() = this == null || this == SoulseekStep.SHARE_SONGS

@Composable
private fun StepButton(label: String, prominent: Boolean, onClick: () -> Unit) {
    val haptic = LocalHapticController.current
    val click = {
        haptic.quickClick()
        onClick()
    }
    if (prominent) {
        Button(onClick = click, shapes = ButtonDefaults.shapes(), modifier = Modifier.fillMaxWidth()) { Text(label) }
    } else {
        FilledTonalButton(onClick = click, shapes = ButtonDefaults.shapes(), modifier = Modifier.fillMaxWidth()) { Text(label) }
    }
}

@Composable
private fun Steps(enabled: Boolean, standing: SoulseekStanding, current: SoulseekStep?) {
    val goal = SoulseekStanding.SONGS_TO_SHARE
    val signedIn = standing.access != SoulseekAccess.SIGNED_OUT
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        StepRow(1, if (enabled) "Rules accepted" else "Accept the rules", done = enabled, current = current == SoulseekStep.TURN_ON)
        StepRow(2, if (signedIn) "Signed in" else "Sign in", done = signedIn, current = current == SoulseekStep.SIGN_IN)
        StepRow(
            number = 3,
            title = "Share $goal songs of your own",
            done = standing.ownSongs >= goal && standing.access != SoulseekAccess.SHARING_OFF,
            current = current == SoulseekStep.SHARE_SONGS || current == SoulseekStep.TURN_SHARING_ON,
            supporting = shareStepLine(standing),
            progress = (standing.ownSongs / goal.toFloat()).takeIf { current == SoulseekStep.SHARE_SONGS },
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun StepRow(
    number: Int,
    title: String,
    done: Boolean,
    current: Boolean,
    supporting: String? = null,
    progress: Float? = null,
) {
    val colors = MaterialTheme.colorScheme
    val motion = InamiMotion.current
    val badge by animateColorAsState(
        when {
            done -> colors.primary
            current -> colors.tertiaryContainer
            else -> colors.surfaceContainerHighest
        },
        motion.effects(),
        label = "stepBadge",
    )
    Row(
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = if (supporting == null) Alignment.CenterVertically else Alignment.Top,
        modifier = Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
    ) {
        MorphingShapeBadge(
            from = MaterialShapes.Circle,
            to = MaterialShapes.Cookie9Sided,
            morphed = done,
            color = badge,
            modifier = Modifier.size(32.dp).clearAndSetSemantics {
                contentDescription = if (done) "Step $number, done" else "Step $number"
            },
        ) {
            AnimatedContent(done, transitionSpec = motion.crossfade(), label = "stepMark") { checked ->
                if (checked) {
                    Icon(Icons.Rounded.Check, contentDescription = null, tint = colors.onPrimary, modifier = Modifier.size(20.dp))
                } else {
                    Text(
                        number.toString(),
                        style = MaterialTheme.typography.labelLargeEmphasized,
                        color = if (current) colors.onTertiaryContainer else colors.onSurfaceVariant,
                    )
                }
            }
        }
        Column(Modifier.weight(1f).padding(top = if (supporting == null) 0.dp else 4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                title,
                style = if (current) MaterialTheme.typography.titleMediumEmphasized else MaterialTheme.typography.titleMedium,
            )
            if (supporting != null) Text(supporting, style = MaterialTheme.typography.bodyMedium)
            if (progress != null) {
                val shown by animateFloatAsState(progress, motion.effects(), label = "ownSongs")
                LinearWavyProgressIndicator(
                    progress = { shown.coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                )
            }
        }
    }
}
