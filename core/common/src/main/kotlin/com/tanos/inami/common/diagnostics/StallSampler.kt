package com.tanos.inami.common.diagnostics

internal class StallSampler(private val mainThread: Thread) {
    @Volatile private var runningSinceNs = 0L
    @Volatile private var token = 0L
    @Volatile private var sampledToken = -1L
    @Volatile private var sample: String? = null

    fun start() {
        Thread(::watch, "inami-stall-sampler").apply {
            isDaemon = true
            priority = Thread.MIN_PRIORITY
        }.start()
    }

    /** Main thread only. */
    fun begin(startNs: Long) {
        token++
        runningSinceNs = startNs
    }

    fun end(): String? {
        runningSinceNs = 0L
        return if (sampledToken == token) sample else null
    }

    private fun watch() {
        while (true) {
            try {
                Thread.sleep(POLL_MS)
            } catch (_: InterruptedException) {
                return
            }
            val since = runningSinceNs
            val current = token
            if (since == 0L || sampledToken == current || System.nanoTime() - since < SAMPLE_AFTER_NS) continue
            val frames = mainThread.stackTrace
            if (token != current || runningSinceNs == 0L) continue
            sample = format(frames)
            sampledToken = current
        }
    }

    private fun format(frames: Array<StackTraceElement>): String =
        frames.asSequence()
            .takeWhile { frame -> frame.className !in LOOP_FRAMES }
            .take(MAX_FRAMES)
            .joinToString(" < ") { "${it.className.substringAfterLast('.')}.${it.methodName}:${it.lineNumber}" }

    private companion object {
        const val POLL_MS = 20L
        const val SAMPLE_AFTER_NS = 24_000_000L
        const val MAX_FRAMES = 16
        val LOOP_FRAMES = setOf("android.os.Handler", "android.os.Looper", "android.os.MessageQueue")
    }
}
