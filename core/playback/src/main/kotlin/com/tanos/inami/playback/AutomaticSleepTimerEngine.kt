package com.tanos.inami.playback

import android.app.KeyguardManager
import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.net.wifi.WifiManager
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.model.AutomaticSleepTimerInactivityCheck
import com.tanos.inami.model.AutomaticSleepTimerSchedule
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.time.ZonedDateTime
import kotlin.math.abs
import kotlin.math.sqrt

@UnstableApi
class AutomaticSleepTimerEngine(
    private val context: Context,
    private val player: Player,
    private val sleepTimer: SleepTimerController,
    private val settingsRepository: SettingsRepository,
    private val scope: CoroutineScope,
    private val interactionClock: UserInteractionClock,
    private val isCrossfadeAdvance: () -> Boolean = { false },
) {
    private data class Config(
        val enabled: Boolean,
        val schedule: AutomaticSleepTimerSchedule,
        val bedtimeMinutes: Int,
        val checks: Set<AutomaticSleepTimerInactivityCheck>,
        val fadeOut: Boolean,
    )

    @Volatile private var config = Config(
        enabled = false,
        schedule = AutomaticSleepTimerSchedule.MIDNIGHT,
        bedtimeMinutes = 120,
        checks = emptySet(),
        fadeOut = true,
    )

    private var settingsJob: Job? = null
    private var evalJob: Job? = null
    private var receiversRegistered = false
    private var audioDeviceCallbackRegistered = false
    private var sensorRegistered = false

    @Volatile private var screenOffSinceMs = 0L
    @Volatile private var lockedSinceMs = 0L
    @Volatile private var lastInteractionMs = 0L
    @Volatile private var stillSinceMs = 0L
    @Volatile private var autoStreak = 0
    private var lastAutoTriggerAtMs = 0L
    private var cooldownUntilMs = 0L
    private var lastTriggeredWindowKey = Long.MIN_VALUE
    private var lastTransitionMediaId: String? = null
    private var lastTransitionAtMs = 0L
    private val prefs by lazy { context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE) }

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val now = SystemClock.elapsedRealtime()
            when (intent.action) {
                Intent.ACTION_SCREEN_OFF -> screenOffSinceMs = now
                Intent.ACTION_SCREEN_ON -> {
                    screenOffSinceMs = 0L
                    lastInteractionMs = now
                }
                Intent.ACTION_USER_PRESENT -> {
                    lockedSinceMs = 0L
                    lastInteractionMs = now
                }
            }
            evaluateSafely("broadcast ${intent.action}")
        }
    }

    private val audioDeviceCallback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>) {
            evaluateSafely("audio device connected")
        }

        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>) {
            evaluateSafely("audio device disconnected")
        }
    }

    private val playerListener = object : Player.Listener {
        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            val now = SystemClock.elapsedRealtime()
            val mediaId = mediaItem?.mediaId
            val duplicate = mediaId != null && mediaId == lastTransitionMediaId && now - lastTransitionAtMs < DUPLICATE_TRANSITION_MS
            lastTransitionMediaId = mediaId
            lastTransitionAtMs = now
            if (duplicate) return
            when (reason) {
                Player.MEDIA_ITEM_TRANSITION_REASON_AUTO -> autoStreak++
                Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT -> autoStreak++
                else -> {
                    if (isCrossfadeAdvance()) {
                        autoStreak++
                    } else {
                        autoStreak = 0
                        lastInteractionMs = SystemClock.elapsedRealtime()
                    }
                }
            }
        }

        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            if (reason == Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST) {
                lastInteractionMs = SystemClock.elapsedRealtime()
            }
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (!isPlaying) return
            if (lastAutoTriggerAtMs > 0L) {
                // User resumed after an automatic pause — don't immediately pause again.
                cooldownUntilMs = SystemClock.elapsedRealtime() + RESUME_COOLDOWN_MS
                lastAutoTriggerAtMs = 0L
            } else {
                evaluateSafely("playback started")
            }
        }
    }

    private val motionListener = object : SensorEventListener {
        override fun onSensorChanged(event: SensorEvent) {
            val magnitude = sqrt(
                event.values[0] * event.values[0] +
                    event.values[1] * event.values[1] +
                    event.values[2] * event.values[2],
            )
            if (abs(magnitude - GRAVITY_MS2) > MOTION_THRESHOLD_MS2) {
                stillSinceMs = SystemClock.elapsedRealtime()
            }
        }

        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
    }

    fun start() {
        val now = SystemClock.elapsedRealtime()
        lastInteractionMs = now
        stillSinceMs = now
        val powerManager = context.getSystemService(PowerManager::class.java)
        if (powerManager?.isInteractive == false) screenOffSinceMs = now
        val keyguardManager = context.getSystemService(KeyguardManager::class.java)
        if (keyguardManager?.isKeyguardLocked == true) lockedSinceMs = now

        lastTriggeredWindowKey = prefs.getLong(KEY_BEDTIME_WINDOW, Long.MIN_VALUE)
        player.addListener(playerListener)
        settingsJob = settingsRepository.observeSettings()
            .map {
                Config(
                    enabled = it.automaticSleepTimerEnabled,
                    schedule = it.automaticSleepTimerSchedule,
                    bedtimeMinutes = it.automaticSleepTimerBedtimeMinutes,
                    checks = it.automaticSleepTimerInactivityChecks,
                    fadeOut = it.sleepTimerFadeOut,
                )
            }
            .distinctUntilChanged()
            .onEach { updated ->
                config = updated
                syncMonitors()
                evaluateSafely("settings changed")
            }
            .launchIn(scope)
        evalJob = scope.launch {
            while (isActive) {
                evaluateSafely("poll")
                delay(EVAL_INTERVAL_MS)
            }
        }
    }

    fun release() {
        settingsJob?.cancel()
        settingsJob = null
        evalJob?.cancel()
        evalJob = null
        player.removeListener(playerListener)
        unregisterReceivers()
        unregisterAudioDeviceCallback()
        unregisterMotionSensor()
    }

    private fun syncMonitors() {
        val wantsInactivity = config.enabled && config.schedule == AutomaticSleepTimerSchedule.PHONE_INACTIVITY
        if (wantsInactivity) {
            registerReceivers()
            registerAudioDeviceCallback()
        } else {
            unregisterReceivers()
            unregisterAudioDeviceCallback()
        }
        val wantsMotion = wantsInactivity && AutomaticSleepTimerInactivityCheck.LOW_MOTION in config.checks
        if (wantsMotion) registerMotionSensor() else unregisterMotionSensor()
    }

    private fun evaluateSafely(source: String) {
        runCatching { evaluate() }
            .onFailure { Log.e(TAG, "automatic sleep evaluation failed: $source", it) }
    }

    private fun evaluate() {
        val current = config
        if (!current.enabled || !player.isPlaying) return
        if (sleepTimer.state.value != SleepTimerState.Inactive) return
        val now = SystemClock.elapsedRealtime()
        if (now < cooldownUntilMs) return

        when (current.schedule) {
            AutomaticSleepTimerSchedule.MIDNIGHT -> evaluateBedtime(current)
            AutomaticSleepTimerSchedule.PHONE_INACTIVITY -> evaluateInactivity(current, now)
        }
    }

    fun isBedtimeApproaching(): Boolean {
        val current = config
        if (!current.enabled || current.schedule != AutomaticSleepTimerSchedule.MIDNIGHT) return false
        val localNow = ZonedDateTime.now()
        return AutomaticSleepRules.minutesUntilBedtime(localNow.hour * 60 + localNow.minute, current.bedtimeMinutes) <=
            AutomaticSleepRules.WIND_DOWN_MINUTES
    }

    private fun evaluateBedtime(current: Config) {
        val localNow = ZonedDateTime.now()
        val nowMinutesOfDay = localNow.hour * 60 + localNow.minute
        if (!AutomaticSleepRules.isWithinBedtimeWindow(nowMinutesOfDay, current.bedtimeMinutes)) return
        val windowKey = AutomaticSleepRules.bedtimeWindowKey(
            localEpochDay = localNow.toLocalDate().toEpochDay(),
            nowMinutesOfDay = nowMinutesOfDay,
            bedtimeMinutes = current.bedtimeMinutes,
        )
        if (windowKey == lastTriggeredWindowKey) return
        lastTriggeredWindowKey = windowKey
        prefs.edit().putLong(KEY_BEDTIME_WINDOW, windowKey).apply()
        trigger(current, "bedtime window (bedtime=${current.bedtimeMinutes}min)")
    }

    private fun evaluateInactivity(current: Config, now: Long) {
        if (current.checks.isEmpty()) return
        refreshPolledSignals(now)
        val anyHolds = AutomaticSleepRules.shouldTriggerInactivity(
            current.checks.map { holds(it, now) },
        )
        if (anyHolds) trigger(current, "inactivity checks ${current.checks}")
    }

    private fun refreshPolledSignals(now: Long) {
        val powerManager = context.getSystemService(PowerManager::class.java)
        if (powerManager?.isInteractive == false) {
            if (screenOffSinceMs == 0L) screenOffSinceMs = now
        } else {
            screenOffSinceMs = 0L
        }

        val keyguard = context.getSystemService(KeyguardManager::class.java)
        if (keyguard?.isKeyguardLocked == true) {
            if (lockedSinceMs == 0L) lockedSinceMs = now
        } else {
            lockedSinceMs = 0L
        }
    }

    private fun holds(check: AutomaticSleepTimerInactivityCheck, now: Long): Boolean = when (check) {
        AutomaticSleepTimerInactivityCheck.WIFI_DISABLED ->
            context.applicationContext.getSystemService(WifiManager::class.java)?.isWifiEnabled == false
        AutomaticSleepTimerInactivityCheck.PHONE_LOCKED_5_MIN ->
            lockedSinceMs != 0L && now - lockedSinceMs >= 5 * MINUTE_MS
        AutomaticSleepTimerInactivityCheck.NO_MANUAL_TRACK_CHANGE_3_SONGS ->
            autoStreak >= 3
        AutomaticSleepTimerInactivityCheck.SCREEN_OFF_10_MIN ->
            screenOffSinceMs != 0L && now - screenOffSinceMs >= 10 * MINUTE_MS
        AutomaticSleepTimerInactivityCheck.NO_TOUCH_INPUT_15_MIN ->
            // Touches outside Inami need an accessibility service; screen-on, unlock and manual
            now - maxOf(lastInteractionMs, interactionClock.lastInteractionMs) >= 15 * MINUTE_MS
        AutomaticSleepTimerInactivityCheck.LOW_MOTION ->
            sensorRegistered && now - stillSinceMs >= 10 * MINUTE_MS
        AutomaticSleepTimerInactivityCheck.DO_NOT_DISTURB_ON ->
            context.getSystemService(NotificationManager::class.java)?.currentInterruptionFilter
                .let { it != null && it != NotificationManager.INTERRUPTION_FILTER_ALL && it != NotificationManager.INTERRUPTION_FILTER_UNKNOWN }
        AutomaticSleepTimerInactivityCheck.NOT_CHARGING ->
            context.getSystemService(BatteryManager::class.java)?.isCharging == false
        AutomaticSleepTimerInactivityCheck.HEADPHONES_DISCONNECTED ->
            context.getSystemService(AudioManager::class.java)
                ?.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
                ?.none { it.type in HEADPHONE_DEVICE_TYPES } != false
    }

    private fun trigger(current: Config, reason: String) {
        Log.i(TAG, "automatic sleep timer pausing playback: $reason")
        lastAutoTriggerAtMs = SystemClock.elapsedRealtime()
        sleepTimer.pauseNow(fadeOut = current.fadeOut)
    }

    private fun registerReceivers() {
        if (receiversRegistered) return
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_USER_PRESENT)
            addAction(Intent.ACTION_POWER_CONNECTED)
            addAction(Intent.ACTION_POWER_DISCONNECTED)
            addAction(WifiManager.WIFI_STATE_CHANGED_ACTION)
            addAction(NotificationManager.ACTION_INTERRUPTION_FILTER_CHANGED)
        }
        runCatching { context.registerReceiver(screenReceiver, filter) }
            .onSuccess { receiversRegistered = true }
    }

    private fun unregisterReceivers() {
        if (!receiversRegistered) return
        runCatching { context.unregisterReceiver(screenReceiver) }
        receiversRegistered = false
    }

    private fun registerAudioDeviceCallback() {
        if (audioDeviceCallbackRegistered || Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return
        val audioManager = context.getSystemService(AudioManager::class.java) ?: return
        runCatching { audioManager.registerAudioDeviceCallback(audioDeviceCallback, null) }
            .onSuccess { audioDeviceCallbackRegistered = true }
            .onFailure { Log.e(TAG, "audio device callback registration failed", it) }
    }

    private fun unregisterAudioDeviceCallback() {
        if (!audioDeviceCallbackRegistered || Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return
        context.getSystemService(AudioManager::class.java)
            ?.let { audioManager -> runCatching { audioManager.unregisterAudioDeviceCallback(audioDeviceCallback) } }
        audioDeviceCallbackRegistered = false
    }

    private fun registerMotionSensor() {
        if (sensorRegistered) return
        val sensorManager = context.getSystemService(SensorManager::class.java) ?: return
        val accelerometer = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) ?: return
        stillSinceMs = SystemClock.elapsedRealtime()
        sensorRegistered = sensorManager.registerListener(
            motionListener,
            accelerometer,
            SensorManager.SENSOR_DELAY_NORMAL,
        )
    }

    private fun unregisterMotionSensor() {
        if (!sensorRegistered) return
        context.getSystemService(SensorManager::class.java)?.unregisterListener(motionListener)
        sensorRegistered = false
    }

    private companion object {
        const val TAG = "InamiAutoSleep"
        const val EVAL_INTERVAL_MS = 5_000L
        const val MINUTE_MS = 60_000L
        const val RESUME_COOLDOWN_MS = 30 * MINUTE_MS
        const val GRAVITY_MS2 = 9.81f
        const val MOTION_THRESHOLD_MS2 = 1.2f
        const val DUPLICATE_TRANSITION_MS = 2_000L
        const val PREFS_NAME = "automatic_sleep_timer"
        const val KEY_BEDTIME_WINDOW = "last_bedtime_window"

        val HEADPHONE_DEVICE_TYPES: Set<Int> = buildSet {
            add(AudioDeviceInfo.TYPE_WIRED_HEADPHONES)
            add(AudioDeviceInfo.TYPE_WIRED_HEADSET)
            add(AudioDeviceInfo.TYPE_USB_HEADSET)
            add(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP)
            add(AudioDeviceInfo.TYPE_BLUETOOTH_SCO)
            add(AudioDeviceInfo.TYPE_USB_DEVICE)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                add(AudioDeviceInfo.TYPE_HEARING_AID)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                add(AudioDeviceInfo.TYPE_BLE_HEADSET)
            }
        }
    }
}

