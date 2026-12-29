package com.tanos.inami.common

import android.annotation.SuppressLint
import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.VibrationEffect.Composition
import android.os.Vibrator
import android.os.VibratorManager

object PlaybackHaptics {
    /** Follows the "Rich haptics" setting. Playback also vibrates while no screen is there to ask it. */
    @Volatile
    var enabled: Boolean = true

    private fun getVibrator(context: Context): Vibrator {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val manager = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager
            manager.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
        }
    }

    @SuppressLint("MissingPermission")
    private fun play(context: Context, effect: VibrationEffect) {
        if (!enabled) return
        val vibrator = getVibrator(context)
        if (vibrator.hasVibrator()) {
            vibrator.vibrate(effect)
        }
    }

    fun playCastSearch(context: Context) {
        val timings = longArrayOf(15, 15, 15, 15, 15, 15, 15, 15, 15, 15, 15, 15, 15, 15, 15)
        val amplitudes = intArrayOf(20, 60, 110, 60, 20, 0, 20, 60, 110, 60, 20, 0, 20, 60, 110)
        play(context, VibrationEffect.createWaveform(timings, amplitudes, -1))
    }

    fun playBufferStutter(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            play(
                context,
                VibrationEffect.startComposition()
                    .addPrimitive(Composition.PRIMITIVE_LOW_TICK, 0.2f, 0)
                    .addPrimitive(Composition.PRIMITIVE_LOW_TICK, 0.2f, 40)
                    .addPrimitive(Composition.PRIMITIVE_LOW_TICK, 0.2f, 25)
                    .compose()
            )
        }
    }

    fun playSmartShuffle(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            play(
                context,
                VibrationEffect.startComposition()
                    .addPrimitive(Composition.PRIMITIVE_TICK, 0.3f, 0)
                    .addPrimitive(Composition.PRIMITIVE_TICK, 0.6f, 12)
                    .addPrimitive(Composition.PRIMITIVE_TICK, 0.4f, 8)
                    .addPrimitive(Composition.PRIMITIVE_TICK, 0.8f, 10)
                    .compose()
            )
        }
    }

    fun playDeleteItem(context: Context) {
        val timings = longArrayOf(8, 8, 8, 8, 8, 8)
        val amplitudes = intArrayOf(200, 120, 70, 35, 15, 0)
        play(context, VibrationEffect.createWaveform(timings, amplitudes, -1))
    }

    fun playAddLibrary(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            play(
                context,
                VibrationEffect.startComposition()
                    .addPrimitive(Composition.PRIMITIVE_LOW_TICK, 0.3f, 0)
                    .addPrimitive(Composition.PRIMITIVE_CLICK, 0.9f, 40)
                    .compose()
            )
        }
    }

    fun playMasterPause(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            play(
                context,
                VibrationEffect.startComposition()
                    .addPrimitive(Composition.PRIMITIVE_THUD, 0.9f, 0)
                    .addPrimitive(Composition.PRIMITIVE_LOW_TICK, 0.4f, 5)
                    .compose()
            )
        }
    }

    fun playMasterPlay(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            play(
                context,
                VibrationEffect.startComposition()
                    .addPrimitive(Composition.PRIMITIVE_CLICK, 0.7f, 0)
                    .addPrimitive(Composition.PRIMITIVE_THUD, 0.5f, 10)
                    .compose()
            )
        }
    }

    fun playSkipNext(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            play(
                context,
                VibrationEffect.startComposition()
                    .addPrimitive(Composition.PRIMITIVE_TICK, 0.4f, 0)
                    .addPrimitive(Composition.PRIMITIVE_TICK, 0.8f, 15)
                    .addPrimitive(Composition.PRIMITIVE_CLICK, 1.0f, 15)
                    .compose()
            )
        }
    }

    fun playSkipPrev(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            play(
                context,
                VibrationEffect.startComposition()
                    .addPrimitive(Composition.PRIMITIVE_CLICK, 0.8f, 0)
                    .addPrimitive(Composition.PRIMITIVE_TICK, 0.4f, 10)
                    .addPrimitive(Composition.PRIMITIVE_TICK, 0.2f, 10)
                    .compose()
            )
        }
    }

    fun playRewindSlip(context: Context) {
        val timings = longArrayOf(20, 20, 20, 20, 20, 20, 20)
        val amplitudes = intArrayOf(40, 20, 50, 25, 60, 30, 10)
        play(context, VibrationEffect.createWaveform(timings, amplitudes, -1))
    }
}
