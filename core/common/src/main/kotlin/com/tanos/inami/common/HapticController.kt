package com.tanos.inami.common

import android.annotation.SuppressLint
import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.VibrationEffect.Composition
import android.os.Vibrator
import android.os.VibratorManager
import androidx.compose.runtime.staticCompositionLocalOf

/**
 * HapticController: Orchestrates physical simulation using Primitives and Waveforms.
 */
class HapticController(context: Context) {
    private val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        val manager = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager
        manager.defaultVibrator
    } else {
        @Suppress("DEPRECATION")
        context.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
    }

    @SuppressLint("MissingPermission")
    private fun play(effect: VibrationEffect) {
        if (vibrator.hasVibrator()) {
            vibrator.vibrate(effect)
        }
    }

    // --- Category A: Primitive Compositions (API 30+) ---

    fun menuRippleOpen() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val composition = VibrationEffect.startComposition()
            composition.addPrimitive(Composition.PRIMITIVE_LOW_TICK, 0.2f, 15)
            composition.addPrimitive(Composition.PRIMITIVE_LOW_TICK, 0.35f, 15)
            composition.addPrimitive(Composition.PRIMITIVE_LOW_TICK, 0.5f, 15)
            composition.addPrimitive(Composition.PRIMITIVE_LOW_TICK, 0.65f, 15)
            composition.addPrimitive(Composition.PRIMITIVE_LOW_TICK, 0.8f, 15)
            composition.addPrimitive(Composition.PRIMITIVE_SPIN, 0.8f)
            play(composition.compose())
        }
    }

    fun cardSnapUp() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            play(
                VibrationEffect.startComposition()
                    .addPrimitive(Composition.PRIMITIVE_QUICK_RISE, 0.7f)
                    .addPrimitive(Composition.PRIMITIVE_CLICK, 1.0f, 20)
                    .compose()
            )
        }
    }

    fun bottomSheetDismiss() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            play(
                VibrationEffect.startComposition()
                    .addPrimitive(Composition.PRIMITIVE_THUD, 1.0f)
                    .addPrimitive(Composition.PRIMITIVE_SLOW_RISE, 0.2f, 50)
                    .compose()
            )
        }
    }

    fun toggleSwitch() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            play(
                VibrationEffect.startComposition()
                    .addPrimitive(Composition.PRIMITIVE_TICK, 0.4f)
                    .addPrimitive(Composition.PRIMITIVE_CLICK, 0.7f, 30)
                    .compose()
            )
        }
    }

    fun infiniteScrollTick() {
        // Map texture_tick -> LOW_TICK (API 31)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            play(
                VibrationEffect.startComposition()
                    .addPrimitive(Composition.PRIMITIVE_LOW_TICK, 0.15f)
                    .compose()
            )
        }
    }

    fun elasticBounce() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            play(
                VibrationEffect.startComposition()
                    .addPrimitive(Composition.PRIMITIVE_SLOW_RISE, 0.6f)
                    .addPrimitive(Composition.PRIMITIVE_LOW_TICK, 0.4f, 20)
                    .addPrimitive(Composition.PRIMITIVE_LOW_TICK, 0.2f, 20)
                    .compose()
            )
        }
    }

    fun contextMenuPop() {
        // Map quick_click -> CLICK (API 30)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            play(
                VibrationEffect.startComposition()
                    .addPrimitive(Composition.PRIMITIVE_CLICK, 0.3f)
                    .addPrimitive(Composition.PRIMITIVE_CLICK, 0.6f, 10)
                    .addPrimitive(Composition.PRIMITIVE_CLICK, 0.9f, 10)
                    .compose()
            )
        }
    }

    fun successPulse() {
        // Map heavy_click -> CLICK at max intensity
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            play(
                VibrationEffect.startComposition()
                    .addPrimitive(Composition.PRIMITIVE_CLICK, 1.0f)
                    .compose()
            )
        }
    }

    fun errorJudder() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            play(
                VibrationEffect.startComposition()
                    .addPrimitive(Composition.PRIMITIVE_THUD, 1.0f)
                    .addPrimitive(Composition.PRIMITIVE_THUD, 1.0f, 25)
                    .addPrimitive(Composition.PRIMITIVE_THUD, 1.0f, 25)
                    .compose()
            )
        }
    }

    fun microNudge() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            play(
                VibrationEffect.startComposition()
                    .addPrimitive(Composition.PRIMITIVE_LOW_TICK, 0.3f)
                    .addPrimitive(Composition.PRIMITIVE_SLOW_RISE, 0.3f)
                    .compose()
            )
        }
    }

    // --- Category B: Custom Amplitude Waveforms (API 26+) ---

    fun frictionSlide() {
        val timings = longArrayOf(10, 10, 10, 10, 10, 10, 10, 10, 10)
        val amplitudes = intArrayOf(0, 30, 60, 45, 75, 90, 50, 30, 0)
        play(VibrationEffect.createWaveform(timings, amplitudes, -1))
    }

    fun pressureWave() {
        val timings = LongArray(10) { 15L }
        val amplitudes = intArrayOf(0, 40, 90, 150, 200, 200, 150, 90, 40, 0)
        play(VibrationEffect.createWaveform(timings, amplitudes, -1))
    }

    fun explosionBurst() {
        val timings = LongArray(8) { 12L }
        val amplitudes = intArrayOf(255, 128, 64, 32, 16, 8, 4, 0)
        play(VibrationEffect.createWaveform(timings, amplitudes, -1))
    }

    fun magneticDrag() {
        val timings = LongArray(12) { 8L }
        val amplitudes = intArrayOf(80, 20, 80, 20, 80, 20, 80, 20, 80, 20, 80, 20)
        play(VibrationEffect.createWaveform(timings, amplitudes, -1))
    }

    fun dropletSplash() {
        val timings = longArrayOf(5, 40, 15, 15, 15, 15)
        val amplitudes = intArrayOf(40, 0, 100, 70, 40, 10)
        play(VibrationEffect.createWaveform(timings, amplitudes, -1))
    }

    fun gearRatchet() {
        val timings = longArrayOf(8, 20, 8, 20, 8, 20, 8, 20)
        val amplitudes = intArrayOf(180, 0, 180, 0, 180, 0, 180, 0)
        play(VibrationEffect.createWaveform(timings, amplitudes, -1))
    }

    fun engineRev() {
        val timings = longArrayOf(25, 20, 16, 13, 11, 9, 8)
        val amplitudes = intArrayOf(30, 60, 100, 140, 180, 210, 240)
        play(VibrationEffect.createWaveform(timings, amplitudes, -1))
    }

    fun pendulumSwing() {
        val timings = longArrayOf(40, 40, 40, 40, 40, 40, 40)
        val amplitudes = intArrayOf(180, 0, 120, 0, 60, 0, 20)
        play(VibrationEffect.createWaveform(timings, amplitudes, -1))
    }

    fun heartbeat() {
        val timings = longArrayOf(40, 60, 40, 200, 70, 50, 40)
        val amplitudes = intArrayOf(0, 140, 30, 0, 200, 50, 0)
        play(VibrationEffect.createWaveform(timings, amplitudes, -1))
    }

    fun fadeIn() {
        val timings = LongArray(9) { 15L }
        val amplitudes = intArrayOf(0, 5, 15, 30, 50, 70, 90, 120, 150)
        play(VibrationEffect.createWaveform(timings, amplitudes, -1))
    }
}

val LocalHapticController = staticCompositionLocalOf<HapticController> {
    error("No HapticController provided")
}
