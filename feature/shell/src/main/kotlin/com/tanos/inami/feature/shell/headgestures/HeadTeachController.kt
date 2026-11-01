package com.tanos.inami.feature.shell.headgestures

import android.os.SystemClock
import com.tanos.inami.model.HeadGestureAction
import com.tanos.inami.model.HeadGesturePreset
import com.tanos.inami.model.HeadGestureSettings
import com.tanos.inami.model.HeadMotion
import com.tanos.inami.playback.headgesture.HeadGestureCoach
import com.tanos.inami.playback.headgesture.HeadGestureCoach.axisVec
import com.tanos.inami.playback.headgesture.HeadGestureDetector
import com.tanos.inami.playback.headgesture.HeadGestureTiming
import com.tanos.inami.playback.headgesture.Quaternion
import com.tanos.inami.playback.headgesture.TakeAnalysis
import com.tanos.inami.playback.headgesture.TakeRecorder
import com.tanos.inami.playback.headgesture.TakeVerdict
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

enum class TeachMode { NEW, MORE_SCANS, TRY }

enum class TeachStep { PICK, SYNC, RECORD, TEST, ACTION, DONE }

enum class TestOutcome { HIT, WRONG, MISS }

/** One test round; [wrongName] names the gesture that fired instead. */
data class TestRound(val outcome: TestOutcome?, val wrongName: String? = null)

sealed interface RecorderUi {
    data class Settling(val progress: Float) : RecorderUi
    data class Capturing(val degrees: Double, val bumps: Int) : RecorderUi
    data class Judged(val analysis: TakeAnalysis) : RecorderUi
}

data class TeachUi(
    val mode: TeachMode,
    val step: TeachStep,
    val motion: HeadMotion,
    val repetitions: Int,
    /** The preset being refined or tried; for a new gesture, the one it will replace, if any. */
    val target: HeadGesturePreset?,
    val takesNeeded: Int,
    val kept: List<TakeAnalysis> = emptyList(),
    val recorder: RecorderUi = RecorderUi.Settling(0f),
    val draft: HeadGesturePreset? = null,
    val rounds: List<TestRound> = emptyList(),
    val roundActive: Boolean = false,
    val action: HeadGestureAction = HeadGestureAction.NONE,
    /** Head tracking dropped; recording and testing wait until it's back. */
    val paused: Boolean = false,
) {
    val testPassed: Boolean
        get() = rounds.count { it.outcome == TestOutcome.HIT } >= PASS_HITS && rounds.none { it.outcome == TestOutcome.WRONG }

    val testFinished: Boolean get() = rounds.size == TEST_ROUNDS && rounds.all { it.outcome != null } && !roundActive

    val progress: Float
        get() {
            val tested = rounds.count { it.outcome != null }.toFloat() / TEST_ROUNDS
            return when (step) {
                TeachStep.PICK -> 0.05f
                TeachStep.SYNC -> 0.12f
                TeachStep.RECORD -> 0.15f + 0.45f * kept.size / takesNeeded.coerceAtLeast(1)
                TeachStep.TEST -> if (mode == TeachMode.TRY) 0.1f + 0.85f * tested else 0.6f + 0.3f * tested
                TeachStep.ACTION -> 0.94f
                TeachStep.DONE -> 1f
            }
        }

    companion object {
        const val TEST_ROUNDS = 3
        const val PASS_HITS = 2
    }
}

sealed interface TeachEvent {
    data object Go : TeachEvent
    data object Bump : TeachEvent
    data object TakeKept : TeachEvent
    data object TakeRejected : TeachEvent
    data object Hit : TeachEvent
    data object Wrong : TeachEvent
    data object Miss : TeachEvent
    data object Saved : TeachEvent
}

/**
 * The guided flow behind a gesture card: pick a move, sync if needed, record clean takes, test it with
 * the real detector against every other gesture, then pick what it does. Everything here runs on the
 * ViewModel's scope; samples arrive already in the head frame.
 */
