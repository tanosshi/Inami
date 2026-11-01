package com.tanos.inami.feature.shell.headgestures

import android.os.SystemClock
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.TelemetryRepository
import com.tanos.inami.model.HeadGestureAction
import com.tanos.inami.model.HeadGesturePreset
import com.tanos.inami.model.HeadGesturePresets
import com.tanos.inami.model.HeadGestureSettings
import com.tanos.inami.model.HeadMotion
import com.tanos.inami.playback.headgesture.BudFits
import com.tanos.inami.playback.headgesture.BudFits.toStored
import com.tanos.inami.playback.headgesture.HeadGestureEngine
import com.tanos.inami.playback.headgesture.FitSource
import com.tanos.inami.playback.headgesture.ResolvedFit
import com.tanos.inami.model.StoredQuaternion
import com.tanos.inami.playback.headgesture.BluetoothAvailability
import com.tanos.inami.playback.headgesture.BudsDevice
import com.tanos.inami.playback.headgesture.BudsHeadTracker
import com.tanos.inami.playback.headgesture.HeadAngles
import com.tanos.inami.playback.headgesture.HeadFrame
import com.tanos.inami.playback.headgesture.HeadPose
import com.tanos.inami.playback.headgesture.HeadSample
import com.tanos.inami.playback.headgesture.HeadSync
import com.tanos.inami.playback.headgesture.HeadTrackerDiagnostics
import com.tanos.inami.playback.headgesture.HeadTrackerState
import com.tanos.inami.playback.headgesture.Quaternion
import com.tanos.inami.playback.headgesture.angleBetween
import com.tanos.inami.playback.headgesture.toDegrees
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** One displayed head pose; [sequence] changes on every sample so the earbuds can pulse. */
data class StagePose(val rotation: Quaternion, val sequence: Long)

sealed interface SyncUi {
    data object Inactive : SyncUi
    data class Active(val phase: HeadSync.Phase, val rejection: HeadSync.Rejection?) : SyncUi
    data object Done : SyncUi
}

enum class FixKind(val label: String) {
    REFRESH("Refresh device info"),
    RECONNECT("Reconnect to your buds"),
    RESTART("Restart head tracking"),
}

enum class FixStatus { PENDING, RUNNING, DONE, FAILED, SKIPPED }

data class FixStep(val kind: FixKind, val status: FixStatus)

data class FixRun(val steps: List<FixStep>, val finished: Boolean, val fixed: Boolean) {
    val progress: Float
        get() = steps.count { it.status != FixStatus.PENDING && it.status != FixStatus.RUNNING }.toFloat() / steps.size
}

sealed interface HeadGestureEvent {
    data object Synced : HeadGestureEvent
    data object Fixed : HeadGestureEvent
}