internal object AutomaticSleepRules {
    const val MINUTES_PER_DAY = 24 * 60
    const val BEDTIME_WINDOW_MINUTES = 180
    const val WIND_DOWN_MINUTES = 15

    fun minutesUntilBedtime(nowMinutesOfDay: Int, bedtimeMinutes: Int): Int =
        (bedtimeMinutes - nowMinutesOfDay + MINUTES_PER_DAY) % MINUTES_PER_DAY

    fun shouldTriggerInactivity(signalStates: Collection<Boolean>): Boolean =
        signalStates.any { it }

    fun isWithinBedtimeWindow(nowMinutesOfDay: Int, bedtimeMinutes: Int): Boolean =
        ((nowMinutesOfDay - bedtimeMinutes + MINUTES_PER_DAY) % MINUTES_PER_DAY) < BEDTIME_WINDOW_MINUTES

    /**
     * Identifies which bedtime window an in-window instant belongs to, so a window triggers at
     * most once. A window that started before midnight keeps yesterday's epoch day as its key.
     */
    fun bedtimeWindowKey(localEpochDay: Long, nowMinutesOfDay: Int, bedtimeMinutes: Int): Long =
        if (nowMinutesOfDay >= bedtimeMinutes) localEpochDay else localEpochDay - 1
}
