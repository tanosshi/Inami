package com.tanos.inami.common.diagnostics

import android.app.Application
import android.os.Build
import android.os.Process
import android.os.StrictMode
import android.os.Trace
import android.util.Log
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger

/** Logcat `<kind> key=value` lines under [TAG] for tools/perfscope, plus Perfetto markers. Inert until [install]. */
object PerfDiagnostics {
    const val TAG = "InamiPerf"
    private const val MAX_SECTION = 127
    private const val SCREEN_PREFIX = "screen: "

    @Volatile
    var enabled: Boolean = false
        private set

    @Volatile
    var currentScreen: String = "start"
        private set

    private val cookies = AtomicInteger()
    private val screenLock = Any()
    private var screenCookie = 0

    fun interface DiagnosticSink {
        fun onEvent(kind: String, fields: String)
    }

    @PublishedApi
    internal val sinks = java.util.concurrent.CopyOnWriteArrayList<DiagnosticSink>()

    fun addSink(sink: DiagnosticSink) {
        if (!sinks.contains(sink)) sinks.add(sink)
    }

    fun removeSink(sink: DiagnosticSink) {
        sinks.remove(sink)
    }

    fun install(application: Application, sampleStallStacks: Boolean = false) {
        if (enabled) return
        enabled = true
        event("session") {
            "sdk=${Build.VERSION.SDK_INT} device=${quote(Build.MODEL)} pid=${Process.myPid()}"
        }
        MainLooperTracer.install(sampleStallStacks)
        PerfActivityMonitor.install(application)
        installStrictMode()
    }

    inline fun event(kind: String, fields: () -> String) {
        if (!enabled) return
        val line = fields()
        Log.i(TAG, "$kind $line")
        val targets = sinks
        if (targets.isNotEmpty()) {
            for (index in targets.indices) {
                runCatching { targets[index].onEvent(kind, line) }
            }
        }
    }

    fun screen(name: String) {
        if (!enabled) return
        synchronized(screenLock) {
            val previous = currentScreen
            if (name == previous) return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                if (screenCookie != 0) Trace.endAsyncSection(section(SCREEN_PREFIX + previous), screenCookie)
                screenCookie = cookies.incrementAndGet()
                Trace.beginAsyncSection(section(SCREEN_PREFIX + name), screenCookie)
            }
            currentScreen = name
            event("screen") { "name=${quote(name)} from=${quote(previous)}" }
        }
    }

    /** Marks [block] as an async slice in the trace; safe across suspension points and thread hops. */
    inline fun <T> traceAsync(name: String, block: () -> T): T {
        val cookie = beginAsync(name)
        try {
            return block()
        } finally {
            endAsync(name, cookie)
        }
    }

    fun beginAsync(name: String): Int {
        if (!enabled || Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return 0
        val cookie = cookies.incrementAndGet()
        Trace.beginAsyncSection(section(name), cookie)
        return cookie
    }

    fun endAsync(name: String, cookie: Int) {
        if (cookie == 0 || Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return
        Trace.endAsyncSection(section(name), cookie)
    }

    fun quote(value: Any?): String {
        val text = value?.toString() ?: "null"
        if (text.isNotEmpty() && text.none { it.isWhitespace() || it == '"' || it == '=' }) return text
        return "\"" + text.replace('"', '\'').replace('\n', ' ') + "\""
    }

    fun ms(nanos: Long): String = String.format(Locale.US, "%.2f", nanos / 1_000_000.0)

    internal fun section(name: String): String = if (name.length <= MAX_SECTION) name else name.substring(0, MAX_SECTION)

    fun installStrictMode() {
        StrictMode.setThreadPolicy(
            StrictMode.ThreadPolicy.Builder()
                .detectDiskReads()
                .detectDiskWrites()
                .detectNetwork()
                .detectCustomSlowCalls()
                .detectResourceMismatches()
                .detectUnbufferedIo()
                .penaltyLog()
                .build(),
        )
        StrictMode.setVmPolicy(
            StrictMode.VmPolicy.Builder()
                .detectLeakedClosableObjects()
                .detectLeakedSqlLiteObjects()
                .detectActivityLeaks()
                .detectLeakedRegistrationObjects()
                .penaltyLog()
                .build(),
        )
    }
}
