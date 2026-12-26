package com.tanos.inami.playback.session

import android.os.Bundle
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.CommandButton
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaLibraryService.LibraryParams
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionError
import androidx.media3.session.SessionResult
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.tanos.inami.playback.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.guava.future
import kotlinx.coroutines.launch

@UnstableApi
class InamiLibrarySessionCallback(
    private val handler: Handler,
    private val ownPackage: String,
    private val library: CarLibrary,
    private val scope: CoroutineScope,
) : MediaLibrarySession.Callback {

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
        /** The songs behind an item another app named by its library address or by what the user said. */
        fun requestedQueue(item: MediaItem): ListenableFuture<MediaSession.MediaItemsWithStartPosition>
        fun onControllerConnected(session: MediaSession, controller: MediaSession.ControllerInfo)

        /** A control used from outside the app's own UI ([source]: notification, auto, headset or another app). */
        fun onExternalControl(source: String, action: String) = Unit
    }

    private val sessionCommands = MediaSession.ConnectionResult.DEFAULT_SESSION_AND_LIBRARY_COMMANDS
        .buildUpon()
        .also { builder -> InamiCommands.ALL.forEach(builder::add) }
        .build()

    private val platformQueueReaders = HashSet<MediaSession.ControllerInfo>()

    override fun onPlayerInteractionFinished(
        session: MediaSession,
        controllerInfo: MediaSession.ControllerInfo,
        playerCommands: Player.Commands,
    ) {
        val source = controlSource(session, controllerInfo) ?: return
        for (index in 0 until playerCommands.size()) {
            commandName(playerCommands.get(index))?.let { handler.onExternalControl(source, it) }
        }
    }

    /** Null for the app itself: its own buttons are already counted where they are pressed. */
    private fun controlSource(session: MediaSession, controller: MediaSession.ControllerInfo): String? = when {
        session.isMediaNotificationController(controller) -> "notification"
        session.isAutomotiveController(controller) || session.isAutoCompanionController(controller) -> "auto"
        controller.packageName == ownPackage -> null
        controller.packageName == MediaSession.ControllerInfo.LEGACY_CONTROLLER_PACKAGE_NAME ||
            controller.packageName == "com.android.bluetooth" -> "headset"
        else -> "app:${controller.packageName.take(60)}"
    }

    private fun commandName(command: Int): String? = when (command) {
        Player.COMMAND_PLAY_PAUSE -> "playPause"
        Player.COMMAND_STOP -> "stop"
        Player.COMMAND_SEEK_TO_NEXT, Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM -> "next"
        Player.COMMAND_SEEK_TO_PREVIOUS, Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM -> "previous"
        Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM -> "seek"
        Player.COMMAND_SEEK_FORWARD -> "seekForward"
        Player.COMMAND_SEEK_BACK -> "seekBack"
        Player.COMMAND_SET_SHUFFLE_MODE -> "shuffle"
        Player.COMMAND_SET_REPEAT_MODE -> "repeat"
        Player.COMMAND_SEEK_TO_MEDIA_ITEM -> "queueJump"
        Player.COMMAND_SET_MEDIA_ITEM, Player.COMMAND_CHANGE_MEDIA_ITEMS -> "setQueue"
        else -> null
    }

    override fun onGetLibraryRoot(
        session: MediaLibrarySession,
        browser: MediaSession.ControllerInfo,
        params: LibraryParams?,
    ): ListenableFuture<LibraryResult<MediaItem>> = Futures.immediateFuture(
        LibraryResult.ofItem(library.root, LibraryParams.Builder().setExtras(library.rootExtras).build()),
    )

    override fun onGetItem(
        session: MediaLibrarySession,
        browser: MediaSession.ControllerInfo,
        mediaId: String,
    ): ListenableFuture<LibraryResult<MediaItem>> = scope.future {
        library.item(mediaId)?.let { LibraryResult.ofItem(it, null) } ?: LibraryResult.ofError(SessionError.ERROR_BAD_VALUE)
    }

    override fun onGetChildren(
        session: MediaLibrarySession,
        browser: MediaSession.ControllerInfo,
        parentId: String,
        page: Int,
        pageSize: Int,
        params: LibraryParams?,
    ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> = scope.future {
        val node = CarNode.parse(parentId) ?: return@future LibraryResult.ofError(SessionError.ERROR_BAD_VALUE)
        LibraryResult.ofItemList(library.children(node).page(page, pageSize), params)
    }

    override fun onSearch(
        session: MediaLibrarySession,
        browser: MediaSession.ControllerInfo,
        query: String,
        params: LibraryParams?,
    ): ListenableFuture<LibraryResult<Void>> {
        scope.launch {
            session.notifySearchResultChanged(browser, query, library.songs(CarNode.Search(query)).size, params)
        }
        return Futures.immediateFuture(LibraryResult.ofVoid(params))
    }

    override fun onGetSearchResult(
        session: MediaLibrarySession,
        browser: MediaSession.ControllerInfo,
        query: String,
        page: Int,
        pageSize: Int,
        params: LibraryParams?,
    ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> = scope.future {
        LibraryResult.ofItemList(library.children(CarNode.Search(query)).page(page, pageSize), params)
    }

    /** The app hands over complete items; a car or an assistant only names what it wants. */
    override fun onSetMediaItems(
        mediaSession: MediaSession,
        controller: MediaSession.ControllerInfo,
        mediaItems: List<MediaItem>,
        startIndex: Int,
        startPositionMs: Long,
    ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
        val asked = mediaItems.singleOrNull()?.takeIf { it.localConfiguration == null }
            ?: return super.onSetMediaItems(mediaSession, controller, mediaItems, startIndex, startPositionMs)
        return handler.requestedQueue(asked)
    }

    private fun List<MediaItem>.page(page: Int, size: Int): List<MediaItem> {
        val from = page.toLong() * size
        return if (from >= this.size) emptyList() else subList(from.toInt(), minOf(from + size, this.size.toLong()).toInt())
    }

    override fun onPlaybackResumption(
        mediaSession: MediaSession,
        controller: MediaSession.ControllerInfo,
        isForPlayback: Boolean,
    ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> = handler.resumptionQueue(isForPlayback)

    override fun onPostConnect(session: MediaSession, controller: MediaSession.ControllerInfo) {
        handler.onControllerConnected(session, controller)
        if (controller in platformQueueReaders) refreshPlatformQueue(session)
    }

    override fun onDisconnected(session: MediaSession, controller: MediaSession.ControllerInfo) {
        if (platformQueueReaders.remove(controller)) refreshPlatformQueue(session)
    }

    /**
     * The platform session's queue is republished whole over binder on every timeline change, including
     * shuffle-order-only changes (each smart shuffle plan), which stalled the main thread for long queues. Only
     * car controllers show it, so the notification controller, which the platform session mirrors, gets the
     * timeline only while one is connected.
     */
    private fun platformPlayerCommands(): Player.Commands =
        if (platformQueueReaders.isEmpty()) PLATFORM_COMMANDS_WITHOUT_QUEUE
        else MediaSession.ConnectionResult.DEFAULT_PLAYER_COMMANDS

    private fun refreshPlatformQueue(session: MediaSession) {
        val notification = session.mediaNotificationControllerInfo ?: return
        session.setAvailableCommands(notification, sessionCommands, platformPlayerCommands())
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
        if (session.isAutoCompanionController(controller) || session.isAutomotiveController(controller)) {
            platformQueueReaders += controller
        }
        return MediaSession.ConnectionResult.AcceptedResultBuilder(session)
            .setAvailableSessionCommands(sessionCommands)
            .setCustomLayout(customLayout())
            .also { builder ->
                if (session.isMediaNotificationController(controller)) {
                    builder.setAvailablePlayerCommands(platformPlayerCommands())
                }
            }
            .build()
    }

    override fun onCustomCommand(
        session: MediaSession,
        controller: MediaSession.ControllerInfo,
        customCommand: SessionCommand,
        args: Bundle,
    ): ListenableFuture<SessionResult> {
        controlSource(session, controller)?.let { source ->
            handler.onExternalControl(source, customCommand.customAction.substringAfterLast('.'))
        }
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
        val PLATFORM_COMMANDS_WITHOUT_QUEUE: Player.Commands =
            MediaSession.ConnectionResult.DEFAULT_PLAYER_COMMANDS.buildUpon()
                .remove(Player.COMMAND_GET_TIMELINE)
                .build()
    }
}
