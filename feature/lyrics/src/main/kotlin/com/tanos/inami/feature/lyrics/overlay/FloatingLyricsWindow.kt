package com.tanos.inami.feature.lyrics.overlay

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.Configuration
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.input.InputManager
import android.os.Build
import android.view.Display
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowInsets
import android.view.WindowManager
import android.widget.FrameLayout
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.spring
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.unit.IntSize
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.tanos.inami.designsystem.InamiHapticFeedback
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.InamiTheme
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.FLOATING_LYRICS_MIDDLE
import com.tanos.inami.model.FloatingLyricsLayout
import com.tanos.inami.model.FloatingLyricsSettings
import com.tanos.inami.model.FloatingLyricsSide
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * The window over other apps. It hangs from a screen edge through its gravity, so the system keeps it anchored while
 * the lyrics change size. [scope] must run on the main thread with a frame clock.
 */
internal class FloatingLyricsWindow(
    context: Context,
    private val scope: CoroutineScope,
    private val onMoved: (FloatingLyricsLayout) -> Unit,
) : LifecycleOwner, SavedStateRegistryOwner {
    private val lifecycleRegistry = LifecycleRegistry(this)
    private val savedStateController = SavedStateRegistryController.create(this)
    override val lifecycle: Lifecycle get() = lifecycleRegistry
    override val savedStateRegistry: SavedStateRegistry get() = savedStateController.savedStateRegistry

    private val windowContext = context.overlayWindowContext()
    private val windowManager = windowContext.getSystemService(WindowManager::class.java)
    private var root: Root? = null
    private var removal: Job? = null
    private var glide: Job? = null

    private var lines by mutableStateOf(emptyList<FloatingLyricLine>())
    private var shown by mutableStateOf(false)
    private var settings by mutableStateOf(AppSettings())
    private var layout by mutableStateOf(settings.floatingLyrics.layout)
    private var configuredLayout = layout
    private var screen = IntSize.Zero
    private var motion: InamiMotion? = null
    private var haptics: InamiHapticFeedback? = null

    private val params = WindowManager.LayoutParams(
        WindowManager.LayoutParams.WRAP_CONTENT,
        WindowManager.LayoutParams.WRAP_CONTENT,
        WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
        BASE_FLAGS,
        PixelFormat.TRANSLUCENT,
    ).apply {
        title = "Floating lyrics"
        // Full screen apps hide the system bars; the lyrics keep their place instead of jumping with them.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) isFitInsetsIgnoringVisibility = true
        // The system would otherwise glide the window after every resize, fighting the card's own animation.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) setCanPlayMoveAnimation(false)
    }

    init {
        savedStateController.performRestore(null)
        lifecycleRegistry.currentState = Lifecycle.State.RESUMED
    }

    fun configure(next: AppSettings) {
        val look = next.floatingLyrics
        val before = settings.floatingLyrics
        settings = next
        if (look.layout != configuredLayout) {
            configuredLayout = look.layout
            val moved = look.layout.verticalPermille != layout.verticalPermille || look.layout.side != layout.side ||
                look.layout.edgeGapDp != layout.edgeGapDp
            layout = look.layout
            root?.requestLayout()
            if (moved && root?.dragging != true) dock(animate = true)
        }
        if (before.locked != look.locked || before.opacityPercent != look.opacityPercent) {
            applyLook(look)
            push()
        }
    }

    fun show(next: List<FloatingLyricLine>) {
        removal?.cancel()
        removal = null
        lines = next
        shown = true
        if (root == null) attach()
    }

    fun hide() {
        if (root == null || removal != null) return
        shown = false
        removal = scope.launch {
            delay(EXIT_MS)
            removal = null
            detach()
        }
    }

    fun destroy() {
        removal?.cancel()
        detach()
        lifecycleRegistry.currentState = Lifecycle.State.DESTROYED
    }

    private fun attach() {
        screen = measureScreen()
        val created = Root(windowContext)
        created.setViewTreeLifecycleOwner(this)
        created.setViewTreeSavedStateRegistryOwner(this)
        created.addView(
            ComposeView(windowContext).apply {
                setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
                setContent {
                    InamiTheme(settings = settings, applySystemBarIcons = false) {
                        val currentMotion = InamiMotion.current
                        val currentHaptics = LocalHapticController.current
                        SideEffect {
                            motion = currentMotion
                            haptics = currentHaptics
                        }
                        FloatingLyricsCard(
                            lines = lines,
                            settings = settings.floatingLyrics.copy(layout = layout),
                            shown = shown,
                        )
                    }
                }
            },
        )
        root = created
        applyLook(settings.floatingLyrics)
        dock(animate = false)
        // The permission can be revoked between the check and this call.
        if (runCatching { windowManager.addView(created, params) }.isFailure) root = null
    }

    private fun detach() {
        glide?.cancel()
        val current = root ?: return
        root = null
        runCatching { windowManager.removeViewImmediate(current) }
    }

    private fun applyLook(look: FloatingLyricsSettings) {
        val opacity = look.opacityPercent / 100f
        if (look.locked) {
            params.flags = BASE_FLAGS or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
            // Android 12 drops touches that pass through a more opaque window, which would freeze the app underneath.
            params.alpha = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                opacity.coerceAtMost(
                    windowContext.getSystemService(InputManager::class.java).maximumObscuringOpacityForTouch,
                )
            } else {
                opacity
            }
        } else {
            params.flags = BASE_FLAGS
            params.alpha = opacity
        }
    }

    private fun push() {
        val current = root ?: return
        if (current.isAttachedToWindow) runCatching { windowManager.updateViewLayout(current, params) }
    }

    @SuppressLint("RtlHardcoded")
    private fun dock(animate: Boolean) {
        glide?.cancel()
        val current = root ?: return
        val left = currentLeft()
        val top = currentTop()
        params.gravity = when (layout.side) {
            FloatingLyricsSide.LEFT -> Gravity.LEFT
            FloatingLyricsSide.CENTER -> Gravity.CENTER_HORIZONTAL
            FloatingLyricsSide.RIGHT -> Gravity.RIGHT
        } or when (layout.verticalDock) {
            VerticalDock.TOP -> Gravity.TOP
            VerticalDock.MIDDLE -> Gravity.CENTER_VERTICAL
            VerticalDock.BOTTOM -> Gravity.BOTTOM
        }
        val target = Offset(
            if (layout.side == FloatingLyricsSide.CENTER) 0f else edgeGapPx().toFloat(),
            layout.verticalOffset(screen.height).toFloat(),
        )
        if (!animate || current.width == 0) {
            params.x = target.x.roundToInt()
            params.y = target.y.roundToInt()
            push()
            return
        }
        moveTo(left, top)
        push()
        glide = scope.launch {
            Animatable(Offset(params.x.toFloat(), params.y.toFloat()), Offset.VectorConverter)
                .animateTo(target, motion?.spatial() ?: spring()) {
                    params.x = value.x.roundToInt()
                    params.y = value.y.roundToInt()
                    push()
                }
        }
    }

    /** Puts the window's top left corner at a point on the screen, whatever edge it hangs from. */
    @SuppressLint("RtlHardcoded")
    private fun moveTo(left: Int, top: Int) {
        val width = root?.width ?: 0
        val height = root?.height ?: 0
        params.x = when (params.gravity and Gravity.HORIZONTAL_GRAVITY_MASK) {
            Gravity.LEFT -> left
            Gravity.RIGHT -> screen.width - left - width
            else -> left - (screen.width - width) / 2
        }
        params.y = when (params.gravity and Gravity.VERTICAL_GRAVITY_MASK) {
            Gravity.TOP -> top
            Gravity.BOTTOM -> screen.height - top - height
            else -> top - (screen.height - height) / 2
        }
    }

    @SuppressLint("RtlHardcoded")
    private fun currentLeft(): Int {
        val width = root?.width ?: 0
        val left = when (params.gravity and Gravity.HORIZONTAL_GRAVITY_MASK) {
            Gravity.LEFT -> params.x
            Gravity.RIGHT -> screen.width - params.x - width
            else -> (screen.width - width) / 2 + params.x
        }
        return left.coerceIn(0, (screen.width - width).coerceAtLeast(0))
    }

    private fun currentTop(): Int {
        val height = root?.height ?: 0
        val top = when (params.gravity and Gravity.VERTICAL_GRAVITY_MASK) {
            Gravity.TOP -> params.y
            Gravity.BOTTOM -> screen.height - params.y - height
            else -> (screen.height - height) / 2 + params.y
        }
        return top.coerceIn(0, (screen.height - height).coerceAtLeast(0))
    }

    private fun drop(movedX: Int) {
        val current = root ?: return
        val next = layout.droppedAt(
            drop = DropPoint(currentLeft(), currentTop(), current.width, current.height, movedX),
            screenWidth = screen.width,
            screenHeight = screen.height,
            edgeGap = edgeGapPx(),
            sideSlop = dp(SIDE_SLOP_DP),
            middleSlop = dp(MIDDLE_SLOP_DP),
        )
        if (next.side != layout.side || next.verticalPermille == FLOATING_LYRICS_MIDDLE) haptics?.dockIconMagnetismSoft()
        layout = next
        dock(animate = true)
        onMoved(next)
    }

    private fun edgeGapPx(): Int = dp(layout.edgeGapDp)

    private fun dp(value: Int): Int = (value * windowContext.resources.displayMetrics.density).roundToInt()

    private fun measureScreen(): IntSize {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            val metrics = windowContext.resources.displayMetrics
            return IntSize(metrics.widthPixels, metrics.heightPixels)
        }
        val metrics = windowManager.currentWindowMetrics
        val bars = metrics.windowInsets.getInsetsIgnoringVisibility(
            WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout(),
        )
        return IntSize(
            metrics.bounds.width() - bars.left - bars.right,
            metrics.bounds.height() - bars.top - bars.bottom,
        )
    }

    private inner class Root(context: Context) : FrameLayout(context) {
        private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
        private var downX = 0f
        private var downY = 0f
        private var startLeft = 0
        private var startTop = 0
        var dragging = false
            private set

        /**
         * A wrap-content window is first offered the width of a dialog and only gets more when a view says that is
         * too small. Compose never does, so this reports it and long lines can use the width the user chose.
         */
        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            val child = getChildAt(0)
            val widest = (screen.width * layout.maxWidthPercent / 100)
                .coerceAtMost(screen.width - if (layout.side == FloatingLyricsSide.CENTER) 0 else edgeGapPx())
                .coerceAtLeast(1)
            child.measure(MeasureSpec.makeMeasureSpec(widest, MeasureSpec.AT_MOST), heightMeasureSpec)
            setMeasuredDimension(
                resolveSizeAndState(child.measuredWidth, widthMeasureSpec, child.measuredState),
                resolveSizeAndState(child.measuredHeight, heightMeasureSpec, child.measuredState shl MEASURED_HEIGHT_STATE_SHIFT),
            )
        }

        override fun onConfigurationChanged(newConfig: Configuration) {
            super.onConfigurationChanged(newConfig)
            dragging = false
            screen = measureScreen()
            requestLayout()
            dock(animate = false)
        }

        override fun onInterceptTouchEvent(event: MotionEvent): Boolean = true

        @SuppressLint("ClickableViewAccessibility")
        override fun onTouchEvent(event: MotionEvent): Boolean {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    glide?.cancel()
                    downX = event.rawX
                    downY = event.rawY
                    startLeft = currentLeft()
                    startTop = currentTop()
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - downX
                    val dy = event.rawY - downY
                    if (!dragging && (abs(dx) > touchSlop || abs(dy) > touchSlop)) {
                        dragging = true
                        haptics?.microDialPrecision()
                    }
                    if (dragging) {
                        moveTo(
                            (startLeft + dx.roundToInt()).coerceIn(0, (screen.width - width).coerceAtLeast(0)),
                            (startTop + dy.roundToInt()).coerceIn(0, (screen.height - height).coerceAtLeast(0)),
                        )
                        push()
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> if (dragging) {
                    dragging = false
                    drop(movedX = (event.rawX - downX).roundToInt())
                } else {
                    dock(animate = true)
                }
            }
            return true
        }
    }

    private companion object {
        const val BASE_FLAGS = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
        const val EXIT_MS = 300L
        const val SIDE_SLOP_DP = 32
        const val MIDDLE_SLOP_DP = 20

        fun Context.overlayWindowContext(): Context {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return this
            val display = getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY) ?: return this
            return createDisplayContext(display)
                .createWindowContext(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, null)
        }
    }
}
