package com.tanos.inami.feature.shell.headgestures

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.BluetoothSearching
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.BluetoothDisabled
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Earbuds
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.NetworkCheck
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.SensorsOff
import androidx.compose.material.icons.filled.SpatialAudioOff
import androidx.compose.material.icons.filled.SpatialTracking
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.RevealColumn
import com.tanos.inami.designsystem.component.rememberLastShown
import com.tanos.inami.designsystem.theme.WarningSeed
import com.tanos.inami.designsystem.theme.cardShapes
import com.tanos.inami.designsystem.theme.rememberCustomColorRoles
import com.tanos.inami.feature.shell.R
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.StateFlow

/** Everything the card can ask the screen to do; Activity-level intents live in the screen. */
internal class CompatibilityActions(
    val connect: () -> Unit,
    val requestPermission: () -> Unit,
    val openAppSettings: () -> Unit,
    val enableBluetooth: () -> Unit,
    val openBluetoothSettings: () -> Unit,
    val retry: () -> Unit,
    val refreshDeviceInfo: () -> Unit,
    val showCompatibleModels: () -> Unit,
    val fixIt: () -> Unit,
    val dismissFix: () -> Unit,
)

private data class CompatibilityCopy(
    val icon: ImageVector,
    val title: String,
    val body: String,
    val tone: Tone,
)

private enum class Tone { NEUTRAL, WARNING, ERROR }

private class ToneColors(val container: Color, val content: Color, val badge: Color, val onBadge: Color)

/** Material has no warning role; amber is harmonised into the current scheme as its own tonal roles. */
@Composable
private fun toneColors(tone: Tone): ToneColors {
    val colors = MaterialTheme.colorScheme
    val warning = rememberCustomColorRoles(WarningSeed)
    return when (tone) {
        Tone.ERROR -> ToneColors(colors.errorContainer, colors.onErrorContainer, colors.error, colors.onError)
        Tone.NEUTRAL -> ToneColors(colors.surfaceContainerHigh, colors.onSurface, colors.secondaryContainer, colors.onSecondaryContainer)
        Tone.WARNING -> ToneColors(warning.container, warning.onContainer, warning.color, warning.onColor)
    }
}

