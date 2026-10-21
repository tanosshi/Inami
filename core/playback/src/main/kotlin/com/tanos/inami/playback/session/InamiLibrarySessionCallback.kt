package com.tanos.inami.playback.session

import android.os.Bundle
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.CommandButton
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionError
import androidx.media3.session.SessionResult
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.tanos.inami.playback.R

@UnstableApi
class InamiLibrarySessionCallback(
    private val handler: Handler,
) : androidx.media3.session.MediaLibraryService.MediaLibrarySession.Callback {

    interface Handler {
        fun onSleepStart(durationMs: Long, fadeOut: Boolean)
        fun onSleepEndOfTrack()
        fun onSleepExtend(extraMs: Long)
        fun onSleepCancel()
        fun onToggleNormalize(enabled: Boolean)
        fun onToggleShuffle()
        fun onCycleAutoplay()
        fun onExactNextSeek()
        fun onToggleAmbience()
        /**
         * What to play when a headset or the system's media controls press play with nothing queued;
         * [isForPlayback] is false when the system only wants metadata for its resumption card.
         */
        fun resumptionQueue(isForPlayback: Boolean): ListenableFuture<MediaSession.MediaItemsWithStartPosition>
        fun onControllerConnected(session: MediaSession, controller: MediaSession.ControllerInfo)
    }

    override fun onPlaybackResumption(
        mediaSession: MediaSession,
        controller: MediaSession.ControllerInfo,
        isForPlayback: Boolean,
    ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> = handler.resumptionQueue(isForPlayback)

    override fun onPostConnect(session: MediaSession, controller: MediaSession.ControllerInfo) {
        handler.onControllerConnected(session, controller)
    }

    override fun onConnect(
        session: MediaSession,
        controller: MediaSession.ControllerInfo,
    ): MediaSession.ConnectionResult {
        // A controller sees the current item's address; for another device's song that is a one-off session
        // URL (I02). Only this app, the system, Android Auto and apps the user trusts with media may connect.
        val trusted = controller.isTrusted || session.isMediaNotificationController(controller) ||
            session.isAutoCompanionController(controller) || session.isAutomotiveController(controller)
        if (!trusted) return MediaSession.ConnectionResult.reject()
        val sessionCommands = MediaSession.ConnectionResult.DEFAULT_SESSION_AND_LIBRARY_COMMANDS
            .buildUpon()
            .also { builder -> InamiCommands.ALL.forEach(builder::add) }
            .build()

        return MediaSession.ConnectionResult.AcceptedResultBuilder(session)
            .setAvailableSessionCommands(sessionCommands)
            .setCustomLayout(customLayout())
            .build()
    }

    override fun onCustomCommand(
        session: MediaSession,
        controller: MediaSession.ControllerInfo,
        customCommand: SessionCommand,
        args: Bundle,
    ): ListenableFuture<SessionResult> {
        when (customCommand.customAction) {
            InamiCommands.ACTION_SLEEP_START -> handler.onSleepStart(
                durationMs = args.getLong(InamiCommands.KEY_DURATION_MS, DEFAULT_SLEEP_MS),
                fadeOut = args.getBoolean(InamiCommands.KEY_FADE_OUT, true),
            )
            InamiCommands.ACTION_SLEEP_END_OF_TRACK -> handler.onSleepEndOfTrack()
            InamiCommands.ACTION_SLEEP_EXTEND -> handler.onSleepExtend(
                args.getLong(InamiCommands.KEY_DURATION_MS, DEFAULT_EXTEND_MS),
            )
            InamiCommands.ACTION_SLEEP_CANCEL -> handler.onSleepCancel()
            InamiCommands.ACTION_TOGGLE_NORMALIZE -> handler.onToggleNormalize(
                args.getBoolean(InamiCommands.KEY_ENABLED, true),
            )
            InamiCommands.ACTION_TOGGLE_SHUFFLE -> handler.onToggleShuffle()
            InamiCommands.ACTION_CYCLE_AUTOPLAY -> handler.onCycleAutoplay()
            InamiCommands.ACTION_EXACT_NEXT_SEEK -> handler.onExactNextSeek()
            InamiCommands.ACTION_TOGGLE_AMBIENCE -> handler.onToggleAmbience()
            else -> return Futures.immediateFuture(
                SessionResult(SessionError.ERROR_NOT_SUPPORTED),
            )
        }
        return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
    }

    private fun customLayout(): List<CommandButton> = listOf(
        CommandButton.Builder(CommandButton.ICON_UNDEFINED)
            .setDisplayName("Sleep timer")
            .setSessionCommand(InamiCommands.SLEEP_END_OF_TRACK)
            .setCustomIconResId(R.drawable.ic_playback_sleep_timer)
            .build(),
        CommandButton.Builder(CommandButton.ICON_UNDEFINED)
            .setDisplayName("Normalize")
            .setSessionCommand(InamiCommands.TOGGLE_NORMALIZE)
            .setCustomIconResId(R.drawable.ic_playback_normalize)
            .build(),
    )

    private companion object {
        const val DEFAULT_SLEEP_MS = 30 * 60 * 1000L
        const val DEFAULT_EXTEND_MS = 5 * 60 * 1000L
    }
}
