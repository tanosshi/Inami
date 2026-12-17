package com.tanos.inami.common.diagnostics

import android.os.Build
import android.os.Looper
import android.os.Trace
import android.util.Printer

// Handler posts and Dispatchers.Main resumptions are untraced by the framework; Choreographer frames already are.
internal class MainLooperTracer private constructor(private val sampler: StallSampler?) : Printer {
    private var depth = 0
    private var dispatch: String? = null
    private var startNs = 0L
    private var traced = false

    override fun println(x: String) {
        if (x.startsWith(DISPATCH)) {
            depth++
            if (depth == 1) begin(x)
        } else if (x.startsWith(FINISH)) {
            if (depth == 1) end()
            if (depth > 0) depth--
        }
    }

    private fun begin(line: String) {
        if (line.contains(CHOREOGRAPHER)) {
            dispatch = null
            return
        }
        dispatch = line
        traced = Build.VERSION.SDK_INT < Build.VERSION_CODES.Q || Trace.isEnabled()
        if (traced) Trace.beginSection(PerfDiagnostics.section("msg: " + label(line)))
        startNs = System.nanoTime()
        sampler?.begin(startNs)
    }

    private fun end() {
        val line = dispatch ?: return
        val elapsed = System.nanoTime() - startNs
        dispatch = null
        if (traced) Trace.endSection()
        val stack = sampler?.end()
        if (elapsed >= SLOW_NS) {
            PerfDiagnostics.event("slow_msg") {
                "ms=${PerfDiagnostics.ms(elapsed)} screen=${PerfDiagnostics.quote(PerfDiagnostics.currentScreen)} " +
                    "task=${PerfDiagnostics.quote(label(line))}" +
                    (stack?.let { " stack=${PerfDiagnostics.quote(it)}" } ?: "")
            }
        }
    }

    companion object {
        private const val DISPATCH = ">>>>> Dispatching to "
        private const val FINISH = "<<<<< Finished to "
        private const val CHOREOGRAPHER = "android.view.Choreographer\$FrameHandler"
        private const val CONTINUATION = "Continuation at "
        private const val SLOW_NS = 8_000_000L
        private val HASH = Regex("@[0-9a-f]{4,}|\\{[0-9a-f]+\\}")

        fun install(sampleStalls: Boolean) {
            val sampler = if (sampleStalls) StallSampler(Looper.getMainLooper().thread).also(StallSampler::start) else null
            Looper.getMainLooper().setMessageLogging(MainLooperTracer(sampler))
        }

        /** `>>>>> Dispatching to Handler (cls) {hash} callback: what` -> the most specific readable name. */
        internal fun label(line: String): String {
            val body = line.removePrefix(DISPATCH)
            val targetEnd = body.indexOf("} ")
            val target = if (targetEnd >= 0) body.substring(0, targetEnd + 1) else body
            val rest = if (targetEnd >= 0) body.substring(targetEnd + 2) else ""
            val colon = rest.lastIndexOf(": ")
            val callback = if (colon >= 0) rest.substring(0, colon) else rest
            val what = if (colon >= 0) rest.substring(colon + 2) else ""
            val continuation = callback.indexOf(CONTINUATION)
            val name = when {
                continuation >= 0 -> "coroutine " + callback.substring(continuation + CONTINUATION.length)
                    .removeSuffix("]")
                    .replace(".invokeSuspend", "")
                callback.isNotEmpty() && callback != "null" -> callback
                else -> target.substringAfter('(').substringBefore(')') + " what=" + what
            }
            return HASH.replace(name, "")
        }
    }
}
