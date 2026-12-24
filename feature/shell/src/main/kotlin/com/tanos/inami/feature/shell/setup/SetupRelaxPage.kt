package com.tanos.inami.feature.shell.setup

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.ambience.AmbienceStatus
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.feature.player.ambience.AmbienceSoundGrid
import com.tanos.inami.feature.player.ambience.AmbienceViewModel
import com.tanos.inami.feature.player.ambience.ambienceStatusText
import com.tanos.inami.feature.shell.settings.canAddAmbienceTile
import com.tanos.inami.feature.shell.settings.requestAddTile

/** Every sound plays the moment it is tapped. [shown] is false while the page is only being swiped past. */
@Composable
internal fun SetupRelaxPage(shown: Boolean, modifier: Modifier = Modifier, ambience: AmbienceViewModel = hiltViewModel()) {
    val state by ambience.state.collectAsStateWithLifecycle()
    val settings by ambience.settings.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val haptic = LocalHapticController.current
    var startedHere by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(shown) {
        // The controls stay behind on this page, so the sound does too.
        if (!shown && startedHere) {
            startedHere = false
            if (ambience.state.value.isOn) ambience.toggle()
        }
    }
    SetupPageLayout(
        page = SetupPage.RELAX,
        title = "Tap one and listen",
        subtitle = "Every sound works offline, on its own or quietly under your music.",
        modifier = modifier,
    ) {
        AmbienceSoundGrid(
            selected = state.sound.takeIf { state.isOn },
            playing = state.status == AmbienceStatus.PLAYING,
            enabled = !state.blockedByDirectOutput,
            onSelect = { sound ->
                if (state.isOn && state.sound == sound) {
                    ambience.toggle()
                } else {
                    startedHere = true
                    ambience.select(sound)
                }
            },
        )
        Text(
            if (state.isOn || state.blockedByDirectOutput) ambienceStatusText(state, settings) else "Tap it again to stop",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        SetupGroupTitle("How it behaves")
        SetupSegmentedColumn {
            SetupSwitchItem(
                index = 0,
                count = 2,
                icon = Icons.Rounded.Headphones,
                title = "Keep playing with music",
                description = "Quieter under songs and videos.",
                checked = settings.keepPlayingWithMedia,
                onCheckedChange = { on -> ambience.update { it.copy(keepPlayingWithMedia = on) } },
            )
            SetupSwitchItem(
                index = 1,
                count = 2,
                icon = Icons.Rounded.Lock,
                title = "Stop when the phone locks",
                checked = settings.stopWhenLocked,
                onCheckedChange = { on -> ambience.update { it.copy(stopWhenLocked = on) } },
            )
        }
        if (canAddAmbienceTile && !settings.tilePromptShown) {
            SetupGroupTitle("Quick access")
            SetupSegment(index = 0, count = 1) {
                SetupFeatureLine(Icons.Rounded.Widgets, "A button in quick settings", "Pull down from the top of the screen and tap Ambience.")
                Column(Modifier.fillMaxWidth()) {
                    FilledTonalButton(
                        onClick = {
                            haptic.quickClick()
                            requestAddTile(context) { added ->
                                if (added) {
                                    haptic.successPulse()
                                    ambience.update { it.copy(tilePromptShown = true) }
                                }
                            }
                        },
                        shapes = ButtonDefaults.shapes(),
                    ) { Text("Add the button") }
                }
            }
        }
    }
}
