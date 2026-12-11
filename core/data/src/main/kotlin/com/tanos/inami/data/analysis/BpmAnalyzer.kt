package com.tanos.inami.data.analysis

import android.net.Uri
import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import javax.inject.Inject

class BpmAnalyzer @Inject constructor(
    private val decoder: PcmDecoder,
    @Dispatcher(InamiDispatcher.Default) private val defaultDispatcher: CoroutineDispatcher,
) {
    data class WindowBpm(
        val startMs: Long,
        val endMs: Long,
        val bpm: Float,
        val confidence: Float,
        val beatPhaseMs: Long,
    )

    data class Result(
        val windows: List<WindowBpm>,
        val dominantBpm: Float,
        val sampleRate: Int,
        val analysisTimeMs: Long,
    )

    suspend fun analyze(
        uri: Uri,
        durationMs: Long,
        startMs: Long = 0L,
        spanMs: Long = Long.MAX_VALUE,
        onProgress: (Float) -> Unit = {},
    ): Result = withContext(defaultDispatcher) {
        val startedAt = System.currentTimeMillis()
        val origin = startMs.coerceAtLeast(0L)
        val envelopes = ArrayList<TempoTracker.Envelope>()
        var sampleRate = 44_100
        var channels = 2
        var windowFrames = sampleRate.toLong() * WINDOW_SECONDS
        var framesInWindow = 0L
        var framesTotal = 0L

        decoder.decode(
            uri = uri,
            startUs = origin * 1_000,
            endUs = if (spanMs == Long.MAX_VALUE) Long.MAX_VALUE else (origin + spanMs) * 1_000,
            onFormat = { format ->
                sampleRate = format.sampleRate
                channels = format.channels.coerceAtLeast(1)
                windowFrames = sampleRate.toLong() * WINDOW_SECONDS
            },
            onSamples = { samples, count ->
                var offset = 0
                while (offset + channels <= count) {
                    if (envelopes.isEmpty() || framesInWindow == windowFrames) {
                        envelopes += TempoTracker.Envelope(sampleRate)
                        framesInWindow = 0L
                    }
                    val frames = minOf((count - offset) / channels.toLong(), windowFrames - framesInWindow).toInt()
                    envelopes.last().accept(samples, frames * channels, channels, offset)
                    offset += frames * channels
                    framesInWindow += frames
                    framesTotal += frames
                }
                if (durationMs > 0) {
                    onProgress((framesTotal * 1_000f / sampleRate / durationMs).coerceIn(0f, 1f))
                }
            },
        )

        val windows = envelopes.mapIndexedNotNull { index, envelope ->
            val tempo = TempoTracker.estimate(listOf(envelope))
            if (tempo.bpm <= 0f) return@mapIndexedNotNull null
            val windowStartMs = origin + index * WINDOW_SECONDS * 1_000L
            WindowBpm(
                startMs = windowStartMs,
                endMs = windowStartMs + (envelope.hops * 1_000f / envelope.rate).toLong(),
                bpm = tempo.bpm,
                confidence = tempo.confidence,
                beatPhaseMs = windowStartMs + (TempoTracker.beatPhaseSeconds(envelope, tempo.bpm) * 1_000).toLong(),
            )
        }

        Result(
            windows = windows,
            dominantBpm = TempoTracker.estimate(envelopes).bpm,
            sampleRate = sampleRate,
            analysisTimeMs = System.currentTimeMillis() - startedAt,
        )
    }

    private companion object {
        const val WINDOW_SECONDS = 30
    }
}