@HiltViewModel
class HeadGesturesViewModel @Inject constructor(
    private val tracker: BudsHeadTracker,
    private val settingsRepository: SettingsRepository,
    private val savedStateHandle: SavedStateHandle,
    private val telemetry: TelemetryRepository,
    engine: HeadGestureEngine,
) : ViewModel() {

    val settings: StateFlow<HeadGestureSettings> = settingsRepository.observeSettings()
        .map { it.headGestures }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.Eagerly, HeadGestureSettings())

    val candidates: StateFlow<List<BudsDevice>> = tracker.candidates
    val device: StateFlow<BudsDevice?> = tracker.device

    private val permission = MutableStateFlow(tracker.hasPermission())
    private val permanentlyDenied = savedStateHandle.getStateFlow(KEY_PERMANENTLY_DENIED, false)

    /** Connecting knocks the Galaxy Buds app off the buds, so it only happens when the user asks. */
    private val connectRequested = savedStateHandle.getStateFlow(KEY_CONNECT_REQUESTED, false)
    private val moving = MutableStateFlow(false)
    private val clock = flow {
        while (true) {
            emit(SystemClock.elapsedRealtime())
            delay(CLOCK_INTERVAL_MS)
        }
    }

    val compatibility: StateFlow<Compatibility> = combine(
        tracker.state,
        tracker.bluetooth,
        permission,
        permanentlyDenied,
        connectRequested,
        tracker.device,
        tracker.diagnostics,
        moving,
        clock,
    ) { values ->
        Compatibility.resolve(
            tracker = values[0] as HeadTrackerState,
            bluetooth = values[1] as BluetoothAvailability,
            permissionGranted = values[2] as Boolean,
            permanentlyDenied = values[3] as Boolean,
            connectRequested = values[4] as Boolean,
            device = values[5] as BudsDevice?,
            diagnostics = values[6] as HeadTrackerDiagnostics,
            moving = values[7] as Boolean,
            nowMs = values[8] as Long,
        )
    }.distinctUntilChanged().stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5_000),
        Compatibility.Connecting(BudsDevice("", "your buds", false, false), reconnecting = false),
    )

    private val _pose = MutableStateFlow(StagePose(Quaternion.IDENTITY, 0L))
    val pose: StateFlow<StagePose> = _pose.asStateFlow()

    /** Readout angles, at most 10 updates a second. */
    private val _angles = MutableStateFlow(HeadAngles.ZERO)
    val angles: StateFlow<HeadAngles> = _angles.asStateFlow()

    private val _hasSamples = MutableStateFlow(false)
    val hasSamples: StateFlow<Boolean> = _hasSamples.asStateFlow()

    private val _sync = MutableStateFlow<SyncUi>(SyncUi.Inactive)
    val sync: StateFlow<SyncUi> = _sync.asStateFlow()

    private val _fixRun = MutableStateFlow<FixRun?>(null)
    val fixRun: StateFlow<FixRun?> = _fixRun.asStateFlow()

    private val _events = MutableSharedFlow<HeadGestureEvent>(extraBufferCapacity = 4)
    val events: SharedFlow<HeadGestureEvent> = _events.asSharedFlow()

    /** Gestures the playback engine recognised, for the chip over the stage. */
    val fired: SharedFlow<HeadGestureEngine.Fired> = engine.fired

    private val teach = HeadTeachController(
        scope = viewModelScope,
        settings = { settings.value },
        isSynced = { BudFits.resolve(settings.value, tracker.primaryBud.value).synced },
        startSync = ::startSync,
        save = ::savePreset,
    )
    val teachUi: StateFlow<TeachUi?> = teach.ui
    val teachEvents: SharedFlow<TeachEvent> = teach.events
    private var screenStarted = false
    private var reconnectJob: Job? = null

    /** The fit in use for the bud that's streaming now, for the sync card. */
    val fitInUse: StateFlow<ResolvedFit> = combine(settings, tracker.primaryBud) { stored, side -> BudFits.resolve(stored, side) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), BudFits.resolve(HeadGestureSettings(), null))

    private var headPose: HeadPose? = null
    private var poseFit: ResolvedFit? = null
    private var lastSession = Int.MIN_VALUE
    private var cachedFit: ResolvedFit? = null
    private var cachedFitKey: List<Any?>? = null
    private var lastSample: HeadSample? = null
    private var lastMovingAtMs = 0L
    private var lastAnglesAtMs = 0L
    private var sequence = 0L
    private val headSync = HeadSync()
    private var syncTicker: Job? = null
    private var fixJob: Job? = null

    init {
        viewModelScope.launch { tracker.samples.collect(::onSample) }
        if (savedStateHandle.get<Boolean>(KEY_SYNC_ACTIVE) == true) startSync()
        viewModelScope.launch {
            teach.ui.map { it != null }.distinctUntilChanged().collectLatest { active ->
                updateTeachOwner()
                if (active) compatibility.collect { teach.setLive(it.isLive) }
            }
        }
        savedStateHandle.get<String>(KEY_TEACH_MODE)?.let { saved ->
            viewModelScope.launch {
                val stored = settingsRepository.observeSettings().first().headGestures
                val mode = TeachMode.valueOf(saved)
                val target = stored.gestures.firstOrNull { it.id == savedStateHandle.get<String>(KEY_TEACH_PRESET) }
                if (mode == TeachMode.NEW || target != null) teach.start(mode, target)
            }
        }
    }

    fun onScreenStarted() {
        screenStarted = true
        refresh()
        if (connectRequested.value) tracker.acquire(OWNER)
        updateTeachOwner()
        reconnectJob?.cancel()
        // Once the user has connected these buds, coming back to the screen reconnects by itself.
        reconnectJob = viewModelScope.launch {
            val stored = settingsRepository.observeSettings().first().headGestures
            val known = stored.budsAddress != null || tracker.owners.value.isNotEmpty()
            if (known && screenStarted && !connectRequested.value) {
                savedStateHandle[KEY_CONNECT_REQUESTED] = true
                tracker.acquire(OWNER)
            }
        }
    }

    fun connect() {
        savedStateHandle[KEY_CONNECT_REQUESTED] = true
        telemetry.record("headGestures", "connect")
        tracker.acquire(OWNER)
        val target = tracker.device.value ?: return
        viewModelScope.launch {
            settingsRepository.updateHeadGestures {
                it.copy(budsAddress = it.budsAddress ?: target.address, budsName = it.budsName ?: target.name)
            }
        }
    }

    fun setSnapCheck(enabled: Boolean) = updatePresets { it.copy(snapCheck = enabled) }

    fun setMoveTime(value: Float) = updatePresets { it.copy(moveTime = value.coerceIn(0f, 1f)) }

    fun dismissConnectionWarning() {
        viewModelScope.launch { settingsRepository.updateHeadGestures { it.copy(connectionWarningDismissed = true) } }
    }

    fun onScreenStopped() {
        screenStarted = false
        reconnectJob?.cancel()
        fixJob?.cancel()
        _fixRun.value = null
        tracker.release(OWNER)
        updateTeachOwner()
        savedStateHandle[KEY_CONNECT_REQUESTED] = false
        startNewSession()
        _hasSamples.value = false
    }

    fun refresh() {
        permission.value = tracker.hasPermission()
        if (permission.value) savedStateHandle[KEY_PERMANENTLY_DENIED] = false
        tracker.refresh()
    }

    fun onPermissionResult(granted: Boolean, canAskAgain: Boolean) {
        savedStateHandle[KEY_PERMANENTLY_DENIED] = !granted && !canAskAgain
        refresh()
    }

    fun selectDevice(device: BudsDevice) = tracker.selectDevice(device)

    fun restartTracking() {
        telemetry.record("headGestures", "restart")
        tracker.restart()
    }

    fun setSensitivity(value: Float) {
        viewModelScope.launch {
            settingsRepository.updateHeadGestures { it.copy(sensitivity = value.coerceIn(0f, 1f)) }
        }
    }

    fun rawFrameLog(): String = tracker.rawFrameLog()

    fun refreshDeviceInfo() = tracker.refreshDeviceInfo()

    fun recenter() {
        headPose?.let {
            telemetry.record("headGestures", "recenter")
            it.recenter()
            publishPose(it.relative, force = true)
        }
    }

    fun startSync() {
        telemetry.record("headGestures", "syncStart")
        headSync.reset()
        savedStateHandle[KEY_SYNC_ACTIVE] = true
        _sync.value = SyncUi.Active(headSync.phase, null)
        syncTicker?.cancel()
        syncTicker = viewModelScope.launch {
            while (isActive) {
                delay(SYNC_TICK_MS)
                headSync.tick(SystemClock.elapsedRealtime())
                publishSync()
            }
        }
    }

    fun cancelSync() {
        if (_sync.value is SyncUi.Active) telemetry.record("headGestures", "syncCancel")
        syncTicker?.cancel()
        savedStateHandle[KEY_SYNC_ACTIVE] = false
        _sync.value = SyncUi.Inactive
    }

    fun dismissSyncDone() {
        if (_sync.value == SyncUi.Done) _sync.value = SyncUi.Inactive
    }

    fun fixItForMe() {
        if (fixJob?.isActive == true) return
        fixJob = viewModelScope.launch {
            var run = FixRun(FixKind.entries.map { FixStep(it, FixStatus.PENDING) }, finished = false, fixed = false)
            _fixRun.value = run
            for (kind in FixKind.entries) {
                run = run.mark(kind, FixStatus.RUNNING)
                _fixRun.value = run
                val waitMs = when (kind) {
                    FixKind.REFRESH -> {
                        tracker.refreshDeviceInfo()
                        REFRESH_WAIT_MS
                    }
                    FixKind.RECONNECT -> {
                        tracker.restart()
                        RECONNECT_WAIT_MS
                    }
                    FixKind.RESTART -> {
                        tracker.reattach()
                        ATTACH_WAIT_MS
                    }
                }
                val fixed = withTimeoutOrNull(waitMs) { compatibility.first { it is Compatibility.Live } } != null
                if (fixed) {
                    run = run.mark(kind, FixStatus.DONE).skipPending().copy(finished = true, fixed = true)
                    _fixRun.value = run
                    _events.tryEmit(HeadGestureEvent.Fixed)
                    telemetry.record("headGestures", "fix:done:${kind.name}")
                    return@launch
                }
                run = run.mark(kind, FixStatus.FAILED)
                _fixRun.value = run
            }
            _fixRun.value = run.copy(finished = true, fixed = false)
            telemetry.record("headGestures", "fix:failed")
        }
    }

    fun dismissFixRun() {
        if (fixJob?.isActive == true) return
        _fixRun.value = null
    }

    fun startTeach(mode: TeachMode, preset: HeadGesturePreset?) {
        telemetry.record("headGestures", "teach:${mode.name}")
        savedStateHandle[KEY_TEACH_MODE] = mode.name
        savedStateHandle[KEY_TEACH_PRESET] = preset?.id
        teach.start(mode, preset)
    }

    fun closeTeach() {
        if (teach.ui.value?.step == TeachStep.SYNC) cancelSync()
        savedStateHandle[KEY_TEACH_MODE] = null
        savedStateHandle[KEY_TEACH_PRESET] = null
        teach.close()
    }

    fun pickMotion(motion: HeadMotion, repetitions: Int) = teach.pick(motion, repetitions)
    fun confirmPick() = teach.confirmPick()
    fun redoTake(index: Int) = teach.redoTake(index)
    fun recordAgain() = teach.recordAgain()
    fun retest() = teach.retest()
    fun continueAfterTest() = teach.continueAfterTest()
    fun chooseTeachAction(action: HeadGestureAction) = teach.chooseAction(action)
    fun saveNewGesture() = teach.saveNew()

    fun setGesturesEnabled(enabled: Boolean) {
        telemetry.record("headGestures", if (enabled) "enable" else "disable")
        val target = tracker.device.value
        viewModelScope.launch {
            settingsRepository.updateHeadGestures {
                it.copy(
                    enabled = enabled,
                    budsAddress = it.budsAddress ?: target?.address,
                    budsName = it.budsName ?: target?.name,
                )
            }
        }
    }

    fun setVibrateOnGesture(enabled: Boolean) = updatePresets { it.copy(vibrateOnGesture = enabled) }

    fun setPresetEnabled(id: String, enabled: Boolean) = updatePresets { settings ->
        settings.copy(gestures = settings.gestures.map { if (it.id == id) it.copy(enabled = enabled) else it })
    }

    fun setPresetAction(id: String, action: HeadGestureAction) {
        telemetry.record("headGestures", "action:${action.name}")
        updatePresets { settings ->
            settings.copy(gestures = settings.gestures.map { if (it.id == id) it.copy(action = action) else it })
        }
    }

    fun deletePreset(id: String) {
        telemetry.record("headGestures", "delete")
        updatePresets { settings -> settings.copy(gestures = settings.gestures.filterNot { it.id == id }) }
    }

    /** Brings back any missing built-in preset without touching the user's own gestures. */
    fun restoreDefaults() = updatePresets { settings ->
        val missing = HeadGesturePresets.DEFAULTS.filter { default ->
            settings.gestures.none { it.id == default.id || (it.motion == default.motion && it.repetitions == default.repetitions) }
        }
        settings.copy(gestures = settings.gestures + missing)
    }

    private fun savePreset(preset: HeadGesturePreset) = updatePresets { settings ->
        val replaced = settings.gestures.any { it.id == preset.id }
        settings.copy(
            gestures = if (replaced) settings.gestures.map { if (it.id == preset.id) preset else it } else settings.gestures + preset,
        )
    }

    private fun updatePresets(transform: (HeadGestureSettings) -> HeadGestureSettings) {
        viewModelScope.launch { settingsRepository.updateHeadGestures(transform) }
    }

    private fun updateTeachOwner() {
        if (screenStarted && teach.ui.value != null) tracker.acquire(HeadGestureEngine.TEACH_OWNER, stream = true)
        else tracker.release(HeadGestureEngine.TEACH_OWNER)
    }

    private fun onSample(sample: HeadSample) {
        // The buds pick a new heading reference on every attach, so a gap means a fresh session.
        lastSample?.let { if (sample.timeMs - it.timeMs > SESSION_GAP_MS) startNewSession() }
        val previous = lastSample
        lastSample = sample
        if (previous != null) {
            val dt = (sample.timeMs - previous.timeMs).coerceAtLeast(1L)
            val speed = angleBetween(previous.orientation, sample.orientation).toDegrees() / (dt / 1000.0)
            if (speed > MOVING_SPEED_DEGREES) lastMovingAtMs = sample.timeMs
        }
        moving.value = sample.timeMs - lastMovingAtMs < MOVING_WINDOW_MS
        _hasSamples.value = true

        if (sample.session != lastSession) {
            lastSession = sample.session
            headPose = null
        }
        val fit = fitFor(sample)
        val pose = headPose?.takeIf { fit == poseFit } ?: createPose(sample, fit)
        publishPose(pose.update(sample.timeMs, sample.orientation), force = false)

        if (_sync.value is SyncUi.Active) {
            headSync.onSample(sample.timeMs, sample.orientation)
            publishSync()
        }
        if (teach.ui.value != null) {
            teach.onSample(sample.timeMs, HeadFrame.headOrientation(sample.orientation, fit.budToHead))
        }
    }

    private fun startNewSession() {
        headPose = null
        lastSample = null
        if (_sync.value is SyncUi.Active) {
            headSync.reset()
            publishSync()
        }
    }

    /** Resolved once per bud, session and stored fit, so a gravity-matched choice never flips mid-session. */
    private fun fitFor(sample: HeadSample): ResolvedFit {
        val stored = settings.value
        val key = listOf(stored.fits, stored.budToHead, sample.side, sample.session)
        val cached = cachedFit
        if (cached != null && key == cachedFitKey) return cached
        cachedFitKey = key
        return BudFits.resolve(stored, sample.side, BudFits.gravityInBud(sample.orientation)).also { cachedFit = it }
    }

    private fun createPose(sample: HeadSample, fit: ResolvedFit): HeadPose {
        val budToHead = fit.budToHead
        val pose = HeadPose(budToHead, HeadFrame.heading(HeadFrame.headOrientation(sample.orientation, budToHead)))
        headPose = pose
        poseFit = fit
        return pose
    }

    private fun publishPose(rotation: Quaternion, force: Boolean) {
        sequence++
        _pose.value = StagePose(rotation, sequence)
        val now = SystemClock.elapsedRealtime()
        if (force || now - lastAnglesAtMs >= ANGLES_INTERVAL_MS) {
            lastAnglesAtMs = now
            _angles.value = HeadFrame.decompose(rotation)
        }
    }

    private fun publishSync() {
        when (val phase = headSync.phase) {
            is HeadSync.Phase.Done -> completeSync(phase)
            else -> _sync.update { if (it is SyncUi.Active) SyncUi.Active(phase, headSync.rejection) else it }
        }
    }

    private fun completeSync(done: HeadSync.Phase.Done) {
        if (_sync.value !is SyncUi.Active) return
        syncTicker?.cancel()
        savedStateHandle[KEY_SYNC_ACTIVE] = false
        val target = tracker.device.value
        val side = lastSample?.side ?: tracker.primaryBud.value
        headPose = HeadPose(done.budToHead, done.headingRadians)
        poseFit = ResolvedFit(done.budToHead, FitSource.SYNCED, side)
        _sync.value = SyncUi.Done
        _events.tryEmit(HeadGestureEvent.Synced)
        telemetry.record("headGestures", "syncDone")
        viewModelScope.launch {
            settingsRepository.updateHeadGestures {
                BudFits.store(it, side, done.budToHead).copy(
                    syncedAtMs = System.currentTimeMillis(),
                    budsAddress = target?.address ?: it.budsAddress,
                    budsName = target?.name ?: it.budsName,
                )
            }
            // Recording must see the new fit, so it starts only once the sync is stored.
            val stored = done.budToHead.toStored()
            settings.first { it.budToHead == stored }
            if (teach.ui.value != null) {
                _sync.value = SyncUi.Inactive
                teach.onSynced()
            }
        }
    }

    override fun onCleared() {
        tracker.release(OWNER)
        tracker.release(HeadGestureEngine.TEACH_OWNER)
    }

    private fun FixRun.mark(kind: FixKind, status: FixStatus) =
        copy(steps = steps.map { if (it.kind == kind) it.copy(status = status) else it })

    private fun FixRun.skipPending() =
        copy(steps = steps.map { if (it.status == FixStatus.PENDING) it.copy(status = FixStatus.SKIPPED) else it })

    private companion object {
        const val OWNER = "head-gestures-screen"
        const val KEY_PERMANENTLY_DENIED = "permanentlyDenied"
        const val KEY_SYNC_ACTIVE = "syncActive"
        const val KEY_CONNECT_REQUESTED = "connectRequested"
        const val KEY_TEACH_MODE = "teachMode"
        const val KEY_TEACH_PRESET = "teachPreset"
        const val CLOCK_INTERVAL_MS = 500L
        const val SYNC_TICK_MS = 100L
        const val ANGLES_INTERVAL_MS = 100L
        const val MOVING_SPEED_DEGREES = 20.0
        const val MOVING_WINDOW_MS = 1_000L

        const val SESSION_GAP_MS = 3_000L
        const val REFRESH_WAIT_MS = 8_000L
        const val RECONNECT_WAIT_MS = 12_000L
        const val ATTACH_WAIT_MS = 7_000L
    }
}
