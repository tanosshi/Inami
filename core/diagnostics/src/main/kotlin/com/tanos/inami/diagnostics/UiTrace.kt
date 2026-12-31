package com.tanos.inami.diagnostics

import android.app.Activity
import android.app.Application
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import android.view.KeyboardShortcutGroup
import android.view.Menu
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.Window
import com.tanos.inami.common.diagnostics.PerfDiagnostics
import java.io.File
import kotlin.math.abs
import kotlin.math.hypot

/**
 * Writes down what the person did and what they saw: every tap with the thing it hit, swipes, dialogs and menus that
 * open and close, and a picture after each. Main thread only, apart from [problem].
 */
internal class UiTrace(
    private val app: Application,
    private val shots: ScreenShots,
    private val recording: () -> Boolean,
) : Application.ActivityLifecycleCallbacks {
    private val main = Handler(Looper.getMainLooper())
    private val touchSlop = ViewConfiguration.get(app).scaledTouchSlop

    private var resumed: Activity? = null
    private var known: Map<Int, String> = emptyMap()

    private val watch = object : Runnable {
        override fun run() {
            guarded(::lookAtWindows)
            if (resumed != null) main.postDelayed(this, WATCH_MS)
        }
    }

    /** Listens for as long as the app runs, so no screen is missed; what it sees is only kept while [recording]. */
    fun install() = app.registerActivityLifecycleCallbacks(this)

    /** Something went wrong elsewhere in the app; keeps a picture of how it looked. Any thread. */
    fun problem(kind: String) {
        main.postDelayed({ guarded { resumed?.let { shots.take(it, kind) } } }, SETTLE_MS)
    }

    /** The picture and the list of everything on screen, for a bug the person marks right now. */
    fun evidence(done: (picture: File?, outline: String) -> Unit) {
        val activity = resumed ?: return done(null, "")
        val outline = runCatching { ScreenReader.outline(activity) }.getOrElse { "Couldn't read the screen: $it" }
        shots.take(activity, "bug", always = true) { done(it, outline) }
    }

    override fun onActivityResumed(activity: Activity) {
        resumed = activity
        listenTo(activity.window)
        main.removeCallbacks(watch)
        main.post(watch)
        pictureAfter("resumed")
    }

    override fun onActivityPaused(activity: Activity) {
        if (resumed === activity) resumed = null
        main.removeCallbacks(watch)
    }

    override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
    override fun onActivityStarted(activity: Activity) = Unit
    override fun onActivityStopped(activity: Activity) = Unit
    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
    override fun onActivityDestroyed(activity: Activity) = Unit

    private fun listenTo(window: Window) {
        val callback = window.callback ?: return
        if (callback !is TouchTrace) window.callback = TouchTrace(callback, window)
    }

    private fun lookAtWindows() {
        val activity = resumed ?: return
        val now = ScreenReader.windows(activity).drop(1).associateBy(System::identityHashCode)
        for ((id, name) in known) {
            if (id !in now) PerfDiagnostics.event("window") { "change=closed name=${PerfDiagnostics.quote(name)}" }
        }
        val names = HashMap<Int, String>()
        for ((id, view) in now) {
            val old = known[id]
            if (old != null) {
                names[id] = old
                continue
            }
            ScreenReader.dialogWindow(view)?.let(::listenTo)
            val name = ScreenReader.texts(view).ifEmpty { view.javaClass.simpleName }
            names[id] = name
            PerfDiagnostics.event("window") { "change=opened name=${PerfDiagnostics.quote(name)}" }
        }
        if (names.keys != known.keys) shots.take(activity, "window")
        known = names
    }

    private fun pictureAfter(reason: String) {
        main.postDelayed(
            {
                guarded {
                    lookAtWindows()
                    resumed?.let { shots.take(it, reason) }
                }
            },
            SETTLE_MS,
        )
    }

    /** Recording must never be what breaks the app. */
    private inline fun guarded(block: () -> Unit) {
        if (!recording()) return
        runCatching(block).onFailure { android.util.Log.w("UiTrace", "Couldn't record the screen", it) }
    }

    private inner class TouchTrace(private val original: Window.Callback, private val window: Window) : Window.Callback by original {
        private var downX = 0f
        private var downY = 0f
        private var farthest = 0f
        private var fingers = 1
        private var marking = false

        override fun dispatchTouchEvent(event: MotionEvent): Boolean {
            if (marksBug(event)) return true
            guarded { note(event) }
            return original.dispatchTouchEvent(event)
        }

        /** Three fingers mark a bug where the button can't be reached: under a sheet or dialog. The app never sees that tap. */
        private fun marksBug(event: MotionEvent): Boolean {
            if (event.actionMasked == MotionEvent.ACTION_DOWN) marking = false
            if (event.actionMasked == MotionEvent.ACTION_POINTER_DOWN && event.pointerCount == 3 && !marking) {
                marking = true
                val cancel = MotionEvent.obtain(event).apply { action = MotionEvent.ACTION_CANCEL }
                original.dispatchTouchEvent(cancel)
                cancel.recycle()
                ProfiledDiagnostics.startBug()
            }
            return marking
        }

        private fun note(event: MotionEvent) {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.x
                    downY = event.y
                    farthest = 0f
                    fingers = 1
                }
                MotionEvent.ACTION_POINTER_DOWN -> fingers = maxOf(fingers, event.pointerCount)
                MotionEvent.ACTION_MOVE -> farthest = maxOf(farthest, hypot(event.x - downX, event.y - downY))
                MotionEvent.ACTION_UP -> {
                    val decor: View = window.decorView
                    val heldMs = event.eventTime - event.downTime
                    val gesture = when {
                        farthest > touchSlop -> swipeName(event.x - downX, event.y - downY)
                        heldMs >= ViewConfiguration.getLongPressTimeout() -> "hold"
                        else -> "tap"
                    }
                    PerfDiagnostics.event("touch") {
                        "gesture=$gesture ${ScreenReader.describeTarget(decor, downX, downY)} x=${downX.toInt()} y=${downY.toInt()} " +
                            "toX=${event.x.toInt()} toY=${event.y.toInt()} ms=$heldMs fingers=$fingers"
                    }
                    pictureAfter(gesture)
                }
                MotionEvent.ACTION_CANCEL -> PerfDiagnostics.event("touch") { "gesture=cancelled x=${downX.toInt()} y=${downY.toInt()}" }
            }
        }

        override fun dispatchKeyEvent(event: KeyEvent): Boolean {
            // Letters are what someone types and stay out of the log.
            if (event.action == KeyEvent.ACTION_UP && event.unicodeChar == 0) {
                guarded { PerfDiagnostics.event("key") { "name=${KeyEvent.keyCodeToString(event.keyCode)}" } }
            }
            return original.dispatchKeyEvent(event)
        }

        // Kotlin's delegation leaves out methods with a default body.
        override fun onProvideKeyboardShortcuts(data: MutableList<KeyboardShortcutGroup>?, menu: Menu?, deviceId: Int) =
            original.onProvideKeyboardShortcuts(data, menu, deviceId)

        override fun onPointerCaptureChanged(hasCapture: Boolean) = original.onPointerCaptureChanged(hasCapture)
    }

    private companion object {
        /** Long enough for a sheet or page to be in place, short enough to still catch what flashes by. */
        const val SETTLE_MS = 450L
        const val WATCH_MS = 1_500L
    }
}

internal fun swipeName(dx: Float, dy: Float): String = when {
    abs(dx) > abs(dy) -> if (dx > 0) "swipe_right" else "swipe_left"
    else -> if (dy > 0) "swipe_down" else "swipe_up"
}
