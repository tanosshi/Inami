package com.tanos.inami.playback.audio.equalizer

import com.tanos.inami.model.EqualizerChannelTarget
import com.tanos.inami.model.EqualizerPreset
import com.tanos.inami.model.validated
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.pow

data class RuntimeFilterSection(
    val bandId: String,
    val target: EqualizerChannelTarget,
    val coefficients: BiquadCoefficients,
)

data class EqualizerRuntimeSnapshot(
    val revision: Long,
    val enabled: Boolean,
    val presetId: String,
    val effectivePreampDb: Double,
    val limiterEnabled: Boolean,
    val limiterThresholdDb: Double,
    val limiterReleaseMs: Double,
    val sideGainDb: Double,
    val sections: List<RuntimeFilterSection>,
) {
    companion object {
        val BYPASSED = EqualizerRuntimeSnapshot(
            revision = 0,
            enabled = false,
            presetId = "builtin:flat",
            effectivePreampDb = 0.0,
            limiterEnabled = false,
            limiterThresholdDb = -0.5,
            limiterReleaseMs = 100.0,
            sideGainDb = 0.0,
            sections = emptyList(),
        )
    }
}

@Singleton
class EqualizerRuntime @Inject constructor() {
    private data class Request(val preset: EqualizerPreset, val enabled: Boolean, val revision: Long)

    private val revisions = AtomicLong(0)
    private val baseRequest = AtomicReference(Request(com.tanos.inami.model.BuiltInEqualizerPresets.flat, false, 0))
    private val auditionRequest = AtomicReference<Request?>(null)
    private val requested = AtomicReference(EqualizerRuntimeSnapshot.BYPASSED)
    @Volatile private var sampleRate = 48_000

    fun submit(preset: EqualizerPreset, enabled: Boolean) {
        val next = Request(preset, enabled, revisions.incrementAndGet())
        baseRequest.set(next)
        if (auditionRequest.get() == null) compile(next)
    }

    fun setAuditionOverride(preset: EqualizerPreset, enabled: Boolean) {
        val next = Request(preset, enabled, revisions.incrementAndGet())
        auditionRequest.set(next)
        compile(next)
    }

    fun clearAuditionOverride() {
        auditionRequest.set(null)
        val base = baseRequest.get().copy(revision = revisions.incrementAndGet())
        baseRequest.set(base)
        compile(base)
    }

    fun configure(sampleRate: Int) {
        if (sampleRate <= 0 || sampleRate == this.sampleRate) return
        this.sampleRate = sampleRate
        val current = auditionRequest.get() ?: baseRequest.get()
        compile(current.copy(revision = revisions.incrementAndGet()))
    }

    fun submit(snapshot: EqualizerRuntimeSnapshot) {
        requested.set(snapshot)
    }

    fun latest(): EqualizerRuntimeSnapshot = requested.get()

    private fun compile(request: Request) {
        requested.set(
            EqualizerRuntimeCompiler.compile(request.preset, request.enabled, sampleRate, request.revision),
        )
    }
}

object EqualizerRuntimeCompiler {
    fun compile(
        preset: EqualizerPreset,
        enabled: Boolean,
        sampleRate: Int,
        revision: Long,
        upstreamGainDb: Double = 0.0,
    ): EqualizerRuntimeSnapshot {
        val safePreset = preset.validated(sampleRate)
        val sections = safePreset.bands
            .asSequence()
            .filter { it.enabled }
            .flatMap { band ->
                FilterCoefficientFactory.create(band, sampleRate).asSequence().map { coefficients ->
                    RuntimeFilterSection(band.id, band.channelTarget, coefficients)
                }
            }
            .take(MAX_RUNTIME_SECTIONS)
            .toList()
        val effectivePreamp = AutoHeadroomCalculator.effectivePreampDb(
            preset = safePreset,
            sections = sections,
            sampleRate = sampleRate,
            upstreamGainDb = upstreamGainDb,
        )
        return EqualizerRuntimeSnapshot(
            revision = revision,
            enabled = enabled,
            presetId = safePreset.id,
            effectivePreampDb = effectivePreamp,
            limiterEnabled = safePreset.limiter.enabled,
            limiterThresholdDb = safePreset.limiter.thresholdDb,
            limiterReleaseMs = safePreset.limiter.releaseMs,
            sideGainDb = if (safePreset.width.enabled) safePreset.width.sideGainDb else 0.0,
            sections = sections,
        )
    }

    const val MAX_RUNTIME_SECTIONS = 128
}

object AutoHeadroomCalculator {
    fun effectivePreampDb(
        preset: EqualizerPreset,
        sections: List<RuntimeFilterSection>,
        sampleRate: Int,
        upstreamGainDb: Double,
    ): Double {
        val user = preset.preamp.userPreampDb
        if (!preset.preamp.autoHeadroomEnabled || sections.isEmpty()) return user
        val frequencies = buildSet {
            val lower = 10.0
            val upper = (sampleRate * 0.49).coerceAtMost(40_000.0)
            repeat(512) { index ->
                add(lower * (upper / lower).pow(index.toDouble() / 511.0))
            }
            preset.bands.filter { it.enabled }.forEach { band ->
                add(band.frequencyHz.coerceIn(lower, upper))
                val offset = 2.0.pow(1.0 / (8.0 * band.q.coerceAtLeast(0.05)))
                add((band.frequencyHz / offset).coerceIn(lower, upper))
                add((band.frequencyHz * offset).coerceIn(lower, upper))
            }
            add(lower)
            add(upper)
        }
        var maximumBoost = 0.0
        for (frequency in frequencies) {
            val all = sections.filter { it.target == EqualizerChannelTarget.ALL }
                .sumOf { it.coefficients.magnitudeDb(frequency, sampleRate) }
            val left = sections.filter { it.target == EqualizerChannelTarget.LEFT }
                .sumOf { it.coefficients.magnitudeDb(frequency, sampleRate) }
            val right = sections.filter { it.target == EqualizerChannelTarget.RIGHT }
                .sumOf { it.coefficients.magnitudeDb(frequency, sampleRate) }
            val mid = sections.filter { it.target == EqualizerChannelTarget.MID }
                .sumOf { it.coefficients.magnitudeDb(frequency, sampleRate) }
            val side = sections.filter { it.target == EqualizerChannelTarget.SIDE }
                .sumOf { it.coefficients.magnitudeDb(frequency, sampleRate) }
            val width = preset.width.sideGainDb.takeIf { preset.width.enabled } ?: 0.0
            val worstPath = maxOf(all + left, all + right, all + mid, all + side + width)
            maximumBoost = maxOf(maximumBoost, worstPath + upstreamGainDb.coerceAtLeast(0.0))
        }
        val automaticMaximum = if (maximumBoost > 0.0) {
            -maximumBoost - preset.preamp.safetyMarginDb
        } else {
            0.0
        }
        return minOf(user, automaticMaximum).takeIf(Double::isFinite) ?: user
    }
}