private fun Compatibility.presentation(): CompatibilityCopy = when (this) {
    Compatibility.NoHardware -> CompatibilityCopy(
        Icons.Filled.BluetoothDisabled,
        "This device can't talk to earbuds.",
        "Head gestures need Bluetooth, which this device doesn't have.",
        tone = Tone.NEUTRAL,
    )
    Compatibility.BluetoothOff -> CompatibilityCopy(
        Icons.Filled.BluetoothDisabled,
        "Bluetooth is off.",
        "Turn it on and I'll look for your buds.",
        tone = Tone.ERROR,
    )
    is Compatibility.PermissionMissing -> CompatibilityCopy(
        Icons.Filled.Bluetooth,
        "Got Galaxy Buds with head tracking?",
        "Inami reads head movement from those only. Other earbuds, such as AirPods, Sony or Bose, don't work here. " +
            if (permanentlyDenied) {
                "Android won't ask again, so allow Nearby devices for Inami in app settings."
            } else {
                "Android asks for Nearby devices next. It's only used to talk to buds you've already paired."
            },
        tone = Tone.NEUTRAL,
    )
    Compatibility.NoBuds -> CompatibilityCopy(
        Icons.Filled.Headphones,
        "Put your buds in.",
        "Put your Galaxy Buds in and I'll find your head. They need to be paired and connected.",
        tone = Tone.NEUTRAL,
    )
    is Compatibility.NotConnected -> CompatibilityCopy(
        Icons.Filled.Earbuds,
        "Connect to ${device.name}",
        "Head gestures read motion from your buds. The Galaxy Buds app disconnects while they run.",
        tone = Tone.NEUTRAL,
    )
    is Compatibility.Connecting -> CompatibilityCopy(
        Icons.AutoMirrored.Filled.BluetoothSearching,
        if (reconnecting) "Reconnecting to ${device.name}…" else "Saying hi to ${device.name}…",
        "Opening the head-tracking line.",
        tone = Tone.NEUTRAL,
    )
    is Compatibility.Unsupported -> CompatibilityCopy(
        Icons.Filled.SpatialAudioOff,
        "These earbuds don't share head tracking.",
        "${device.name} didn't answer on Samsung's head-tracking line, the only one Inami can read. " +
            "If they are Galaxy Buds, refresh the device info first.",
        tone = Tone.ERROR,
    )
    is Compatibility.Busy -> CompatibilityCopy(
        Icons.Filled.Earbuds,
        "Another app is holding your buds' line.",
        if (retrying) {
            "Galaxy Wearable may be using it right now. I'll keep trying for a bit."
        } else {
            "Galaxy Wearable may be using it right now. Try again in a moment."
        },
        tone = Tone.ERROR,
    )
    is Compatibility.NoData -> CompatibilityCopy(
        Icons.Filled.SpatialTracking,
        "Your buds aren't sharing movement yet.",
        when (wearing) {
            false -> "Wear both buds. They only track your head while they're in your ears."
            true -> "Both buds are in. Restarting head tracking usually wakes the sensor."
            null -> "Wear both buds, then restart head tracking."
        },
        tone = Tone.ERROR,
    )
    is Compatibility.SensorStuck -> CompatibilityCopy(
        Icons.Filled.SensorsOff,
        "The motion sensor got stuck.",
        "Take your buds out, put them back in, then restart head tracking.",
        tone = Tone.ERROR,
    )
    is Compatibility.Patchy -> CompatibilityCopy(
        Icons.Filled.NetworkCheck,
        "Signal is patchy.",
        "Only ${rateHz.roundToInt()} updates a second${if (dropRatio > 0f) ", ${(dropRatio * 100).roundToInt()}% dropped" else ""}. " +
            "Keep your phone closer, out of a back pocket.",
        tone = Tone.WARNING,
    )
    is Compatibility.OneBud -> CompatibilityCopy(
        Icons.Filled.Earbuds,
        "One bud in · less precise",
        "I can still follow your head, but gestures are steadier with both buds in.",
        tone = Tone.WARNING,
    )
    is Compatibility.Live -> CompatibilityCopy(
        Icons.Filled.SpatialTracking,
        "Head tracking is live · ${rateHz.roundToInt()}/s",
        "That's you! Try looking around.",
        tone = Tone.NEUTRAL,
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun HeadCompatibilityCard(
    compatibility: Compatibility,
    fixRun: FixRun?,
    pose: StateFlow<StagePose>,
    actions: CompatibilityActions,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val motion = InamiMotion.current
    val shownRun = rememberLastShown(fixRun)
    val copy = compatibility.presentation()
    val tone = toneColors(copy.tone)
    val container by animateColorAsState(tone.container, motion.effects(), label = "compatibilityContainer")
    val content by animateColorAsState(tone.content, motion.effects(), label = "compatibilityContent")
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = cardShapes.extraLarge,
        color = container,
        contentColor = content,
    ) {
        RevealColumn(
            Modifier.padding(20.dp).semantics { liveRegion = LiveRegionMode.Polite },
            spacing = 14.dp,
        ) {
            AnimatedContent(
                targetState = compatibility::class to copy,
                transitionSpec = {
                    (fadeIn(motion.effects()) + scaleIn(motion.spatial(), initialScale = 0.96f)) togetherWith
                        fadeOut(motion.fastEffects())
                },
                contentKey = { it.first },
                label = "compatibilityHeader",
            ) { (_, shown) ->
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    StatusBadge(compatibility, shown, pose)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(shown.title, style = MaterialTheme.typography.titleMediumEmphasized)
                        Text(
                            shown.body,
                            style = MaterialTheme.typography.bodyMedium,
                            color = content.copy(alpha = 0.8f),
                        )
                    }
                }
            }
            AnimatedVisibility(
                visible = fixRun != null,
                enter = expandVertically(motion.spatial()) + fadeIn(motion.effects()),
                exit = shrinkVertically(motion.spatial()) + fadeOut(motion.fastEffects()),
            ) {
                shownRun?.let { FixChecklist(it, compatibility, actions) }
            }
            AnimatedVisibility(
                visible = fixRun == null,
                enter = expandVertically(motion.spatial()) + fadeIn(motion.effects()),
                exit = shrinkVertically(motion.spatial()) + fadeOut(motion.fastEffects()),
            ) {
                CompatibilityButtons(compatibility, actions)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun StatusBadge(compatibility: Compatibility, copy: CompatibilityCopy, pose: StateFlow<StagePose>) {
    val tone = toneColors(copy.tone)
    when (compatibility) {
        is Compatibility.Connecting -> LoadingIndicator(Modifier.size(48.dp))
        is Compatibility.Live -> LivePulse(pose)
        else -> Box(
            Modifier
                .size(48.dp)
                .background(
                    tone.badge,
                    MaterialShapes.Cookie9Sided.toShape(),
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                copy.icon,
                contentDescription = null,
                tint = tone.onBadge,
            )
        }
    }
}

/** A tiny dot that blinks once per sample, without recomposing. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun LivePulse(pose: StateFlow<StagePose>) {
    val colors = MaterialTheme.colorScheme
    val blink = remember { Animatable(0f) }
    val motion = InamiMotion.current
    LaunchedEffect(pose) {
        pose.collect {
            blink.snapTo(1f)
            blink.animateTo(0f, motion.slowEffects())
        }
    }
    Box(
        Modifier.size(48.dp).background(colors.primaryContainer, MaterialShapes.Cookie12Sided.toShape()),
        contentAlignment = Alignment.Center,
    ) {
        Icon(Icons.Filled.SpatialTracking, contentDescription = null, tint = colors.onPrimaryContainer)
        Box(
            Modifier
                .align(Alignment.TopEnd)
                .padding(4.dp)
                .size(10.dp)
                .graphicsLayer {
                    alpha = 0.35f + 0.65f * blink.value
                    val scale = 1f + 0.5f * blink.value
                    scaleX = scale
                    scaleY = scale
                }
                .background(colors.primary, CircleShape),
        )
    }
}

@Composable
private fun CompatibilityButtons(compatibility: Compatibility, actions: CompatibilityActions) {
    val haptic = LocalHapticController.current
    fun tap(action: () -> Unit): () -> Unit = {
        haptic.quickClick()
        action()
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        when (compatibility) {
            Compatibility.NoHardware, is Compatibility.Live, is Compatibility.Connecting, is Compatibility.OneBud -> Unit
            is Compatibility.NotConnected -> PrimaryAction(stringResource(R.string.shell_connect), tap(actions.connect))
            Compatibility.BluetoothOff -> PrimaryAction(stringResource(R.string.shell_turn_on), tap(actions.enableBluetooth))
            is Compatibility.PermissionMissing -> {
                if (compatibility.permanentlyDenied) {
                    PrimaryAction(stringResource(R.string.head_open_app_settings), tap(actions.openAppSettings))
                } else {
                    PrimaryAction(stringResource(R.string.shell_allow), tap(actions.requestPermission))
                }
                ModelsAction(tap(actions.showCompatibleModels))
            }
            Compatibility.NoBuds -> {
                PrimaryAction(stringResource(R.string.head_bluetooth_settings), tap(actions.openBluetoothSettings))
                ModelsAction(tap(actions.showCompatibleModels))
            }
            is Compatibility.Unsupported -> {
                PrimaryAction(stringResource(R.string.head_fix_it_for_me), tap(actions.fixIt))
                SecondaryAction(stringResource(R.string.head_refresh_device_info), tap(actions.refreshDeviceInfo))
                ModelsAction(tap(actions.showCompatibleModels))
            }
            is Compatibility.Busy -> {
                PrimaryAction(stringResource(R.string.head_fix_it_for_me), tap(actions.fixIt))
                SecondaryAction(stringResource(R.string.shell_try_again), tap(actions.retry))
            }
            is Compatibility.NoData, is Compatibility.SensorStuck, is Compatibility.Patchy -> {
                PrimaryAction(stringResource(R.string.head_fix_it_for_me), tap(actions.fixIt))
                SecondaryAction(stringResource(R.string.head_restart_head_tracking), tap(actions.retry))
            }
        }
    }
}

@Composable
private fun ModelsAction(onClick: () -> Unit) {
    TextButton(onClick = onClick, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.head_which_buds_work)) }
}

@Composable
private fun PrimaryAction(label: String, onClick: () -> Unit) {
    Button(onClick = onClick, shapes = ButtonDefaults.shapes()) { Text(label) }
}

@Composable
private fun SecondaryAction(label: String, onClick: () -> Unit) {
    FilledTonalButton(onClick = onClick, shapes = ButtonDefaults.shapes()) { Text(label) }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun FixChecklist(run: FixRun, compatibility: Compatibility, actions: CompatibilityActions) {
    val motion = InamiMotion.current
    val haptic = LocalHapticController.current
    val progress by animateFloatAsState(run.progress.coerceAtLeast(0.04f), motion.spatial(), label = "fixProgress")
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        LinearWavyProgressIndicator(progress = { if (run.finished) 1f else progress }, modifier = Modifier.fillMaxWidth())
        run.steps.forEach { step -> FixStepRow(step) }
        if (run.finished) {
            val manual = when {
                run.fixed -> null
                compatibility is Compatibility.NoData && compatibility.wearing != true -> stringResource(R.string.head_one_thing_left_wear_both_buds)
                compatibility is Compatibility.SensorStuck -> stringResource(R.string.head_one_thing_left_take_your_buds_out)
                compatibility is Compatibility.NoBuds -> stringResource(R.string.head_one_thing_left_connect_your_buds_in)
                compatibility is Compatibility.Busy -> stringResource(R.string.head_something_else_still_holds_the_line_close)
                else -> stringResource(R.string.head_that_didnt_do_it_re_seat_your)
            }
            Text(
                if (run.fixed) stringResource(R.string.head_fixed_thats_you) else manual.orEmpty(),
                style = MaterialTheme.typography.titleSmallEmphasized,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!run.fixed && compatibility is Compatibility.NoBuds) {
                    PrimaryAction(stringResource(R.string.head_open_bluetooth_settings)) {
                        haptic.quickClick()
                        actions.openBluetoothSettings()
                    }
                }
                if (!run.fixed) {
                    OutlinedButton(onClick = { haptic.quickClick(); actions.fixIt() }, shapes = ButtonDefaults.shapes()) {
                        Text(stringResource(R.string.shell_run_again))
                    }
                }
                TextButton(onClick = { haptic.quickClick(); actions.dismissFix() }, shapes = ButtonDefaults.shapes()) {
                    Text(stringResource(R.string.shell_done))
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun FixStepRow(step: FixStep) {
    val colors = MaterialTheme.colorScheme
    val motion = InamiMotion.current
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        AnimatedContent(
            targetState = step.status,
            transitionSpec = {
                (fadeIn(motion.effects()) + scaleIn(motion.spatial(), initialScale = 0.4f)) togetherWith fadeOut(motion.fastEffects())
            },
            label = "fixStepIcon",
        ) { status ->
            when (status) {
                FixStatus.RUNNING -> ContainedLoadingIndicator(Modifier.size(32.dp))
                else -> {
                    val (icon, container, tint) = when (status) {
                        FixStatus.DONE -> Triple(Icons.Filled.Check, colors.primary, colors.onPrimary)
                        FixStatus.FAILED -> Triple(Icons.Filled.Close, colors.error, colors.onError)
                        FixStatus.SKIPPED -> Triple(Icons.Filled.Remove, colors.surfaceVariant, colors.onSurfaceVariant)
                        else -> Triple(null, colors.surfaceVariant, Color.Unspecified)
                    }
                    Box(
                        Modifier.size(32.dp).background(
                            container,
                            if (status == FixStatus.DONE) MaterialShapes.Cookie4Sided.toShape() else CircleShape,
                        ),
                        contentAlignment = Alignment.Center,
                    ) {
                        icon?.let { Icon(it, contentDescription = null, tint = tint, modifier = Modifier.size(18.dp)) }
                    }
                }
            }
        }
        Text(
            step.kind.label,
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.alpha(if (step.status == FixStatus.SKIPPED) 0.6f else 1f),
        )
    }
}
