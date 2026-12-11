package com.tanos.inami.designsystem

import android.annotation.SuppressLint
import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.VibrationEffect.Composition
import android.os.Vibrator
import android.os.VibratorManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext

class HapticController(context: Context) : InamiHapticFeedback {
    override var enabled: Boolean = true

    private val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        val manager = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager
        manager.defaultVibrator
    } else {
        @Suppress("DEPRECATION")
        context.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
    }

    @SuppressLint("MissingPermission")
    private fun play(effect: VibrationEffect) {
        if (enabled && vibrator.hasVibrator()) {
            vibrator.vibrate(effect)
        }
    }


    override fun pillTabSwitch() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            play(
                VibrationEffect.startComposition()
                    .addPrimitive(Composition.PRIMITIVE_CLICK, 0.4f)
                    .addPrimitive(Composition.PRIMITIVE_TICK, 0.4f, 15)
                    .compose()
            )
        }
    }

    override fun accordionUnfold() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            play(
                VibrationEffect.startComposition()
                    .addPrimitive(Composition.PRIMITIVE_TICK, 0.6f)
                    .addPrimitive(Composition.PRIMITIVE_TICK, 0.4f, 12)
                    .addPrimitive(Composition.PRIMITIVE_TICK, 0.2f, 12)
                    .compose()
            )
        }
    }

    override fun dockIconMagnetism(intensity: Float) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            play(
                VibrationEffect.startComposition()
                    .addPrimitive(Composition.PRIMITIVE_SLOW_RISE, 0.4f * intensity)
                    .addPrimitive(Composition.PRIMITIVE_CLICK, 0.8f * intensity, 10)
                    .compose()
            )
        }
    }

    override fun dockIconMagnetismSoft(intensity: Float) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            play(
                VibrationEffect.startComposition()
                    .addPrimitive(Composition.PRIMITIVE_SLOW_RISE, 0.25f * intensity)
                    .addPrimitive(Composition.PRIMITIVE_TICK, 0.1f * intensity, 10)
                    .compose()
            )
        }
    }

    override fun pullRefreshTension(depth: Float) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val comp = VibrationEffect.startComposition()
            val scale = depth.coerceIn(0f, 1f)
            comp.addPrimitive(Composition.PRIMITIVE_LOW_TICK, 0.2f + (0.5f * scale))
            play(comp.compose())
        }
    }

    override fun pullRefreshRelease() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            play(
                VibrationEffect.startComposition()
                    .addPrimitive(Composition.PRIMITIVE_CLICK, 1.0f)
                    .compose()
            )
        }
    }


    override fun microDialPrecision() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            play(
                VibrationEffect.startComposition()
                    .addPrimitive(Composition.PRIMITIVE_LOW_TICK, 0.2f)
                    .compose()
            )
        }
    }

    override fun heavyCameraShutter() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            play(
                VibrationEffect.startComposition()
                    .addPrimitive(Composition.PRIMITIVE_THUD, 1.0f)
                    .addPrimitive(Composition.PRIMITIVE_CLICK, 0.7f, 8)
                    .compose()
            )
        }
    }


    override fun raindropSplashClean() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            play(
                VibrationEffect.startComposition()
                    .addPrimitive(Composition.PRIMITIVE_CLICK, 0.6f)
                    .addPrimitive(Composition.PRIMITIVE_TICK, 0.2f, 30)
                    .compose()
            )
        }
    }


    override fun quickClick() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            play(VibrationEffect.startComposition().addPrimitive(Composition.PRIMITIVE_CLICK, 0.5f).compose())
        }
    }

    override fun toggleSwitch() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            play(
                VibrationEffect.startComposition()
                    .addPrimitive(Composition.PRIMITIVE_TICK, 0.4f)
                    .addPrimitive(Composition.PRIMITIVE_CLICK, 0.7f, 30)
                    .compose()
            )
        }
    }
    
    override fun sectionOpen() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            play(
                VibrationEffect.startComposition()
                    .addPrimitive(Composition.PRIMITIVE_QUICK_RISE, 0.4f)
                    .addPrimitive(Composition.PRIMITIVE_TICK, 0.3f, 10)
                    .compose()
            )
        }
    }

    override fun sectionClose() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            play(
                VibrationEffect.startComposition()
                    .addPrimitive(Composition.PRIMITIVE_CLICK, 0.3f)
                    .addPrimitive(Composition.PRIMITIVE_QUICK_FALL, 0.2f, 10)
                    .compose()
            )
        }
    }

    override fun screenTransition() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            play(
                VibrationEffect.startComposition()
                    .addPrimitive(Composition.PRIMITIVE_CLICK, 0.3f)
                    .compose()
            )
        }
    }

    override fun playerOpen() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            play(
                VibrationEffect.startComposition()
                    .addPrimitive(Composition.PRIMITIVE_CLICK, 0.55f)
                    .compose()
            )
        }
    }

    override fun elasticBounce() {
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

    override fun successPulse() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            play(
                VibrationEffect.startComposition()
                    .addPrimitive(Composition.PRIMITIVE_CLICK, 1.0f)
                    .compose()
            )
        }
    }

    /** One light tap per beat: short enough that a fast song never blurs into a buzz. */
    override fun beatTick() {
        when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && vibrator.areAllPrimitivesSupported(Composition.PRIMITIVE_TICK) ->
                play(VibrationEffect.startComposition().addPrimitive(Composition.PRIMITIVE_TICK, 0.5f).compose())
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q -> play(VibrationEffect.createPredefined(VibrationEffect.EFFECT_TICK))
        }
    }

    override fun infiniteScrollTick() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            play(
                VibrationEffect.startComposition()
                    .addPrimitive(Composition.PRIMITIVE_LOW_TICK, 0.15f)
                    .compose()
            )
        }
    }

    override fun fadeIn() {
        val timings = LongArray(9) { 15L }
        val amplitudes = intArrayOf(0, 5, 15, 30, 50, 70, 90, 120, 150)
        play(VibrationEffect.createWaveform(timings, amplitudes, -1))
    }

    override fun dropletSplash() {
        val timings = longArrayOf(5, 40, 15, 15, 15, 15)
        val amplitudes = intArrayOf(40, 0, 100, 70, 40, 10)
        play(VibrationEffect.createWaveform(timings, amplitudes, -1))
    }
}

@Composable
fun rememberHapticController(): HapticController {
    val context = LocalContext.current
    return remember(context) { HapticController(context) }
}
