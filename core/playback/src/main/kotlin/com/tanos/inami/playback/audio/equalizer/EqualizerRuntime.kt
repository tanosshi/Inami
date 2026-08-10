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

enum class EqualizerComparisonMode { EQUALIZED, ORIGINAL }

data class EffectiveEqualizerState(
    val globallyEnabled: Boolean,
    val temporarilyBypassed: Boolean = false,
    val bitPerfectForcedBypass: Boolean = false,
    val comparisonMode: EqualizerComparisonMode = EqualizerComparisonMode.EQUALIZED,
)

fun shouldProcessEqualizer(state: EffectiveEqualizerState): Boolean =
    state.globallyEnabled &&
        !state.temporarilyBypassed &&
        !state.bitPerfectForcedBypass &&
        state.comparisonMode != EqualizerComparisonMode.ORIGINAL

data class EqualizerRuntimeSnapshot(
    val revision: Long,
    val globallyEnabled: Boolean,
    val temporarilyBypassed: Boolean,
    val bitPerfectForcedBypass: Boolean,
    val comparisonMode: EqualizerComparisonMode,
    val presetId: String,
    val effectivePreampDb: Double,
    val limiterEnabled: Boolean,
    val limiterThresholdDb: Double,
    val limiterReleaseMs: Double,
    val sideGainDb: Double,
    val sections: List<RuntimeFilterSection>,
) {
    val enabled: Boolean
        get() = shouldProcessEqualizer(
            EffectiveEqualizerState(
                globallyEnabled = globallyEnabled,
                temporarilyBypassed = temporarilyBypassed,
                bitPerfectForcedBypass = bitPerfectForcedBypass,
                comparisonMode = comparisonMode,
            ),
        )

    companion object {
        val BYPASSED = EqualizerRuntimeSnapshot(
            revision = 0,
            globallyEnabled = false,
            temporarilyBypassed = false,
            bitPerfectForcedBypass = false,
            comparisonMode = EqualizerComparisonMode.EQUALIZED,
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
    private data class RequestState(
        val basePreset: EqualizerPreset = com.tanos.inami.model.BuiltInEqualizerPresets.flat,
        val globallyEnabled: Boolean = false,
        val auditionPreset: EqualizerPreset? = null,
        val temporarilyBypassed: Boolean = false,
        val bitPerfectForcedBypass: Boolean = false,
        val comparisonMode: EqualizerComparisonMode = EqualizerComparisonMode.EQUALIZED,
    )

    private val revisions = AtomicLong(0)
    private val requestState = AtomicReference(RequestState())
    private val requested = AtomicReference(EqualizerRuntimeSnapshot.BYPASSED)
    @Volatile private var sampleRate = 48_000

    fun submit(preset: EqualizerPreset, enabled: Boolean) {
        updateState { copy(basePreset = preset, globallyEnabled = enabled) }
    }

    fun setAuditionOverride(preset: EqualizerPreset, enabled: Boolean) {
        updateState {
            copy(
                auditionPreset = preset,
                comparisonMode = if (enabled) {
                    EqualizerComparisonMode.EQUALIZED
                } else {
                    EqualizerComparisonMode.ORIGINAL
                },
            )
        }
    }

    fun clearAuditionOverride() {
        updateState {
            copy(
                auditionPreset = null,
                comparisonMode = EqualizerComparisonMode.EQUALIZED,
            )
        }
    }

    fun setTemporarilyBypassed(bypassed: Boolean) {
        updateState { copy(temporarilyBypassed = bypassed) }
    }

    fun setBitPerfectForcedBypass(forced: Boolean) {
        updateState { copy(bitPerfectForcedBypass = forced) }
    }

    fun configure(sampleRate: Int) {
        if (sampleRate <= 0 || sampleRate == this.sampleRate) return
        this.sampleRate = sampleRate
        compile(requestState.get(), revisions.incrementAndGet())
    }

    fun submit(snapshot: EqualizerRuntimeSnapshot) {
        requested.set(snapshot)
    }

    fun latest(): EqualizerRuntimeSnapshot = requested.get()

    private inline fun updateState(transform: RequestState.() -> RequestState) {
        while (true) {
            val current = requestState.get()
            val next = current.transform()
            if (requestState.compareAndSet(current, next)) {
                compile(next, revisions.incrementAndGet())
                return
            }
        }
    }

    private fun compile(state: RequestState, revision: Long) {
        val preset = state.auditionPreset ?: state.basePreset
        requested.set(
            EqualizerRuntimeCompiler.compile(
                preset = preset,
                state = EffectiveEqualizerState(
                    globallyEnabled = state.globallyEnabled,
                    temporarilyBypassed = state.temporarilyBypassed,
                    bitPerfectForcedBypass = state.bitPerfectForcedBypass,
                    comparisonMode = state.comparisonMode,
                ),
                sampleRate = sampleRate,
                revision = revision,
            ),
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
    ): EqualizerRuntimeSnapshot = compile(
        preset = preset,
        state = EffectiveEqualizerState(globallyEnabled = enabled),
        sampleRate = sampleRate,
        revision = revision,
        upstreamGainDb = upstreamGainDb,
    )

    fun compile(
        preset: EqualizerPreset,
        state: EffectiveEqualizerState,
        sampleRate: Int,
        revision: Long,
        upstreamGainDb: Double = 0.0,
    ): EqualizerRuntimeSnapshot {
        val safePreset = preset.validated(sampleRate)
        val sections = safePreset.bands
            .asSequence()
            .filter { it.enabled }
            .flatMap { band ->
                FilterCoefficientFactory.create(band, sampleRate)
                    .asSequence()
                    .filterNot { it.isIdentity }
                    .map { coefficients ->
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
            globallyEnabled = state.globallyEnabled,
            temporarilyBypassed = state.temporarilyBypassed,
            bitPerfectForcedBypass = state.bitPerfectForcedBypass,
            comparisonMode = state.comparisonMode,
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
