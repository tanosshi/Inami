package com.tanos.inami.feature.shell.uipresets

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.BedtimeOff
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.app.LocalBackendUiPolicy
import com.tanos.inami.designsystem.component.ArtworkImage
import com.tanos.inami.designsystem.component.InamiActionSheet
import com.tanos.inami.designsystem.component.InamiArtworkShapes
import com.tanos.inami.designsystem.component.SheetAction
import com.tanos.inami.feature.library.browse.SongActionsViewModel
import com.tanos.inami.feature.player.ambience.AmbienceSheet
import com.tanos.inami.feature.player.PlayerUiState
import com.tanos.inami.feature.player.SpeedPitchSheet
import com.tanos.inami.feature.player.TrimSheet
import com.tanos.inami.feature.player.summary

internal class PlayerSleepAction(val active: Boolean, val onToggle: () -> Unit)

private enum class PlayerTool { SPEED, TRIM, AMBIENCE }

/** The More menu of the Classic and Minimalist players, with the sheets it opens. */
@Composable
internal fun PresetPlayerMenu(
    open: Boolean,
    state: PlayerUiState,
    lyricsShown: Boolean,
    onDismiss: () -> Unit,
    /** Null hides the row. */
    onToggleLyrics: (() -> Unit)?,
    onOpenQueue: (() -> Unit)?,
    sleep: PlayerSleepAction? = null,
) {
    var tool by rememberSaveable { mutableStateOf<PlayerTool?>(null) }
    if (open) {
        PresetPlayerMenuSheet(
            state = state,
            lyricsShown = lyricsShown,
            onDismiss = onDismiss,
            onTool = { tool = it },
            onToggleLyrics = onToggleLyrics,
            onOpenQueue = onOpenQueue,
            sleep = sleep,
        )
    }
    when (tool) {
        null -> Unit
        PlayerTool.SPEED -> SpeedPitchSheet(onDismiss = { tool = null })
        PlayerTool.TRIM -> TrimSheet(onDismiss = { tool = null })
        PlayerTool.AMBIENCE -> AmbienceSheet(onDismiss = { tool = null })
    }
}

@Composable
private fun PresetPlayerMenuSheet(
    state: PlayerUiState,
    lyricsShown: Boolean,
    onDismiss: () -> Unit,
    onTool: (PlayerTool) -> Unit,
    onToggleLyrics: (() -> Unit)?,
    onOpenQueue: (() -> Unit)?,
    sleep: PlayerSleepAction?,
    songActions: SongActionsViewModel = hiltViewModel(),
) {
    val song = state.currentSong
    val trims by songActions.trims.collectAsStateWithLifecycle()
    val trim = song?.let { trims[it.id] }?.rangeText
    val speed = state.rate.summary()
    val canTrim = song != null && LocalBackendUiPolicy.current.localFiles
    InamiActionSheet(
        title = song?.title ?: "Nothing is playing",
        subtitle = song?.artist,
        primary = buildList {
            add(
                SheetAction("Speed and pitch", Icons.Rounded.Speed, shortLabel = "Speed", value = speed, emphasized = speed != null) {
                    onTool(PlayerTool.SPEED)
                },
            )
            if (canTrim) {
                add(
                    SheetAction("Trim", Icons.Rounded.ContentCut, value = trim, emphasized = trim != null) { onTool(PlayerTool.TRIM) },
                )
            }
            add(
                SheetAction(
                    "Ambience",
                    Icons.Rounded.GraphicEq,
                    value = "On".takeIf { state.ambienceOn },
                    emphasized = state.ambienceOn,
                ) { onTool(PlayerTool.AMBIENCE) },
            )
        },
        groups = listOf(
            buildList {
                onToggleLyrics?.let {
                    add(SheetAction(if (lyricsShown) "Hide lyrics" else "Show lyrics", Icons.Rounded.Lyrics, onClick = it))
                }
                onOpenQueue?.let { add(SheetAction("Up next", Icons.AutoMirrored.Rounded.QueueMusic, onClick = it)) }
            },
            buildList {
                sleep?.let {
                    add(
                        SheetAction(
                            if (it.active) "Cancel sleep timer" else "Sleep at end of track",
                            if (it.active) Icons.Rounded.BedtimeOff else Icons.Rounded.Bedtime,
                            onClick = it.onToggle,
                        ),
                    )
                }
            },
        ),
        onDismiss = onDismiss,
        artwork = { ArtworkImage(song?.artworkUri, null, it, shape = InamiArtworkShapes.thumbnail) },
    )
}
