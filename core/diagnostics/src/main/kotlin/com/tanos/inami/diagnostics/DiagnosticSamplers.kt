package com.tanos.inami.diagnostics

import android.app.Activity
import android.app.ActivityManager
import android.app.Application
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.os.Debug
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.PowerManager
import android.os.Process
import android.os.StatFs
import android.os.SystemClock
import java.io.File
import java.util.concurrent.Executor

class DiagnosticSamplers(
    private val app: Application,
    private val recorder: DiagnosticRecorder,
    private val settings: () -> DiagnosticSettings,
    private val storeProvider: () -> DiagnosticStore? = { null },
    private val sessionDirProvider: () -> File? = { null },
) : Application.ActivityLifecycleCallbacks {

    private val thread = HandlerThread("InamiDiagnosticsSampler", Process.THREAD_PRIORITY_BACKGROUND)
    private lateinit var handler: Handler
    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile private var running = false
    @Volatile private var foreground = true
    private var threadStarted = false

    private var startedActivities = 0
    private var lastCpuTicks = -1L
    private var lastCpuWallMs = 0L
    private var probeOutstanding = false
    private var probeScheduledMs = 0L
    private var stallReported = false
    private var anrReported = false
    private var lastMemoryMb = 0
    private var lastThermal = Int.MIN_VALUE
    private var lastReportedDrops = 0L
    private var lastReportedTrims = 0
    private var lastReportedRepairs = 0
    private var escalatedUntilMs = 0L

    private val powerManager: PowerManager by lazy { app.getSystemService(PowerManager::class.java) }

    private val memoryTicker = object : Runnable {
        override fun run() {
            if (!running) return
            runCatching { sampleMemory() }
            runCatching { reportCollectorHealth() }
            handler.postDelayed(this, interval().memoryMs)
        }
    }

    private val cpuTicker = object : Runnable {
        override fun run() {
            if (!running) return
            runCatching { sampleCpu() }
            handler.postDelayed(this, interval().cpuMs)
        }
    }

    private val deviceTicker = object : Runnable {
        override fun run() {
            if (!running) return
            runCatching { sampleBattery() }
            runCatching { sampleThermal() }
            runCatching { sampleStorage() }
            handler.postDelayed(this, interval().deviceMs)
        }
    }

    private val watchdogTicker = object : Runnable {
        override fun run() {
            if (!running) return
            runCatching { probeMainThread() }
            handler.postDelayed(this, interval().watchdogMs)
        }
    }

    private val mainProbe = Runnable { onMainThreadResponded() }

    private val thermalListener = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        PowerManager.OnThermalStatusChangedListener { status -> onThermalStatusChanged(status) }
    } else {
        null
    }

    fun start() {
        if (running) return
        running = true
        if (!threadStarted) {
            thread.start()
            threadStarted = true
        }
        handler = Handler(thread.looper)
        app.registerActivityLifecycleCallbacks(this)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            thermalListener?.let { powerManager?.addThermalStatusListener(EXECUTOR, it) }
        }
        lastCpuTicks = -1
        lastCpuWallMs = 0
        lastReportedDrops = 0
        lastReportedTrims = 0
        lastReportedRepairs = 0
        escalatedUntilMs = 0
        handler.post(memoryTicker)
        handler.post(cpuTicker)
        handler.post(deviceTicker)
        handler.post(watchdogTicker)
    }

    fun stop() {
        if (!running) return
        running = false
        runCatching { app.unregisterActivityLifecycleCallbacks(this) }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            thermalListener?.let { runCatching { powerManager?.removeThermalStatusListener(it) } }
        }
        handler.removeCallbacksAndMessages(null)
        mainHandler.removeCallbacks(mainProbe)
        probeOutstanding = false
    }

    fun shutdown() {
        stop()
        runCatching { thread.quitSafely() }
    }

    fun sampleNow() {
        if (!running) return
        handler.post {
            runCatching { sampleMemory() }
            runCatching { sampleBattery() }
            runCatching { sampleThermal() }
        }
    }

    private fun interval(): SamplingIntervals {
        val base = SamplingIntervals.forVerbosity(settings().verbosity)
        val escalated = if (SystemClock.elapsedRealtime() < escalatedUntilMs) {
            SamplingIntervals(
                memoryMs = (base.memoryMs / 2).coerceAtLeast(3_000),
                cpuMs = (base.cpuMs / 2).coerceAtLeast(2_000),
                deviceMs = (base.deviceMs / 2).coerceAtLeast(5_000),
                watchdogMs = base.watchdogMs,
            )
        } else {
            base
        }
        return if (foreground) escalated else escalated.background()
    }

    private fun reportCollectorHealth() {
        val store = storeProvider() ?: return
        val dropped = store.droppedEvents
        if (dropped > lastReportedDrops) {
            val delta = dropped - lastReportedDrops
            lastReportedDrops = dropped
            recorder.record(
                DiagnosticCategory.SESSION,
                "collector_overflow",
                Severity.ERROR,
                mapOf(
                    "droppedNow" to delta.toString(),
                    "droppedTotal" to dropped.toString(),
                    "queueCapacity" to store.capacity.toString(),
                ),
            )
        }
        val trimmed = store.trimmedSegments
        if (trimmed > lastReportedTrims) {
            lastReportedTrims = trimmed
            recorder.record(
                DiagnosticCategory.STORAGE,
                "storage_trimmed",
                Severity.WARN,
                mapOf("trimmedSegments" to trimmed.toString(), "reason" to "storage_budget"),
            )
        }
        val repaired = store.repairedSegments
        if (repaired > lastReportedRepairs) {
            lastReportedRepairs = repaired
            recorder.recordCritical(
                DiagnosticCategory.SESSION,
                "collector_issue",
                Severity.WARN,
                mapOf("reason" to "segment_repaired", "segments" to repaired.toString()),
            )
        }
    }

    private fun captureForensicWindow(reason: String) {
        val dir = sessionDirProvider() ?: return
        val wall = System.currentTimeMillis()
        val target = File(File(dir, "forensics").apply { mkdirs() }, "$wall-$reason.jsonl")
        runCatching {
            target.bufferedWriter(Charsets.UTF_8).use { writer ->
                writer.write(
                    "{\"kind\":\"forensic_window\",\"phase\":\"before\",\"reason\":\"$reason\"," +
                        "\"wall\":$wall,\"windowMs\":60000}\n",
                )
                recorder.recentLines(200).forEach { writer.write(it.trimEnd('\n') + "\n") }
            }
        }
        handler.postDelayed({ appendAfterWindow(target, reason) }, FORENSIC_AFTER_MS)
    }

    private fun appendAfterWindow(target: File, reason: String) {
        if (!running) return
        runCatching {
            target.appendText(
                "{\"kind\":\"forensic_window\",\"phase\":\"after\",\"reason\":\"$reason\"," +
                    "\"wall\":${System.currentTimeMillis()},\"windowMs\":$FORENSIC_AFTER_MS}\n",
                Charsets.UTF_8,
            )
            recorder.recentLines(200).forEach { line -> target.appendText(line.trimEnd('\n') + "\n", Charsets.UTF_8) }
        }
    }

    private fun escalate(reason: String) {
        val now = SystemClock.elapsedRealtime()
        if (now < escalatedUntilMs) return
        escalatedUntilMs = now + ESCALATION_MS
        recorder.record(
            DiagnosticCategory.SESSION,
            "collection",
            Severity.INFO,
            mapOf("action" to "escalate", "reason" to reason, "durationMs" to ESCALATION_MS.toString()),
        )
        handler.removeCallbacks(memoryTicker)
        handler.removeCallbacks(cpuTicker)
        handler.removeCallbacks(deviceTicker)
        handler.post(memoryTicker)
        handler.post(cpuTicker)
        handler.post(deviceTicker)
    }

    private fun sampleMemory() {
        val runtime = Runtime.getRuntime()
        val heapUsed = (runtime.totalMemory() - runtime.freeMemory()) / MEGABYTE
        val heapMax = runtime.maxMemory() / MEGABYTE
        val native = Debug.getNativeHeapAllocatedSize() / MEGABYTE
        val info = Debug.MemoryInfo()
        runCatching { Debug.getMemoryInfo(info) }
        val gcCount = Debug.getRuntimeStat("art.gc.gc-count")?.toLongOrNull() ?: -1
        val gcMs = Debug.getRuntimeStat("art.gc.gc-time")?.toLongOrNull() ?: -1
        val blockingGc = Debug.getRuntimeStat("art.gc.blocking-gc-count")?.toLongOrNull() ?: -1
        val threads = File("/proc/self/task").list()?.size ?: -1
        lastMemoryMb = heapUsed.toInt()
        recorder.record(
            DiagnosticCategory.MEMORY,
            "memory",
            Severity.INFO,
            buildMap {
                put("heapUsedMb", heapUsed.toString())
                put("heapMaxMb", heapMax.toString())
                put("nativeHeapMb", native.toString())
                if (info.totalPss > 0) {
                    put("pssMb", (info.totalPss / 1024).toString())
                    put("pssDalvikMb", (info.dalvikPss / 1024).toString())
                    put("pssNativeMb", (info.nativePss / 1024).toString())
                    put("pssOtherMb", (info.otherPss / 1024).toString())
                }
                put("gcCount", gcCount.toString())
                put("gcMs", gcMs.toString())
                put("blockingGc", blockingGc.toString())
                put("threads", threads.toString())
            },
        )
    }

    private fun sampleCpu() {
        val ticks = readProcessCpuTicks() ?: return
        val now = SystemClock.elapsedRealtime()
        if (lastCpuTicks >= 0 && now > lastCpuWallMs) {
            val deltaTicks = (ticks - lastCpuTicks).coerceAtLeast(0)
            val deltaMs = (now - lastCpuWallMs).coerceAtLeast(1)
            // /proc reports USER_HZ ticks (100/s): one tick is 10 ms of CPU time.
            val percent = deltaTicks * TICK_MS * 100.0 / deltaMs
            recorder.record(
                DiagnosticCategory.MEMORY,
                "cpu",
                Severity.INFO,
                mapOf(
                    "cpuPercent" to "%.2f".format(java.util.Locale.US, percent),
                    "cpuTicks" to ticks.toString(),
                    "threads" to (File("/proc/self/task").list()?.size ?: -1).toString(),
                    "cores" to Runtime.getRuntime().availableProcessors().toString(),
                ),
            )
        }
        lastCpuTicks = ticks
        lastCpuWallMs = now
    }

    private fun sampleBattery() {
        val intent = runCatching {
            app.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        }.getOrNull()
        val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
        val percent = if (level >= 0 && scale > 0) level * 100 / scale else -1
        val temperature = intent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE) ?: Int.MIN_VALUE
        val voltage = intent?.getIntExtra(BatteryManager.EXTRA_VOLTAGE, -1) ?: -1
        val status = batteryStatus(intent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1)
        val plugged = pluggedSource(intent?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0)
        val batteryManager = app.getSystemService(BatteryManager::class.java)
        val currentUa = runCatching {
            batteryManager?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW)
        }.getOrNull() ?: Int.MIN_VALUE
        val memory = ActivityManager.MemoryInfo()
        runCatching { app.getSystemService(ActivityManager::class.java)?.getMemoryInfo(memory) }
        recorder.record(
            DiagnosticCategory.BATTERY,
            "battery",
            Severity.INFO,
            buildMap {
                if (percent >= 0) put("levelPct", percent.toString())
                put("status", status)
                put("plugged", plugged)
                if (temperature != Int.MIN_VALUE) put("temperatureC", "%.1f".format(java.util.Locale.US, temperature / 10.0))
                if (voltage > 0) put("voltageMv", voltage.toString())
                if (currentUa != Int.MIN_VALUE) put("currentUa", currentUa.toString())
                put("powerSave", (powerManager?.isPowerSaveMode ?: false).toString())
                put("screenOn", (powerManager?.isInteractive ?: false).toString())
                if (memory.totalMem > 0) {
                    put("availMemMb", (memory.availMem / MEGABYTE).toString())
                    put("lowMemory", memory.lowMemory.toString())
                }
                put("heapUsedMb", lastMemoryMb.toString())
            },
        )
    }

    private fun sampleThermal() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return
        val status = powerManager?.currentThermalStatus ?: return
        val headroom = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            runCatching { powerManager?.getThermalHeadroom(0) }.getOrNull()
        } else {
            null
        }
        lastThermal = status
        recorder.record(
            DiagnosticCategory.BATTERY,
            "thermal",
            if (status >= PowerManager.THERMAL_STATUS_SEVERE) Severity.WARN else Severity.INFO,
            buildMap {
                put("thermalStatus", thermalLabel(status))
                put("thermalLevel", status.toString())
                if (headroom != null && headroom.isFinite()) {
                    put("headroom", "%.2f".format(java.util.Locale.US, headroom))
                }
            },
        )
    }

    private fun sampleStorage() {
        val stat = runCatching { StatFs(app.filesDir.absolutePath) }.getOrNull() ?: return
        val available = stat.availableBytes
        val total = stat.totalBytes
        val level = when {
            available < LOW_STORAGE_BYTES -> Severity.WARN
            else -> Severity.INFO
        }
        recorder.record(
            DiagnosticCategory.STORAGE,
            "storage",
            level,
            mapOf(
                "availableMb" to (available / MEGABYTE).toString(),
                "totalMb" to (total / MEGABYTE).toString(),
                "lowStorage" to (available < LOW_STORAGE_BYTES).toString(),
            ),
        )
    }

    private fun onThermalStatusChanged(status: Int) {
        if (status == lastThermal) return
        lastThermal = status
        recorder.recordCritical(
            DiagnosticCategory.BATTERY,
            "thermal_change",
            if (status >= PowerManager.THERMAL_STATUS_SEVERE) Severity.WARN else Severity.INFO,
            mapOf("thermalStatus" to thermalLabel(status), "thermalLevel" to status.toString()),
        )
    }

    private fun probeMainThread() {
        if (probeOutstanding) {
            val blockedFor = SystemClock.elapsedRealtime() - probeScheduledMs
            if (blockedFor >= ANR_THRESHOLD_MS && !anrReported) {
                anrReported = true
                val stack = mainThreadStack()
                recorder.record(
                    DiagnosticCategory.ERRORS,
                    "suspected_anr",
                    Severity.ERROR,
                    mapOf(
                        "blockedMs" to blockedFor.toString(),
                        "thresholdMs" to ANR_THRESHOLD_MS.toString(),
                        "frame" to stack,
                    ),
                )
                escalate("suspected_anr")
                captureForensicWindow("anr")
            } else if (blockedFor >= STALL_THRESHOLD_MS && !stallReported) {
                stallReported = true
                recorder.record(
                    DiagnosticCategory.UI,
                    "stall",
                    Severity.WARN,
                    mapOf(
                        "blockedMs" to blockedFor.toString(),
                        "thresholdMs" to STALL_THRESHOLD_MS.toString(),
                        "frame" to mainThreadStack(),
                    ),
                )
                escalate("main_thread_stall")
                captureForensicWindow("stall")
            }
            return
        }
        probeOutstanding = true
        probeScheduledMs = SystemClock.elapsedRealtime()
        mainHandler.post(mainProbe)
    }

    private fun onMainThreadResponded() {
        if (!probeOutstanding) return
        val blockedFor = SystemClock.elapsedRealtime() - probeScheduledMs
        probeOutstanding = false
        if (blockedFor >= STALL_THRESHOLD_MS) {
            recorder.record(
                DiagnosticCategory.UI,
                "stall_recovered",
                Severity.INFO,
                mapOf("blockedMs" to blockedFor.toString(), "wasAnr" to anrReported.toString()),
            )
        }
        stallReported = false
        anrReported = false
    }

    private fun mainThreadStack(): String {
        val frames = runCatching { Looper.getMainLooper().thread.stackTrace }.getOrDefault(emptyArray())
        if (frames.isEmpty()) return ""
        return frames.take(40).joinToString(" | ") { frame -> "${frame.className}.${frame.methodName}:${frame.lineNumber}" }
    }

    private fun readProcessCpuTicks(): Long? = runCatching {
        val stat = File("/proc/self/stat").readText()
        val close = stat.lastIndexOf(')')
        if (close < 0) return null
        val tokens = stat.substring(close + 1).trim().split(' ')
        // Field 3 is state; utime (14) and stime (15) sit at indexes 11 and 12.
        tokens[11].toLong() + tokens[12].toLong()
    }.getOrNull()

    private fun batteryStatus(value: Int): String = when (value) {
        BatteryManager.BATTERY_STATUS_CHARGING -> "charging"
        BatteryManager.BATTERY_STATUS_DISCHARGING -> "discharging"
        BatteryManager.BATTERY_STATUS_FULL -> "full"
        BatteryManager.BATTERY_STATUS_NOT_CHARGING -> "not_charging"
        else -> "unknown"
    }

    private fun pluggedSource(value: Int): String = when {
        value and BatteryManager.BATTERY_PLUGGED_AC != 0 -> "ac"
        value and BatteryManager.BATTERY_PLUGGED_USB != 0 -> "usb"
        value and BatteryManager.BATTERY_PLUGGED_WIRELESS != 0 -> "wireless"
        value != 0 -> "dock"
        else -> "none"
    }

    private fun thermalLabel(status: Int): String = when (status) {
        PowerManager.THERMAL_STATUS_NONE -> "none"
        PowerManager.THERMAL_STATUS_LIGHT -> "light"
        PowerManager.THERMAL_STATUS_MODERATE -> "moderate"
        PowerManager.THERMAL_STATUS_SEVERE -> "severe"
        PowerManager.THERMAL_STATUS_CRITICAL -> "critical"
        PowerManager.THERMAL_STATUS_EMERGENCY -> "emergency"
        PowerManager.THERMAL_STATUS_SHUTDOWN -> "shutdown"
        else -> "status_$status"
    }

    override fun onActivityStarted(activity: Activity) {
        startedActivities++
        if (startedActivities == 1 && !foreground) {
            foreground = true
            recorder.updateForeground(true)
            recorder.record(
                DiagnosticCategory.SYSTEM,
                "process_foreground",
                Severity.INFO,
                mapOf("activity" to activity.javaClass.simpleName),
            )
        }
        recorder.updateScreen(com.tanos.inami.common.diagnostics.PerfDiagnostics.currentScreen)
    }

    override fun onActivityResumed(activity: Activity) {
        recorder.updateScreen(com.tanos.inami.common.diagnostics.PerfDiagnostics.currentScreen)
    }

    override fun onActivityStopped(activity: Activity) {
        startedActivities = (startedActivities - 1).coerceAtLeast(0)
        if (startedActivities == 0 && foreground) {
            foreground = false
            recorder.updateForeground(false)
            recorder.record(
                DiagnosticCategory.SYSTEM,
                "process_background",
                Severity.INFO,
                mapOf("activity" to activity.javaClass.simpleName),
            )
        }
    }

    override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
    override fun onActivityPaused(activity: Activity) = Unit
    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
    override fun onActivityDestroyed(activity: Activity) = Unit

    private companion object {
        const val MEGABYTE = 1024 * 1024L
        const val TICK_MS = 10L
        const val STALL_THRESHOLD_MS = 1_500L
        const val ANR_THRESHOLD_MS = 5_000L
        const val ESCALATION_MS = 60_000L
        const val FORENSIC_AFTER_MS = 30_000L
        const val LOW_STORAGE_BYTES = 500L * 1024 * 1024
        val EXECUTOR = Executor { command -> command.run() }
    }
}
