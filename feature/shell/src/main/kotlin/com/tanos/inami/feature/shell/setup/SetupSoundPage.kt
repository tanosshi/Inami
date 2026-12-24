package com.tanos.inami.feature.shell.setup

import android.content.pm.PackageManager
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.HighQuality
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.feature.shell.device.DeviceCapabilitiesUiState
import com.tanos.inami.feature.shell.device.DeviceCapabilitiesViewModel
import com.tanos.inami.feature.shell.device.khz
import com.tanos.inami.playback.audio.AndroidOutputKind

/** What this phone and whatever is plugged into it can do. Nothing to choose: Inami asks when a DAC shows up. */
@Composable
internal fun SetupSoundPage(modifier: Modifier = Modifier, viewModel: DeviceCapabilitiesViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val packages = LocalContext.current.packageManager
    val usbHost = remember(packages) { packages.hasSystemFeature(PackageManager.FEATURE_USB_HOST) }
    SetupPageLayout(
        page = SetupPage.SOUND,
        title = "How good this phone sounds",
        subtitle = "Inami plays every file at full quality. What you hear depends on where the sound comes out.",
        modifier = modifier,
    ) {
        OutputNow(state, onRetry = viewModel::load)
        SetupGroupTitle("Good to know")
        SetupSegmentedColumn {
            SetupSegment(index = 0, count = NOTES) {
                SetupFeatureLine(Icons.Rounded.HighQuality, "Lossless files", "FLAC, ALAC, WAV and DSD play without losing anything on the way out of the file.")
            }
            SetupSegment(index = 1, count = NOTES) {
                SetupFeatureLine(
                    Icons.Rounded.Usb,
                    "USB DAC",
                    if (usbHost) {
                        "Plug one in while Inami is open. It asks once whether to play straight to it, past Android's mixer."
                    } else {
                        "This phone can't talk to a DAC over USB."
                    },
                )
            }
            SetupSegment(index = 2, count = NOTES) {
                SetupFeatureLine(Icons.Rounded.Bluetooth, "Bluetooth", "Music is squeezed again on the way to the headphones. A cable keeps every bit.")
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun OutputNow(state: DeviceCapabilitiesUiState, onRetry: () -> Unit) {
    val motion = InamiMotion.current
    val haptic = LocalHapticController.current
    Surface(
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        shape = MaterialTheme.shapes.extraLargeIncreased,
        modifier = Modifier.fillMaxWidth(),
    ) {
        AnimatedContent(
            targetState = state,
            contentKey = { it.route?.name to it.failed },
            transitionSpec = { fadeIn(motion.effects()) togetherWith fadeOut(motion.fastEffects()) },
            contentAlignment = Alignment.CenterStart,
            label = "setupOutput",
            modifier = Modifier.heightIn(min = 132.dp).padding(20.dp).semantics { liveRegion = LiveRegionMode.Polite },
        ) { now ->
            val route = now.route
            when {
                now.failed -> Column {
                    Text("This phone didn't say what it can do.", style = MaterialTheme.typography.bodyLarge)
                    TextButton(
                        onClick = {
                            haptic.quickClick()
                            onRetry()
                        },
                        shapes = ButtonDefaults.shapes(),
                    ) { Text("Try again") }
                }
                route == null -> Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    LoadingIndicator(color = MaterialTheme.colorScheme.onPrimaryContainer)
                }
                else -> Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(route.name, style = MaterialTheme.typography.titleMediumEmphasized)
                    Text(khz(route.mixerRateHz), style = MaterialTheme.typography.displayMediumEmphasized)
                    Text(outputSentence(route.kind, route.mixerRateHz), style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
}

internal fun outputSentence(kind: AndroidOutputKind, rateHz: Int): String = when {
    kind == AndroidOutputKind.BLUETOOTH -> "Connected over Bluetooth right now."
    kind == AndroidOutputKind.USB -> "Connected over USB. Head to Settings › Audio output to play straight to it."
    rateHz >= HI_RES_RATE -> "That is hi-res. Songs up to this rate reach the output untouched."
    else -> "More than a CD needs. Hi-res files are converted down to this cleanly."
}

private const val NOTES = 3
private const val HI_RES_RATE = 88_200
