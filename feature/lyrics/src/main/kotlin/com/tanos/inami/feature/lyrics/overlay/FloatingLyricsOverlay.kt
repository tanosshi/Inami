package com.tanos.inami.feature.lyrics.overlay

import android.content.Context
import android.graphics.PixelFormat
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.media3.common.Player
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.tanos.inami.data.LyricsRepository
import com.tanos.inami.data.PlayerController
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.SponsorBlockRepository
import com.tanos.inami.designsystem.InamiTheme
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.Lyrics
import com.tanos.inami.playback.PlaybackSessionListener
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class FloatingLyricsWindow(
    val lines: List<String>,
    val activeIndex: Int,
)

/**
 * Floating lyrics window that lives inside the playback service's lifetime instead of a foreground service of its
 * own. The window only shows while music plays, and the playback service is already in the foreground then, so no
 * `specialUse` foreground service (which Play grants only with a written justification and a video) is needed.
 */
@Singleton
class FloatingLyricsOverlay @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val playerController: PlayerController,
    private val lyricsRepository: LyricsRepository,
    private val settingsRepository: SettingsRepository,
    private val sponsorBlock: SponsorBlockRepository,
) : PlaybackSessionListener {
    private var host: OverlayHost? = null

    override fun onSessionCreated(player: Player) {
        if (host == null) host = OverlayHost().also(OverlayHost::start)
    }

    override fun onSessionReleased() {
        host?.stop()
        host = null
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private inner class OverlayHost : LifecycleOwner, SavedStateRegistryOwner, ViewModelStoreOwner {
        private val lifecycleRegistry = LifecycleRegistry(this)
        private val savedStateController = SavedStateRegistryController.create(this)
        override val lifecycle: Lifecycle get() = lifecycleRegistry
        override val savedStateRegistry: SavedStateRegistry get() = savedStateController.savedStateRegistry
        override val viewModelStore = ViewModelStore()

        private val windowManager = context.getSystemService(WindowManager::class.java)
        private var view: ComposeView? = null

        // Kept across hide/show so a dragged window comes back where the user left it.
        private val layoutParams = WindowManager.LayoutParams(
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

        private val style: StateFlow<FloatingLyricsStyle> = settingsRepository.observeSettings()
            .map { it.toFloatingLyricsStyle() }
            .distinctUntilChanged()
            .stateIn(lifecycleScope, SharingStarted.WhileSubscribed(5_000), AppSettings().toFloatingLyricsStyle())

        private val window: StateFlow<FloatingLyricsWindow?> = playerController.state
            .distinctUntilChanged { a, b -> a.currentSong?.id == b.currentSong?.id }
            .flatMapLatest { playback ->
                val song = playback.currentSong ?: return@flatMapLatest flowOf<Lyrics>(Lyrics.None)
                lyricsRepository.observeLyrics(song.id)
            }
            .let(::combineWindow)
            .distinctUntilChanged()
            .stateIn(lifecycleScope, SharingStarted.WhileSubscribed(5_000), null)

        fun start() {
            savedStateController.performRestore(null)
            lifecycleRegistry.currentState = Lifecycle.State.RESUMED
            NotificationManagerCompat.from(context).deleteNotificationChannel(LEGACY_CHANNEL_ID)
            lifecycleScope.launch {
                combine(
                    settingsRepository.observeSettings().map { it.floatingLyricsEnabled }.distinctUntilChanged(),
                    playerController.state.map { it.isPlaying }.distinctUntilChanged(),
                ) { enabled, playing -> enabled && playing }
                    .distinctUntilChanged()
                    // Permission is re-read on every play, so granting or revoking it applies on the next song start.
                    .collect { wanted -> if (wanted && OverlayPermission.canDrawOverlays(context)) show() else hide() }
            }
        }

        fun stop() {
            hide()
            lifecycleRegistry.currentState = Lifecycle.State.DESTROYED
            viewModelStore.clear()
        }

        private fun combineWindow(lyricsFlow: Flow<Lyrics>) =
            combine(
                lyricsFlow,
                combine(
                    playerController.positionState,
                    settingsRepository.observeSettings().map { it.lyricsTimingOffsetMs }.distinctUntilChanged(),
                    sponsorBlock.timeline,
                ) { position, offset, _ -> sponsorBlock.lyricsPosition(position.positionMs) + offset }
                    .distinctUntilChanged(),
                playerController.state.map { it.isPlaying }.distinctUntilChanged(),
            ) { lyrics, positionMs, isPlaying ->
                if (!isPlaying || lyrics !is Lyrics.Synced) return@combine null
                val activeIndex = lyrics.lines.indexOfLast { it.startMs <= positionMs }
                if (activeIndex < 0) null else FloatingLyricsWindow(lyrics.lines.map { it.text }, activeIndex)
            }

        private fun show() {
            if (view != null) return
            val created = ComposeView(context).apply {
                setViewTreeLifecycleOwner(this@OverlayHost)
                setViewTreeSavedStateRegistryOwner(this@OverlayHost)
                setViewTreeViewModelStoreOwner(this@OverlayHost)
                setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
                visibility = View.GONE
                setContent {
                    CompositionLocalProvider(LocalViewModelStoreOwner provides this@OverlayHost) {
                        InamiTheme {
                            val currentStyle by style.collectAsStateWithLifecycle()
                            val shown by window.collectAsStateWithLifecycle()
                            visibility = if (shown == null) View.GONE else View.VISIBLE
                            shown?.let {
                                FloatingLyricsOverlayContent(
                                    lines = it.lines,
                                    activeIndex = it.activeIndex,
                                    style = currentStyle,
                                )
                            }
                        }
                    }
                }
            }
            attachDragHandling(created)
            // The permission can be revoked between the check and this call.
            if (runCatching { windowManager.addView(created, layoutParams) }.isSuccess) view = created
        }

        private fun hide() {
            val current = view ?: return
            view = null
            runCatching { windowManager.removeViewImmediate(current) }
        }

        private fun attachDragHandling(target: ComposeView) {
            var initialX = 0
            var initialY = 0
            var touchX = 0f
            var touchY = 0f
            target.setOnTouchListener { v, event ->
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
                            if (view === v) windowManager.updateViewLayout(v, layoutParams)
                            true
                        }
                    }

                    MotionEvent.ACTION_UP ->
                        hypot((event.rawX - touchX).toDouble(), (event.rawY - touchY).toDouble()) > DRAG_SLOP_PX

                    else -> false
                }
            }
        }
    }

    private companion object {
        // Channel of the removed floating-lyrics foreground service; deleted so it doesn't linger in system settings.
        const val LEGACY_CHANNEL_ID = "floating_lyrics"
        const val DRAG_SLOP_PX = 16.0
    }
}