internal class HeadTeachController(
    private val scope: CoroutineScope,
    private val settings: () -> HeadGestureSettings,
    private val isSynced: () -> Boolean,
    private val startSync: () -> Unit,
    private val save: (HeadGesturePreset) -> Unit,
) {
    private val mutableUi = MutableStateFlow<TeachUi?>(null)
    val ui: StateFlow<TeachUi?> = mutableUi.asStateFlow()

    private val mutableEvents = MutableSharedFlow<TeachEvent>(extraBufferCapacity = 8)
    val events: SharedFlow<TeachEvent> = mutableEvents.asSharedFlow()

    private val recorder = TakeRecorder()
    private var detector: HeadGestureDetector? = null
    private var presetsById: Map<String, HeadGesturePreset> = emptyMap()
    private var ticker: Job? = null
    private var roundJob: Job? = null
    private var judgeJob: Job? = null
    private var lastBumps = 0

    fun start(mode: TeachMode, target: HeadGesturePreset?) {
        cancelJobs()
        val taken = settings().gestures.map { it.motion to it.repetitions }.toSet()
        val fresh = HeadMotion.entries.firstOrNull { (it to 2) !in taken }?.let { it to 2 } ?: (HeadMotion.NOD to 1)
        val motion = target?.motion ?: fresh.first
        val repetitions = target?.repetitions ?: fresh.second
        val takes = if (mode == TeachMode.NEW) NEW_TAKES else MORE_TAKES
        mutableUi.value = TeachUi(
            mode = mode,
            step = TeachStep.PICK,
            motion = motion,
            repetitions = repetitions,
            target = target,
            takesNeeded = takes,
            action = target?.action ?: HeadGestureAction.PLAY_PAUSE,
        )
        when (mode) {
            TeachMode.NEW -> Unit
            TeachMode.MORE_SCANS -> afterPick()
            TeachMode.TRY -> beginTest(target ?: return)
        }
    }

    fun close() {
        cancelJobs()
        mutableUi.value = null
    }

    fun pick(motion: HeadMotion, repetitions: Int) {
        mutableUi.update {
            it?.takeIf { ui -> ui.step == TeachStep.PICK }?.copy(
                motion = motion,
                repetitions = repetitions.coerceIn(1, 3),
                target = settings().gestures.firstOrNull { p -> p.motion == motion && p.repetitions == repetitions },
            ) ?: it
        }
    }

    fun confirmPick() {
        if (mutableUi.value?.step == TeachStep.PICK) afterPick()
    }

    fun onSynced() {
        if (mutableUi.value?.step == TeachStep.SYNC) beginRecord()
    }

    fun setLive(live: Boolean) {
        val ui = mutableUi.value ?: return
        if (ui.paused == !live) return
        mutableUi.value = ui.copy(paused = !live)
        if (!live) {
            recorder.reset(timeScale())
            detector?.reset()
            roundJob?.cancel()
            mutableUi.update { current ->
                current?.copy(
                    roundActive = false,
                    rounds = current.rounds.filter { it.outcome != null },
                    recorder = if (current.step == TeachStep.RECORD) RecorderUi.Settling(0f) else current.recorder,
                )
            }
        } else if (ui.step == TeachStep.TEST && !ui.testFinished) {
            nextRound()
        }
    }

    fun onSample(timeMs: Long, head: Quaternion) {
        val ui = mutableUi.value ?: return
        if (ui.paused) return
        when (ui.step) {
            TeachStep.RECORD -> if (judgeJob?.isActive != true) {
                recorder.onSample(timeMs, head)
                publishRecorder()
            }
            TeachStep.TEST -> detector?.onSample(timeMs, head)?.let(::onDetected)
            else -> Unit
        }
    }

    fun redoTake(index: Int) {
        val ui = mutableUi.value ?: return
        if (ui.step != TeachStep.RECORD || index !in ui.kept.indices) return
        mutableUi.value = ui.copy(kept = ui.kept.filterIndexed { i, _ -> i != index })
    }

    /** From a failed test: record the takes again. */
    fun recordAgain() {
        val ui = mutableUi.value ?: return
        mutableUi.value = ui.copy(kept = emptyList(), rounds = emptyList(), draft = null)
        if (ui.mode == TeachMode.TRY) {
            mutableUi.value = mutableUi.value?.copy(mode = TeachMode.MORE_SCANS, takesNeeded = MORE_TAKES)
        }
        afterPick()
    }

    fun retest() {
        val ui = mutableUi.value ?: return
        if (ui.step != TeachStep.TEST) return
        val preset = ui.draft ?: ui.target ?: return
        beginTest(preset)
    }

    /** After the test: a new gesture moves on to its action; refined ones are saved here. */
    fun continueAfterTest() {
        val ui = mutableUi.value ?: return
        if (ui.step != TeachStep.TEST) return
        cancelJobs()
        when (ui.mode) {
            TeachMode.NEW -> mutableUi.value = ui.copy(step = TeachStep.ACTION)
            TeachMode.MORE_SCANS -> {
                ui.draft?.let(save)
                mutableEvents.tryEmit(TeachEvent.Saved)
                mutableUi.value = ui.copy(step = TeachStep.DONE)
            }
            TeachMode.TRY -> mutableUi.value = ui.copy(step = TeachStep.DONE)
        }
    }

    fun chooseAction(action: HeadGestureAction) {
        mutableUi.update { it?.copy(action = action) }
    }

    fun saveNew() {
        val ui = mutableUi.value ?: return
        val draft = ui.draft ?: return
        if (ui.step != TeachStep.ACTION) return
        save(draft.copy(action = ui.action, enabled = true))
        mutableEvents.tryEmit(TeachEvent.Saved)
        mutableUi.value = ui.copy(step = TeachStep.DONE, draft = draft.copy(action = ui.action))
    }

    private fun afterPick() {
        if (isSynced()) {
            beginRecord()
        } else {
            mutableUi.update { it?.copy(step = TeachStep.SYNC) }
            startSync()
        }
    }

    private fun beginRecord() {
        cancelJobs()
        recorder.reset(timeScale())
        lastBumps = 0
        mutableUi.update { it?.copy(step = TeachStep.RECORD, recorder = RecorderUi.Settling(0f), rounds = emptyList()) }
        ticker = scope.launch {
            while (isActive) {
                delay(TICK_MS)
                if (mutableUi.value?.paused == true || judgeJob?.isActive == true) continue
                recorder.tick(SystemClock.elapsedRealtime())
                publishRecorder()
            }
        }
    }

    private fun publishRecorder() {
        val ui = mutableUi.value ?: return
        when (val phase = recorder.phase) {
            is TakeRecorder.Phase.Settling -> mutableUi.value = ui.copy(recorder = RecorderUi.Settling(phase.progress))
            is TakeRecorder.Phase.Capturing -> {
                if (ui.recorder is RecorderUi.Settling) {
                    lastBumps = 0
                    mutableEvents.tryEmit(TeachEvent.Go)
                }
                if (phase.bumps > lastBumps) {
                    lastBumps = phase.bumps
                    mutableEvents.tryEmit(TeachEvent.Bump)
                }
                mutableUi.value = ui.copy(recorder = RecorderUi.Capturing(phase.degrees, phase.bumps))
            }
            is TakeRecorder.Phase.Finished -> judge(ui, phase)
        }
    }

    private fun judge(ui: TeachUi, finished: TakeRecorder.Phase.Finished) {
        val reference = HeadGestureCoach.meanOf(ui.kept)
            ?: ui.target?.takeIf { ui.mode != TeachMode.NEW && it.scans > 0 }?.axisVec()
        val analysis = HeadGestureCoach.analyze(finished.take, ui.motion, ui.repetitions, reference, timeScale())
        val good = analysis.verdict == TakeVerdict.GOOD
        val kept = if (good) ui.kept + analysis else ui.kept
        mutableUi.value = ui.copy(recorder = RecorderUi.Judged(analysis), kept = kept)
        mutableEvents.tryEmit(if (good) TeachEvent.TakeKept else TeachEvent.TakeRejected)
        recorder.reset(timeScale())
        judgeJob = scope.launch {
            delay(if (good) VERDICT_GOOD_MS else VERDICT_RETRY_MS)
            val current = mutableUi.value ?: return@launch
            if (current.kept.size >= current.takesNeeded) {
                val base = current.target?.takeIf { it.motion == current.motion && it.repetitions == current.repetitions }
                    ?: HeadGesturePreset(UUID.randomUUID().toString(), current.motion, current.repetitions)
                val existing = base.takeIf { current.mode == TeachMode.MORE_SCANS }
                val draft = HeadGestureCoach.buildPreset(base, current.kept, existing)
                mutableUi.value = current.copy(draft = draft)
                beginTest(draft)
            } else {
                mutableUi.value = current.copy(recorder = RecorderUi.Settling(0f))
            }
        }
    }

    private fun beginTest(preset: HeadGesturePreset) {
        cancelJobs()
        val current = settings()
        val others = current.gestures.filter {
            it.enabled && it.id != preset.id && !(it.motion == preset.motion && it.repetitions == preset.repetitions)
        }
        val all = others + preset
        presetsById = all.associateBy { it.id }
        detector = HeadGestureDetector(
            all.map { HeadGestureDetector.template(it, current.sensitivity) },
            HeadGestureTiming.params(current),
        )
        mutableUi.update { it?.copy(step = TeachStep.TEST, rounds = emptyList(), roundActive = false) }
        ticker = scope.launch {
            while (isActive) {
                delay(TICK_MS)
                if (mutableUi.value?.paused == true) continue
                detector?.tick(SystemClock.elapsedRealtime())?.let(::onDetected)
            }
        }
        if (mutableUi.value?.paused != true) nextRound()
    }

    private fun nextRound() {
        roundJob?.cancel()
        roundJob = scope.launch {
            delay(ROUND_GAP_MS)
            detector?.reset()
            mutableUi.update { it?.copy(rounds = it.rounds + TestRound(null), roundActive = true) }
            delay(ROUND_TIMEOUT_MS)
            finishRound(TestRound(TestOutcome.MISS))
        }
    }

    private fun onDetected(id: String) {
        val ui = mutableUi.value ?: return
        if (ui.step != TeachStep.TEST || !ui.roundActive) return
        val targetId = ui.draft?.id ?: ui.target?.id
        val round = if (id == targetId) TestRound(TestOutcome.HIT) else TestRound(TestOutcome.WRONG, presetsById[id]?.name)
        roundJob?.cancel()
        finishRound(round)
    }

    private fun finishRound(result: TestRound) {
        val ui = mutableUi.value ?: return
        if (!ui.roundActive) return
        val rounds = ui.rounds.dropLast(1) + result
        mutableUi.value = ui.copy(rounds = rounds, roundActive = false)
        mutableEvents.tryEmit(
            when (result.outcome) {
                TestOutcome.HIT -> TeachEvent.Hit
                TestOutcome.WRONG -> TeachEvent.Wrong
                else -> TeachEvent.Miss
            },
        )
        if (rounds.size < TeachUi.TEST_ROUNDS) nextRound() else ticker?.cancel()
    }

    private fun timeScale(): Double = HeadGestureTiming.scale(settings().moveTime)

    private fun cancelJobs() {
        ticker?.cancel()
        roundJob?.cancel()
        judgeJob?.cancel()
        ticker = null
        roundJob = null
        judgeJob = null
    }

    private companion object {
        const val NEW_TAKES = 3
        const val MORE_TAKES = 2
        const val TICK_MS = 60L
        const val VERDICT_GOOD_MS = 1_100L
        const val VERDICT_RETRY_MS = 1_800L
        const val ROUND_GAP_MS = 1_600L
        const val ROUND_TIMEOUT_MS = 6_000L
    }
}
