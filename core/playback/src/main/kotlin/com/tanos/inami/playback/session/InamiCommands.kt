package com.tanos.inami.playback.session

import android.os.Bundle
import androidx.media3.session.SessionCommand

object InamiCommands {
    const val ACTION_SLEEP_START = "com.tanos.inami.SLEEP_START"
    const val ACTION_SLEEP_END_OF_TRACK = "com.tanos.inami.SLEEP_END_OF_TRACK"
    const val ACTION_SLEEP_EXTEND = "com.tanos.inami.SLEEP_EXTEND"
    const val ACTION_SLEEP_CANCEL = "com.tanos.inami.SLEEP_CANCEL"
    const val ACTION_TOGGLE_NORMALIZE = "com.tanos.inami.TOGGLE_NORMALIZE"
    const val ACTION_TOGGLE_SHUFFLE = "com.tanos.inami.TOGGLE_SHUFFLE"
    const val ACTION_CYCLE_AUTOPLAY = "com.tanos.inami.CYCLE_AUTOPLAY"
    const val ACTION_EXACT_NEXT_SEEK = "com.tanos.inami.EXACT_NEXT_SEEK"
    const val ACTION_TOGGLE_AMBIENCE = "com.tanos.inami.TOGGLE_AMBIENCE"

    const val KEY_DURATION_MS = "duration_ms"
    const val KEY_FADE_OUT = "fade_out"
    const val KEY_ENABLED = "enabled"

    val SLEEP_START = SessionCommand(ACTION_SLEEP_START, Bundle.EMPTY)
    val SLEEP_END_OF_TRACK = SessionCommand(ACTION_SLEEP_END_OF_TRACK, Bundle.EMPTY)
    val SLEEP_EXTEND = SessionCommand(ACTION_SLEEP_EXTEND, Bundle.EMPTY)
    val SLEEP_CANCEL = SessionCommand(ACTION_SLEEP_CANCEL, Bundle.EMPTY)
    val TOGGLE_NORMALIZE = SessionCommand(ACTION_TOGGLE_NORMALIZE, Bundle.EMPTY)
    val TOGGLE_SHUFFLE = SessionCommand(ACTION_TOGGLE_SHUFFLE, Bundle.EMPTY)
    val CYCLE_AUTOPLAY = SessionCommand(ACTION_CYCLE_AUTOPLAY, Bundle.EMPTY)
    val EXACT_NEXT_SEEK = SessionCommand(ACTION_EXACT_NEXT_SEEK, Bundle.EMPTY)
    val TOGGLE_AMBIENCE = SessionCommand(ACTION_TOGGLE_AMBIENCE, Bundle.EMPTY)

    val ALL: List<SessionCommand> = listOf(
        SLEEP_START,
        SLEEP_END_OF_TRACK,
        SLEEP_EXTEND,
        SLEEP_CANCEL,
        TOGGLE_NORMALIZE,
        TOGGLE_SHUFFLE,
        CYCLE_AUTOPLAY,
        EXACT_NEXT_SEEK,
        TOGGLE_AMBIENCE,
    )
}
