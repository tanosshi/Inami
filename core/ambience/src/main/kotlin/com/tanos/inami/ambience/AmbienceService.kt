package com.tanos.inami.ambience

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.text.format.DateFormat
import android.util.Log
import android.view.KeyEvent
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import androidx.media3.common.Player
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaStyleNotificationHelper
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.util.Date
import javax.inject.Inject

/**
 * Keeps Ambience alive in the background. With no music playing it shows a media card (or, when the user turned
 * the card off, a silent notification); while music plays only the silent notification Android requires remains.
 */
@AndroidEntryPoint
class AmbienceService : Service() {

    @Inject internal lateinit var engine: AmbienceEngine

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var session: MediaSession? = null
    private var sessionPlayer: AmbienceSessionPlayer? = null
    private var foreground = false
    private var rendered: Render? = null

    private data class Render(val state: AmbienceState, val musicPlaying: Boolean, val mediaCard: Boolean)

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createChannels()
        scope.launch {
            combine(
                engine.state,
                engine.musicPlaying,
                engine.settings.map { it.mediaCard }.distinctUntilChanged(),
                ::Render,
            ).collect(::render)
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> enterForeground(notificationFor(currentRender()))
            ACTION_TOGGLE -> if (engine.state.value.status == AmbienceStatus.PLAYING) engine.pause() else engine.play()
            ACTION_STOP -> engine.stop()
        }
        if (engine.state.value.status == AmbienceStatus.STOPPED) finish()
        return START_NOT_STICKY
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        engine.stop()
    }

    override fun onDestroy() {
        scope.cancel()
        releaseSession()
        super.onDestroy()
    }

    private fun currentRender() = Render(engine.state.value, engine.musicPlaying.value, engine.settings.value.mediaCard)

    private fun render(render: Render) {
        if (render == rendered) return
        rendered = render
        if (render.state.status == AmbienceStatus.STOPPED) {
            finish()
            return
        }
        val notification = notificationFor(render)
        if (render.state.isOn) {
            enterForeground(notification)
        } else {
            if (foreground) {
                ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_DETACH)
                foreground = false
            }
            notificationManager().notify(NOTIFICATION_ID, notification)
        }
    }

    private fun enterForeground(notification: Notification) {
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK else 0
        try {
            ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, type)
            foreground = true
        } catch (e: IllegalStateException) {
            Log.w(TAG, "Ambience could not enter the foreground", e)
            engine.stop()
        }
    }

    private fun finish() {
        releaseSession()
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        notificationManager().cancel(NOTIFICATION_ID)
        foreground = false
        stopSelf()
    }

    private fun notificationFor(render: Render): Notification {
        val state = render.state
        val useCard = render.mediaCard && !render.musicPlaying
        val builder = NotificationCompat.Builder(this, if (useCard) CHANNEL_CARD else CHANNEL_SILENT)
            .setSmallIcon(R.drawable.ic_ambience)
            .setContentTitle(state.sound.label)
            .setContentText(statusText(state, render.musicPlaying))
            .setContentIntent(AmbienceIntents.quickPanel(this))
            .setDeleteIntent(serviceIntent(ACTION_STOP, REQUEST_DISMISS))
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setShowWhen(false)
            .setOngoing(state.isOn)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
        if (useCard) {
            val toggleIcon = if (state.status == AmbienceStatus.PLAYING) R.drawable.ic_ambience_pause else R.drawable.ic_ambience_play
            val toggleLabel = if (state.status == AmbienceStatus.PLAYING) "Pause" else "Play"
            builder
                .setCategory(NotificationCompat.CATEGORY_TRANSPORT)
                .addAction(toggleIcon, toggleLabel, serviceIntent(ACTION_TOGGLE, REQUEST_TOGGLE))
                .addAction(R.drawable.ic_ambience_stop, "Stop", serviceIntent(ACTION_STOP, REQUEST_STOP))
                .setStyle(MediaStyleNotificationHelper.MediaStyle(ensureSession(state)).setShowActionsInCompactView(0, 1))
        } else {
            releaseSession()
            builder
                .setCategory(NotificationCompat.CATEGORY_SERVICE)
                .setPriority(NotificationCompat.PRIORITY_MIN)
                .addAction(R.drawable.ic_ambience_stop, "Stop", serviceIntent(ACTION_STOP, REQUEST_STOP))
        }
        return builder.build()
    }

    private fun statusText(state: AmbienceState, musicPlaying: Boolean): String {
        val base = when {
            state.holdReason == AmbienceHoldReason.CALL -> "Paused during a call"
            state.holdReason == AmbienceHoldReason.MEDIA -> "Paused while media plays"
            state.status == AmbienceStatus.PAUSED -> "Paused"
            musicPlaying -> "Playing under your music"
            else -> "Ambience"
        }
        val endsAt = state.timerEndsAtMs ?: return base
        return "$base · stops at ${DateFormat.getTimeFormat(applicationContext).format(Date(endsAt))}"
    }

    private fun ensureSession(state: AmbienceState): MediaSession {
        val player = sessionPlayer ?: AmbienceSessionPlayer(engine).also { sessionPlayer = it }
        player.update(state)
        return session ?: MediaSession.Builder(this, player)
            .setId(SESSION_ID)
            .setSessionActivity(AmbienceIntents.quickPanel(this))
            .setCallback(HeadphoneButtons())
            .build()
            .also { session = it }
    }

    /** Android sends headphone buttons to the session that plays, which is Ambience as soon as the song is paused. */
    private inner class HeadphoneButtons : MediaSession.Callback {
        override fun onMediaButtonEvent(session: MediaSession, controllerInfo: MediaSession.ControllerInfo, intent: Intent): Boolean {
            val music = engine.pausedMusic ?: return false
            val key = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_KEY_EVENT, KeyEvent::class.java) ?: return false
            val action: Player.() -> Unit = when (key.keyCode) {
                KeyEvent.KEYCODE_MEDIA_PLAY, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_HEADSETHOOK -> Player::play
                KeyEvent.KEYCODE_MEDIA_NEXT -> Player::seekToNext
                KeyEvent.KEYCODE_MEDIA_PREVIOUS -> Player::seekToPrevious
                else -> return false
            }
            if (key.action == KeyEvent.ACTION_DOWN && key.repeatCount == 0) music.action()
            return true
        }
    }

    private fun releaseSession() {
        session?.release()
        session = null
        sessionPlayer?.release()
        sessionPlayer = null
    }

    private fun serviceIntent(action: String, requestCode: Int): PendingIntent = PendingIntent.getService(
        this,
        requestCode,
        Intent(this, AmbienceService::class.java).setAction(action),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun notificationManager(): NotificationManager = getSystemService(NotificationManager::class.java)

    private fun createChannels() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = notificationManager()
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_CARD, "Ambience", NotificationManager.IMPORTANCE_LOW).apply {
                description = "Controls for background sounds when no music is playing"
                setShowBadge(false)
            },
        )
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_SILENT, "Ambience (silent)", NotificationManager.IMPORTANCE_MIN).apply {
                description = "Keeps background sounds running without a media card"
                setShowBadge(false)
            },
        )
    }

    companion object {
        private const val TAG = "AmbienceService"
        private const val NOTIFICATION_ID = 0x41_4D_42
        private const val CHANNEL_CARD = "ambience"
        private const val CHANNEL_SILENT = "ambience_silent"
        private const val SESSION_ID = "inami_ambience"
        private const val ACTION_START = "com.tanos.inami.ambience.START"
        private const val ACTION_TOGGLE = "com.tanos.inami.ambience.TOGGLE"
        private const val ACTION_STOP = "com.tanos.inami.ambience.STOP"
        private const val REQUEST_TOGGLE = 1
        private const val REQUEST_STOP = 2
        private const val REQUEST_DISMISS = 3

        /** False when Android does not allow a foreground service to start right now. */
        internal fun start(context: Context): Boolean = try {
            ContextCompat.startForegroundService(context, Intent(context, AmbienceService::class.java).setAction(ACTION_START))
            true
        } catch (e: IllegalStateException) {
            Log.w(TAG, "Ambience could not start from the background", e)
            false
        }
    }
}
