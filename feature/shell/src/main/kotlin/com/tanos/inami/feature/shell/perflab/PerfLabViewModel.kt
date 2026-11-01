package com.tanos.inami.feature.shell.perflab

import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import coil3.SingletonImageLoader
import coil3.request.CachePolicy
import coil3.request.ErrorResult
import coil3.request.ImageRequest
import coil3.request.allowHardware
import com.tanos.inami.common.diagnostics.DbQueryProfiler
import com.tanos.inami.common.diagnostics.PerfDiagnostics
import com.tanos.inami.common.diagnostics.PerfHud
import com.tanos.inami.common.diagnostics.QueryProfilerTotals
import com.tanos.inami.common.diagnostics.QueryShapeStats
import com.tanos.inami.data.FakeLibraryConfig
import com.tanos.inami.data.FakeLibraryStats
import com.tanos.inami.data.PerfLab
import com.tanos.inami.data.PerfLabJob
import com.tanos.inami.data.PlayerController
import com.tanos.inami.data.QueryBenchmarkResult
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import javax.inject.Inject

data class BenchmarkUi(
    val running: Boolean = false,
    val done: Int = 0,
    val total: Int = 0,
    val rounds: Int = 5,
    val results: List<QueryBenchmarkResult> = emptyList(),
    val totalMs: Double = 0.0,
)

data class DecodeUi(
    val running: Boolean = false,
    val done: Int = 0,
    val total: Int = 0,
    val summary: String? = null,
)

data class ProfilerUi(
    val totals: QueryProfilerTotals = QueryProfilerTotals(0, 0.0, 0, 0),
    val shapes: List<QueryShapeStats> = emptyList(),
)

data class MarkerUi(val label: String, val startedAtMs: Long, val cookie: Int)

data class PerfLabToolsUi(
    val busyTool: String? = null,
    val message: String? = null,
    val balloonMb: Int = 0,
    val marker: MarkerUi? = null,
)

