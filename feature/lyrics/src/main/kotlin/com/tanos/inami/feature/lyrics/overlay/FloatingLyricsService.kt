package com.tanos.inami.feature.lyrics.overlay

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.os.Build
import android.os.IBinder
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.core.app.NotificationCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.LifecycleService
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import androidx.compose.runtime.CompositionLocalProvider
import com.tanos.inami.data.LyricsRepository
import com.tanos.inami.data.PlayerController
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.designsystem.InamiTheme
import com.tanos.inami.model.Lyrics
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.ExperimentalCoroutinesApi
import javax.inject.Inject
import kotlin.math.roundToInt

data class FloatingLyricsWindow(
    val lines: List<String>,
    val activeIndex: Int,
)

@OptIn(ExperimentalCoroutinesApi::class)
@AndroidEntryPoint
class FloatingLyricsService :
    LifecycleService(),
    SavedStateRegistryOwner,
    ViewModelStoreOwner {

    @Inject lateinit var playerController: PlayerController
    @Inject lateinit var lyricsRepository: LyricsRepository
    @Inject lateinit var settingsRepository: SettingsRepository
    @Inject lateinit var sponsorBlock: com.tanos.inami.data.SponsorBlockRepository

    private val savedStateRegistryController = SavedStateRegistryController.create(this)
    override val savedStateRegistry: SavedStateRegistry
        get() = savedStateRegistryController.savedStateRegistry

    override val viewModelStore: ViewModelStore = ViewModelStore()

    private lateinit var windowManager: WindowManager
    private var composeView: ComposeView? = null
    private lateinit var layoutParams: WindowManager.LayoutParams

    private val style: StateFlow<FloatingLyricsStyle> by lazy {
        settingsRepository.observeSettings()
            .map { it.toFloatingLyricsStyle() }
            .distinctUntilChanged()
            .stateIn(
                lifecycleScope,
                SharingStarted.WhileSubscribed(5_000),
                com.tanos.inami.model.AppSettings().toFloatingLyricsStyle(),
            )
    }

    private val window: StateFlow<FloatingLyricsWindow?> by lazy {
        playerController.state
            .distinctUntilChanged { a, b -> a.currentSong?.id == b.currentSong?.id }
            .flatMapLatest { playback ->
                val song = playback.currentSong ?: return@flatMapLatest flowOf<Lyrics>(Lyrics.None)
                lyricsRepository.observeLyrics(song.id)
            }
            .let { lyricsFlow -> combineWindow(lyricsFlow) }
            .distinctUntilChanged()
            .stateIn(lifecycleScope, SharingStarted.WhileSubscribed(5_000), null)
    }

    private fun combineWindow(lyricsFlow: Flow<Lyrics>) =
        combine(
            lyricsFlow,
            combine(
                playerController.positionState,
                settingsRepository.observeSettings().map { it.lyricsTimingOffsetMs }.distinctUntilChanged(),
                sponsorBlock.timeline,
            ) { position, offset, _ -> sponsorBlock.lyricsPosition(position.positionMs) + offset }.distinctUntilChanged(),
            playerController.state.map { it.isPlaying }.distinctUntilChanged(),
        ) { lyrics, positionMs, isPlaying ->
            when {
                !isPlaying -> null
                lyrics is Lyrics.Synced -> {
                    val lines = lyrics.lines
                    val activeIndex = lines.indexOfLast { it.startMs <= positionMs }
                    if (activeIndex < 0) {
                        null
                    } else {
                        FloatingLyricsWindow(
                            lines = lines.map { it.text },
                            activeIndex = activeIndex,
                        )
                    }
                }
                else -> null
            }
        }

    override fun onCreate() {
        super.onCreate()
        savedStateRegistryController.performRestore(null)
        startForegroundOverlay()
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        // throw SecurityException / BadTokenException). Stop cleanly instead.
        if (!OverlayPermission.canDrawOverlays(this)) {
            stopSelf()
            return Service.START_NOT_STICKY
        }
        if (composeView == null) {
            addOverlay()
        }
        return Service.START_STICKY
    }

    private fun addOverlay() {
        val view = ComposeView(this).apply {
            setViewTreeLifecycleOwner(this@FloatingLyricsService)
            setViewTreeSavedStateRegistryOwner(this@FloatingLyricsService)
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                CompositionLocalProvider(
                    LocalViewModelStoreOwner provides this@FloatingLyricsService,
                ) {
                    InamiTheme {
                        val currentStyle by style.collectAsStateWithLifecycle()
                        val currentWindow by window.collectAsStateWithLifecycle()
                        val shown = currentWindow
                        composeView?.visibility = if (shown == null) View.GONE else View.VISIBLE
                        if (shown != null) {
                            FloatingLyricsOverlayContent(
                                lines = shown.lines,
                                activeIndex = shown.activeIndex,
                                style = currentStyle,
                            )
                        }
                    }
                }
            }
        }
        composeView = view

        layoutParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = 120
        }

        attachDragHandling(view)
        windowManager.addView(view, layoutParams)
    }

    private fun attachDragHandling(view: ComposeView) {
        var initialX = 0
        var initialY = 0
        var touchX = 0f
        var touchY = 0f
        view.setOnTouchListener { v, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    initialX = layoutParams.x
                    initialY = layoutParams.y
                    touchX = event.rawX
                    touchY = event.rawY
                    true
                }

                MotionEvent.ACTION_MOVE -> {
                    if (style.value.locked) {
                        false
                    } else {
                        layoutParams.x = initialX + (event.rawX - touchX).roundToInt()
                        layoutParams.y = initialY + (event.rawY - touchY).roundToInt()
                        if (composeView != null) windowManager.updateViewLayout(v, layoutParams)
                        true
                    }
                }

                MotionEvent.ACTION_UP -> {
                    val moved = kotlin.math.hypot(
                        (event.rawX - touchX).toDouble(),
                        (event.rawY - touchY).toDouble(),
                    )
                    moved > 16.0
                }

                else -> false
            }
        }
    }

    private fun startForegroundOverlay() {
        val channelId = ensureChannel()
        val notification: Notification = NotificationCompat.Builder(this, channelId)
            .setContentTitle("Floating lyrics")
            .setContentText("Showing synced lyrics over other apps")
            .setSmallIcon(android.R.drawable.ic_menu_view)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun ensureChannel(): String {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(NotificationManager::class.java)
            if (manager.getNotificationChannel(CHANNEL_ID) == null) {
                manager.createNotificationChannel(
                    NotificationChannel(
                        CHANNEL_ID,
                        "Floating lyrics",
                        NotificationManager.IMPORTANCE_LOW,
                    ),
                )
            }
        }
        return CHANNEL_ID
    }

    override fun onBind(intent: Intent): IBinder? {
        super.onBind(intent)
        return null
    }

    override fun onDestroy() {
        composeView?.let { view ->
            runCatching { windowManager.removeView(view) }
            composeView = null
        }
        viewModelStore.clear()
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL_ID = "floating_lyrics"
        private const val NOTIFICATION_ID = 4203

        fun start(context: Context): Boolean {
            if (!OverlayPermission.canDrawOverlays(context)) return false
            val intent = Intent(context, FloatingLyricsService::class.java)
            // Foreground service must be started while app is allowed to; callers should invoke this
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
            return true
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, FloatingLyricsService::class.java))
        }
    }
}
