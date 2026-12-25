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
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.ambience.AmbienceStatus
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.feature.player.ambience.AmbienceSoundGrid
import com.tanos.inami.feature.player.ambience.AmbienceViewModel
import com.tanos.inami.feature.player.ambience.ambienceStatusText
import com.tanos.inami.feature.shell.R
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
        title = stringResource(R.string.setup_tap_one_and_listen),
        subtitle = stringResource(R.string.setup_every_sound_works_offline_on_its_own),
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
            if (state.isOn || state.blockedByDirectOutput) ambienceStatusText(state, settings) else stringResource(R.string.setup_tap_it_again_to_stop),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        SetupGroupTitle(stringResource(R.string.setup_how_it_behaves))
        SetupSegmentedColumn {
            SetupSwitchItem(
                index = 0,
                count = 2,
                icon = Icons.Rounded.Headphones,
                title = stringResource(R.string.setup_keep_playing_with_music),
                description = stringResource(R.string.setup_quieter_under_songs_and_videos),
                checked = settings.keepPlayingWithMedia,
                onCheckedChange = { on -> ambience.update { it.copy(keepPlayingWithMedia = on) } },
            )
            SetupSwitchItem(
                index = 1,
                count = 2,
                icon = Icons.Rounded.Lock,
                title = stringResource(R.string.setup_stop_when_the_phone_locks),
                checked = settings.stopWhenLocked,
                onCheckedChange = { on -> ambience.update { it.copy(stopWhenLocked = on) } },
            )
        }
        if (canAddAmbienceTile && !settings.tilePromptShown) {
            SetupGroupTitle(stringResource(R.string.shell_quick_access))
            SetupSegment(index = 0, count = 1) {
                SetupFeatureLine(Icons.Rounded.Widgets, stringResource(R.string.setup_a_button_in_quick_settings), stringResource(R.string.setup_pull_down_from_the_top_of_the))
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
                    ) { Text(stringResource(R.string.setup_add_the_button)) }
                }
            }
        }
    }
}
