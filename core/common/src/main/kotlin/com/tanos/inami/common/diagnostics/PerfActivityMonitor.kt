package com.tanos.inami.common.diagnostics

import android.app.Activity
import android.app.Application
import android.content.ComponentCallbacks2
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.os.Process
import android.view.FrameMetrics
import android.view.Window

internal object PerfActivityMonitor : Application.ActivityLifecycleCallbacks, ComponentCallbacks2 {
    private const val SUMMARY_NS = 10_000_000_000L

    private val listeners = HashMap<Activity, Window.OnFrameMetricsAvailableListener>()
    private val frameHandler by lazy {
        val thread = HandlerThread("InamiPerfFrames", Process.THREAD_PRIORITY_BACKGROUND)
        thread.start()
        Handler(thread.looper)
    }

    // Touched only on the frame handler thread.
    private var frames = 0
    private var janky = 0
    private var worstNs = 0L
    private var summaryStartNs = 0L

    fun install(application: Application) {
        application.registerActivityLifecycleCallbacks(this)
        application.registerComponentCallbacks(this)
    }

    override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) =
        lifecycle(activity, if (savedInstanceState == null) "created" else "recreated")

    override fun onActivityStarted(activity: Activity) {
        lifecycle(activity, "started")
        if (activity in listeners) return
        @Suppress("DEPRECATION")
        val refreshHz = activity.windowManager.defaultDisplay.refreshRate.takeIf { it > 1f } ?: 60f
        val fallbackBudgetNs = (1_000_000_000L / refreshHz).toLong()
        val listener = Window.OnFrameMetricsAvailableListener { _, metrics, dropped ->
            onFrame(metrics, dropped, fallbackBudgetNs)
        }
        activity.window.addOnFrameMetricsAvailableListener(listener, frameHandler)
        listeners[activity] = listener
    }

    override fun onActivityResumed(activity: Activity) = lifecycle(activity, "resumed")

    override fun onActivityPaused(activity: Activity) = lifecycle(activity, "paused")

    override fun onActivityStopped(activity: Activity) {
        lifecycle(activity, "stopped")
        val listener = listeners.remove(activity) ?: return
        runCatching { activity.window.removeOnFrameMetricsAvailableListener(listener) }
    }

    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit

    override fun onActivityDestroyed(activity: Activity) =
        lifecycle(activity, if (activity.isChangingConfigurations) "destroyed_for_config" else "destroyed")

    @Suppress("DEPRECATION")
    override fun onTrimMemory(level: Int) {
        val name = when (level) {
            ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN -> "ui_hidden"
            ComponentCallbacks2.TRIM_MEMORY_BACKGROUND -> "background"
            ComponentCallbacks2.TRIM_MEMORY_COMPLETE -> "complete"
            else -> "level_$level"
        }
        val runtime = Runtime.getRuntime()
        PerfDiagnostics.event("trim") {
            "level=$name heapUsedMb=${(runtime.totalMemory() - runtime.freeMemory()) / 1_048_576} " +
                "heapMaxMb=${runtime.maxMemory() / 1_048_576}"
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        PerfDiagnostics.event("config") {
            "orientation=${newConfig.orientation} uiMode=${newConfig.uiMode} widthDp=${newConfig.screenWidthDp} " +
                "heightDp=${newConfig.screenHeightDp} fontScale=${newConfig.fontScale}"
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onLowMemory() = PerfDiagnostics.event("low_memory") { "screen=${screen()}" }

    private fun lifecycle(activity: Activity, event: String) =
        PerfDiagnostics.event("lifecycle") { "activity=${activity.javaClass.simpleName} event=$event screen=${screen()}" }

    private fun screen() = PerfDiagnostics.quote(PerfDiagnostics.currentScreen)

    private fun onFrame(metrics: FrameMetrics, dropped: Int, fallbackBudgetNs: Long) {
        val total = metrics.getMetric(FrameMetrics.TOTAL_DURATION)
        if (metrics.getMetric(FrameMetrics.FIRST_DRAW_FRAME) == 1L) {
            PerfDiagnostics.event("first_draw") { "totalMs=${PerfDiagnostics.ms(total)} screen=${screen()}" }
            return
        }
        val deadline = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            metrics.getMetric(FrameMetrics.DEADLINE).takeIf { it > 0 } ?: fallbackBudgetNs
        } else {
            fallbackBudgetNs
        }
        val now = System.nanoTime()
        if (summaryStartNs == 0L) summaryStartNs = now
        frames++
        if (total > worstNs) worstNs = total
        if (total > deadline) {
            janky++
            PerfDiagnostics.event("jank") { jankFields(metrics, total, deadline, dropped) }
        }
        if (now - summaryStartNs >= SUMMARY_NS) {
            val n = frames
            val j = janky
            val worst = worstNs
            PerfDiagnostics.event("frames") {
                "n=$n jank=$j worstMs=${PerfDiagnostics.ms(worst)} seconds=${(now - summaryStartNs) / 1_000_000_000} " +
                    "screen=${screen()}"
            }
            frames = 0
            janky = 0
            worstNs = 0L
            summaryStartNs = now
        }
    }

    private fun jankFields(metrics: FrameMetrics, total: Long, deadline: Long, dropped: Int): String {
        fun m(id: Int) = PerfDiagnostics.ms(metrics.getMetric(id))
        val gpu = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) " gpu=${m(FrameMetrics.GPU_DURATION)}" else ""
        return "totalMs=${PerfDiagnostics.ms(total)} deadlineMs=${PerfDiagnostics.ms(deadline)} screen=${screen()} " +
            "delay=${m(FrameMetrics.UNKNOWN_DELAY_DURATION)} input=${m(FrameMetrics.INPUT_HANDLING_DURATION)} " +
            "anim=${m(FrameMetrics.ANIMATION_DURATION)} layout=${m(FrameMetrics.LAYOUT_MEASURE_DURATION)} " +
            "draw=${m(FrameMetrics.DRAW_DURATION)} sync=${m(FrameMetrics.SYNC_DURATION)} " +
            "commands=${m(FrameMetrics.COMMAND_ISSUE_DURATION)} swap=${m(FrameMetrics.SWAP_BUFFERS_DURATION)}$gpu" +
            if (dropped > 0) " droppedReports=$dropped" else ""
    }
}