@HiltViewModel
class PerfLabViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val perfLab: PerfLab,
    private val playerController: PlayerController,
) : ViewModel() {

    val buildLabel: String = buildString {
        val info = runCatching { context.packageManager.getPackageInfo(context.packageName, 0) }.getOrNull()
        append(context.packageName)
        info?.versionName?.let { append(" · ").append(it) }
        append(" · Android ").append(Build.VERSION.RELEASE)
    }
    val perfscopeCommand: String = "python tools/perfscope/perfscope.py -p ${context.packageName}"
    val diagnosticsOn: Boolean = PerfDiagnostics.enabled

    val stats: StateFlow<FakeLibraryStats> =
        perfLab.stats.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), FakeLibraryStats())
    val job: StateFlow<PerfLabJob> = perfLab.job
    val hudVisible: StateFlow<Boolean> = PerfHud.visible

    private val _config = MutableStateFlow(FakeLibraryConfig(songCount = 10_000))
    val config: StateFlow<FakeLibraryConfig> = _config.asStateFlow()

    private val _benchmark = MutableStateFlow(BenchmarkUi())
    val benchmark: StateFlow<BenchmarkUi> = _benchmark.asStateFlow()

    private val _decode = MutableStateFlow(DecodeUi())
    val decode: StateFlow<DecodeUi> = _decode.asStateFlow()

    private val _tools = MutableStateFlow(PerfLabToolsUi(balloonMb = MemoryBalloon.heldMb, marker = activeMarker))
    val tools: StateFlow<PerfLabToolsUi> = _tools.asStateFlow()

    val profiler: StateFlow<ProfilerUi> = flow {
        while (true) {
            emit(ProfilerUi(DbQueryProfiler.totals(), DbQueryProfiler.snapshot(limit = 12)))
            delay(PROFILER_REFRESH_MS)
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(1_000), ProfilerUi())

    private var benchmarkJob: Job? = null
    private var decodeJob: Job? = null

    fun updateConfig(transform: (FakeLibraryConfig) -> FakeLibraryConfig) = _config.update(transform)

    fun generate() = perfLab.generate(_config.value)

    fun cancelJob() = perfLab.cancel()

    fun remove(count: Int?) = perfLab.remove(count)

    fun setHudVisible(visible: Boolean) = PerfHud.setVisible(visible)

    fun setBenchmarkRounds(rounds: Int) = _benchmark.update { it.copy(rounds = rounds) }

    fun runBenchmark() {
        if (benchmarkJob?.isActive == true) return
        val rounds = _benchmark.value.rounds
        benchmarkJob = viewModelScope.launch {
            _benchmark.update { it.copy(running = true, done = 0, total = 0) }
            val started = SystemClock.elapsedRealtime()
            val results = runCatching {
                perfLab.benchmarkQueries(rounds) { done, total -> _benchmark.update { it.copy(done = done, total = total) } }
            }
            _benchmark.update {
                it.copy(
                    running = false,
                    results = results.getOrDefault(it.results),
                    totalMs = (SystemClock.elapsedRealtime() - started).toDouble(),
                )
            }
            results.exceptionOrNull()?.let { message("Benchmark failed: ${it.message ?: it.javaClass.simpleName}") }
        }
    }

    fun resetProfiler() {
        DbQueryProfiler.reset()
        message("Query profiler reset.")
    }

    /** Decodes covers with both Coil caches off, the way a cold scroll does, and reports throughput. */
    fun runDecodeStorm(count: Int, sizePx: Int) {
        if (decodeJob?.isActive == true) return
        decodeJob = viewModelScope.launch {
            val files = perfLab.fakeArtworkFiles(count)
            if (files.isEmpty()) {
                message("No fake artwork yet. Generate a library with artwork first.")
                return@launch
            }
            _decode.value = DecodeUi(running = true, total = files.size)
            val loader = SingletonImageLoader.get(context)
            val limiter = Semaphore(DECODE_PARALLELISM)
            val started = System.nanoTime()
            val timings = files.map { file ->
                async {
                    limiter.withPermit {
                        val start = System.nanoTime()
                        val request = ImageRequest.Builder(context)
                            .data(file)
                            .size(sizePx)
                            .memoryCachePolicy(CachePolicy.DISABLED)
                            .diskCachePolicy(CachePolicy.DISABLED)
                            .allowHardware(true)
                            .build()
                        val failed = loader.execute(request) is ErrorResult
                        _decode.update { it.copy(done = it.done + 1) }
                        if (failed) -1.0 else (System.nanoTime() - start) / 1_000_000.0
                    }
                }
            }.awaitAll()
            val wallMs = (System.nanoTime() - started) / 1_000_000.0
            val ok = timings.filter { it >= 0 }.sorted()
            val summary = if (ok.isEmpty()) {
                "Every decode failed."
            } else {
                val p50 = ok[ok.size / 2]
                val p95 = ok[((ok.size - 1) * 0.95).toInt()]
                PerfDiagnostics.event("lab_decode") {
                    "images=${ok.size} failed=${timings.size - ok.size} sizePx=$sizePx wallMs=${ms(wallMs)} " +
                        "p50Ms=${ms(p50)} p95Ms=${ms(p95)} maxMs=${ms(ok.last())}"
                }
                "%d covers at %dpx in %.0f ms · %.0f/s · p50 %.1f ms · p95 %.1f ms · max %.1f ms%s".format(
                    ok.size, sizePx, wallMs, ok.size * 1000 / wallMs.coerceAtLeast(1.0), p50, p95, ok.last(),
                    if (ok.size < timings.size) " · ${timings.size - ok.size} failed" else "",
                )
            }
            _decode.value = DecodeUi(running = false, done = files.size, total = files.size, summary = summary)
        }
    }

    fun queueFakeSongs(limit: Int) = runTool("Queue") {
        val specs = perfLab.randomFakeQueue(limit)
        if (specs.isEmpty()) return@runTool "No fake songs to queue."
        val start = SystemClock.elapsedRealtime()
        playerController.setQueue(specs, startIndex = 0)
        playerController.play()
        val elapsed = SystemClock.elapsedRealtime() - start
        PerfDiagnostics.event("lab_queue") { "songs=${specs.size} setQueueMs=$elapsed" }
        "Queued %,d random fake songs in %d ms on the main thread. They play a generated tone.".format(specs.size, elapsed)
    }

    /** Blocks the main thread once so perfscope's jank and slow-message detection can be checked against a known stall. */
    fun stallMainThread(ms: Long) {
        PerfDiagnostics.event("lab_stall") { "ms=$ms screen=${PerfDiagnostics.quote(PerfDiagnostics.currentScreen)}" }
        Handler(Looper.getMainLooper()).post(MainThreadStall(ms))
        message("Stalled the main thread for $ms ms.")
    }

    fun inflateMemory() = runTool("Memory") {
        val added = withContext(Dispatchers.Default) { MemoryBalloon.inflate(BALLOON_STEP_MB) }
        _tools.update { it.copy(balloonMb = MemoryBalloon.heldMb) }
        if (added == 0) "Stopped: the heap is close to its limit." else "Holding ${MemoryBalloon.heldMb} MB of extra heap."
    }

    fun releaseMemory() = runTool("Memory") {
        MemoryBalloon.release()
        _tools.update { it.copy(balloonMb = 0) }
        "Released the memory balloon."
    }

    fun collectGarbage() = runTool("GC") {
        withContext(Dispatchers.Default) {
            val before = heapMb()
            val start = SystemClock.elapsedRealtime()
            Runtime.getRuntime().gc()
            "GC took ${SystemClock.elapsedRealtime() - start} ms · heap $before MB → ${heapMb()} MB."
        }
    }

    fun clearImageCaches() = runTool("Caches") {
        val loader = SingletonImageLoader.get(context)
        loader.memoryCache?.clear()
        withContext(Dispatchers.IO) { loader.diskCache?.clear() }
        PerfDiagnostics.event("lab_cache_clear") { "what=images" }
        "Cleared the image memory and disk caches. The next scroll decodes everything cold."
    }

    fun startMarker(label: String) {
        if (_tools.value.marker != null) return
        val clean = label.trim().ifEmpty { "marker" }.take(60)
        val cookie = PerfDiagnostics.beginAsync("mark: $clean")
        PerfDiagnostics.event("mark") { "phase=start label=${PerfDiagnostics.quote(clean)}" }
        val marker = MarkerUi(clean, SystemClock.elapsedRealtime(), cookie)
        activeMarker = marker
        _tools.update { it.copy(marker = marker) }
    }

    fun stopMarker() {
        val marker = _tools.value.marker ?: return
        val elapsed = SystemClock.elapsedRealtime() - marker.startedAtMs
        PerfDiagnostics.endAsync("mark: ${marker.label}", marker.cookie)
        PerfDiagnostics.event("mark") { "phase=end label=${PerfDiagnostics.quote(marker.label)} ms=$elapsed" }
        activeMarker = null
        _tools.update { it.copy(marker = null, message = "Marker \"${marker.label}\" lasted ${elapsed / 1000.0} s.") }
    }

    fun dismissMessage() = _tools.update { it.copy(message = null) }

    private fun runTool(name: String, block: suspend () -> String) {
        if (_tools.value.busyTool != null) return
        _tools.update { it.copy(busyTool = name) }
        viewModelScope.launch {
            val result = runCatching { block() }.getOrElse { "$name failed: ${it.message ?: it.javaClass.simpleName}" }
            _tools.update { it.copy(busyTool = null, message = result) }
        }
    }

    private fun message(text: String) = _tools.update { it.copy(message = text) }

    private fun heapMb(): Long = Runtime.getRuntime().let { (it.totalMemory() - it.freeMemory()) / 1_048_576 }

    private fun ms(value: Double) = PerfDiagnostics.ms((value * 1_000_000).toLong())

    /** Named so the main looper tracer and the trace show it as `PerfLab stall` rather than a lambda. */
    private class MainThreadStall(private val ms: Long) : Runnable {
        override fun run() = SystemClock.sleep(ms)

        override fun toString(): String = "PerfLab stall ${ms}ms"
    }

    private companion object {
        const val PROFILER_REFRESH_MS = 2_000L
        const val DECODE_PARALLELISM = 6
        const val BALLOON_STEP_MB = 64

        // Survives the screen closing so a marker can span navigation through the app.
        @Volatile
        var activeMarker: MarkerUi? = null
    }
}

/** Extra Java heap held on purpose, process-wide, so the rest of the app can be tested under memory pressure. */
internal object MemoryBalloon {
    private val chunks = ArrayList<ByteArray>()

    val heldMb: Int get() = synchronized(chunks) { chunks.size }

    /** Adds up to [mb] one-megabyte chunks, stopping while 15% of the heap limit is still free. Returns MB added. */
    fun inflate(mb: Int): Int = synchronized(chunks) {
        val runtime = Runtime.getRuntime()
        var added = 0
        while (added < mb) {
            val used = runtime.totalMemory() - runtime.freeMemory()
            if (used + CHUNK > runtime.maxMemory() * 0.85) break
            chunks += ByteArray(CHUNK).also { it.fill(1) }
            added++
        }
        PerfDiagnostics.event("lab_balloon") { "heldMb=${chunks.size} addedMb=$added" }
        added
    }

    fun release() = synchronized(chunks) {
        chunks.clear()
        PerfDiagnostics.event("lab_balloon") { "heldMb=0" }
    }

    private const val CHUNK = 1_048_576
}
