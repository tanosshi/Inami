package com.tanos.inami.playback.controller

import android.content.ComponentName
import android.content.Context
import android.os.Bundle
import android.os.Looper
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import com.tanos.inami.model.PlaybackState
import com.tanos.inami.playback.InamiPlaybackService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** What every part of the player shares: the connection to the playback service, and the state screens watch. */
@UnstableApi
internal class PlayerSession(private val context: Context, val scope: CoroutineScope) {
    interface Events {
        val playerListener: Player.Listener
        fun onConnected(controller: MediaController)
        fun onExtrasChanged(controller: MediaController, extras: Bundle)
        fun onDisconnected()
    }

    lateinit var events: Events

    val state = MutableStateFlow(PlaybackState())
    var controller: MediaController? = null
        private set

    /** The song that waits for its audio address before it can play. */
    var pendingStreamMediaId: String? = null

    private var connectJob: Job? = null
    private val pendingActions = mutableListOf<(MediaController) -> Unit>()

    private val sessionListener = object : MediaController.Listener {
        override fun onExtrasChanged(controller: MediaController, extras: Bundle) = events.onExtrasChanged(controller, extras)

        override fun onDisconnected(controller: MediaController) {
            if (this@PlayerSession.controller === controller) forgetController()
        }
    }

    /** Runs [action] on the main thread with the playback service's player, connecting first when needed. */
    fun whenConnected(action: (MediaController) -> Unit = {}) {
        controller?.let { c ->
            if (Looper.myLooper() == Looper.getMainLooper()) action(c) else scope.launch { action(c) }
            return
        }
        pendingActions += action
        if (connectJob?.isActive == true) return
        connectJob = scope.launch {
            val token = SessionToken(context, ComponentName(context, InamiPlaybackService::class.java))
            val future: ListenableFuture<MediaController> =
                MediaController.Builder(context, token)
                    .setListener(sessionListener)
                    .buildAsync()
            val c = future.await()
            controller = c
            c.addListener(events.playerListener)
            events.onConnected(c)
            pendingActions.toList().also { pendingActions.clear() }
                .forEach { pending -> pending(c) }
        }
    }

    /**
     * Lets go of the playback service while nothing plays. The connection alone keeps a stopped service alive, so
     * without this a paused app swiped out of recents would hold its player forever. The next command reconnects.
     */
    fun disconnectWhileIdle() {
        val current = controller ?: return
        if (current.playWhenReady && current.playbackState != Player.STATE_ENDED) return
        forgetController()
        current.removeListener(events.playerListener)
        current.release()
    }

    fun release() {
        connectJob?.cancel()
        scope.launch {
            controller?.let {
                it.removeListener(events.playerListener)
                it.release()
            }
            controller = null
        }
    }

    private fun forgetController() {
        controller = null
        connectJob = null
        events.onDisconnected()
        state.value = state.value.copy(isPlaying = false, isBuffering = false)
    }
}
