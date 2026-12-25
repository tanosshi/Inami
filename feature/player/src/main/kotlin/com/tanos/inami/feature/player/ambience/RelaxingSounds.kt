package com.tanos.inami.feature.player.ambience

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.ambience.AmbienceStatus
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.model.AmbienceSound

/** The sounds in one row: a tap plays, a tap on the one that plays stops it. */
@Composable
fun RelaxingSoundsRow(
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    viewModel: AmbienceViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val motion = InamiMotion.current
    val available = !state.blockedByDirectOutput
    Column(modifier) {
        LazyRow(contentPadding = contentPadding, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            items(AmbienceSound.entries, key = { it.name }) { sound ->
                val on = state.isOn && sound == state.sound
                AmbienceSoundTile(
                    sound = sound,
                    selected = on,
                    playing = on && state.status == AmbienceStatus.PLAYING,
                    enabled = available,
                    onClick = { if (on) viewModel.toggle() else viewModel.select(sound) },
                    modifier = Modifier.width(TileWidth),
                )
            }
        }
        // A lit, turning tile already says what plays; words are only for a sound that stays silent.
        val silence = state.silenceReason()?.takeIf { state.isOn || !available }
        var shownReason by remember { mutableStateOf("") }
        if (silence != null) shownReason = silence
        AnimatedVisibility(
            visible = silence != null,
            enter = fadeIn(motion.effects()) + expandVertically(motion.spatial()),
            exit = fadeOut(motion.fastEffects()) + shrinkVertically(motion.spatial()),
        ) {
            Text(
                shownReason,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(contentPadding).padding(top = 8.dp),
            )
        }
    }
}

private val TileWidth = 80.dp
