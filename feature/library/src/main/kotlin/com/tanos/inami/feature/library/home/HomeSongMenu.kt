package com.tanos.inami.feature.library.home

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Indication
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.model.Song
import com.tanos.inami.model.SongSource
import com.tanos.inami.model.onlineSongId
import com.tanos.inami.model.onlineTrackKey

/** A long-pressed Home song and how Home itself would start it. */
@Immutable
internal class HomeSongMenu(val song: Song, val play: () -> Unit)

/** Opens the song sheet; null where Home is only previewed, so long press does nothing there. */
internal val LocalHomeSongMenu = staticCompositionLocalOf<((HomeSongMenu) -> Unit)?> { null }

/** Tap plays, long press opens the same song sheet as a library row. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun Modifier.homeSongClickable(
    song: Song,
    onClick: () -> Unit,
    interactionSource: MutableInteractionSource? = null,
    indication: Indication? = null,
): Modifier {
    val haptic = LocalHapticController.current
    val openMenu = LocalHomeSongMenu.current
    val tap = {
        haptic.quickClick()
        onClick()
    }
    val longPress = openMenu?.let { open ->
        {
            haptic.sectionOpen()
            open(HomeSongMenu(song, onClick))
        }
    }
    return if (interactionSource == null) {
        combinedClickable(role = Role.Button, onLongClickLabel = SONG_MENU_LABEL.takeIf { longPress != null }, onLongClick = longPress, onClick = tap)
    } else {
        combinedClickable(
            interactionSource = interactionSource,
            indication = indication,
            role = Role.Button,
            onLongClickLabel = SONG_MENU_LABEL.takeIf { longPress != null },
            onLongClick = longPress,
            onClick = tap,
        )
    }
}

/** A Last.fm pick known only by name, as a song the sheet can show and play. */
internal fun lastFmSong(title: String, artist: String, artwork: String?, durationMs: Long = 0L): Song = Song(
    id = onlineSongId(onlineTrackKey(title, artist)),
    title = title,
    artist = artist,
    album = "",
    durationMs = durationMs,
    artworkUri = artwork,
    sourceUri = "",
    source = SongSource.STREAM,
)

internal const val SONG_MENU_LABEL = "Song options"
