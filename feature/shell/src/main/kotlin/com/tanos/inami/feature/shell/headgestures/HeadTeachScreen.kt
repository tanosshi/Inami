package com.tanos.inami.feature.shell.headgestures

import androidx.compose.ui.res.stringResource
import com.tanos.inami.designsystem.component.InamiTooltip
import com.tanos.inami.designsystem.component.predictiveBack
import com.tanos.inami.designsystem.component.rememberPredictiveBack
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PriorityHigh
import androidx.compose.material.icons.filled.QuestionMark
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.feature.shell.R
import com.tanos.inami.model.HeadGestureAction
import com.tanos.inami.model.HeadMotion
import com.tanos.inami.playback.headgesture.HeadAngles
import com.tanos.inami.playback.headgesture.HeadSync
import com.tanos.inami.playback.headgesture.TakeVerdict
import kotlinx.coroutines.flow.StateFlow
import kotlin.math.roundToInt

internal class TeachActions(
    val close: () -> Unit,
    val pick: (HeadMotion, Int) -> Unit,
    val confirmPick: () -> Unit,
    val redoTake: (Int) -> Unit,
    val recordAgain: () -> Unit,
    val retest: () -> Unit,
    val continueAfterTest: () -> Unit,
    val chooseAction: (HeadGestureAction) -> Unit,
    val save: () -> Unit,
    val recenter: () -> Unit,
)

/**
 * Full-screen flow to record, refine or try a gesture, reusing the live Stage at full size. The wavy
 * bar on top tracks overall progress and swells while a take is being captured.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun HeadTeachScreen(
    ui: TeachUi,
    sync: SyncUi,
    pose: StateFlow<StagePose>,
    angles: StateFlow<HeadAngles>,
    triggerDegrees: () -> Float,
    actions: TeachActions,
    modifier: Modifier = Modifier,
) {
    val motion = InamiMotion.current
    val colors = MaterialTheme.colorScheme
    val backPreview = rememberPredictiveBack(onBack = actions.close)
    val capturing = ui.step == TeachStep.RECORD && ui.recorder is RecorderUi.Capturing
    val progress by animateFloatAsState(ui.progress, motion.slowSpatial(), label = "teachProgress")
    val amplitude by animateFloatAsState(if (capturing) 1f else 0f, motion.effects(), label = "teachWave")
    val syncPhase = (sync as? SyncUi.Active)?.phase
    val mood = when {
        ui.paused -> StageMood.ERROR
        ui.step == TeachStep.SYNC -> StageMood.NEEDS_SYNC
        ui.step == TeachStep.DONE || (ui.recorder as? RecorderUi.Judged)?.analysis?.verdict == TakeVerdict.GOOD -> StageMood.READY
        else -> StageMood.LIVE
    }
    val demo = when (ui.step) {
        TeachStep.PICK, TeachStep.DONE -> ui.motion.demo(ui.repetitions)
        TeachStep.SYNC -> StageDemo.NOD.takeIf {
            syncPhase is HeadSync.Phase.Settling || (syncPhase as? HeadSync.Phase.WaitingForNod)?.let { p -> p.degrees < 4f } == true
        }
        else -> null
    }
    Surface(modifier.fillMaxSize().predictiveBack(backPreview), color = colors.surface) {
        Column(Modifier.fillMaxSize().safeDrawingPadding()) {
            Row(
                Modifier.fillMaxWidth().padding(start = 4.dp, end = 20.dp, top = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                InamiTooltip(stringResource(R.string.shell_close)) {
                    IconButton(onClick = actions.close, shapes = IconButtonDefaults.shapes()) {
                        Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.shell_close))
                    }
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        when (ui.mode) {
                            TeachMode.NEW -> stringResource(R.string.head_new_gesture)
                            TeachMode.MORE_SCANS -> stringResource(R.string.head_more_scans, ui.target?.name ?: ui.motion.label)
                            TeachMode.TRY -> stringResource(R.string.head_try, ui.target?.name ?: ui.motion.label)
                        },
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    LinearWavyProgressIndicator(
                        progress = { progress },
                        amplitude = { amplitude },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
            Box(Modifier.fillMaxWidth().weight(1f).padding(horizontal = 16.dp, vertical = 8.dp)) {
                HeadStage(
                    pose = pose,
                    angles = angles,
                    mood = mood,
                    demo = demo,
                    triggerDegrees = triggerDegrees,
                    onRecenter = actions.recenter,
                    readouts = ui.step == TeachStep.RECORD || ui.step == TeachStep.TEST,
                    modifier = Modifier.fillMaxSize(),
                )
                StageOverlay(ui, Modifier.align(Alignment.TopCenter).padding(top = 12.dp))
                val settling = (ui.recorder as? RecorderUi.Settling)?.progress
                androidx.compose.animation.AnimatedVisibility(
                    visible = ui.step == TeachStep.RECORD && settling != null && !ui.paused,
                    enter = fadeIn(motion.effects()) + scaleIn(motion.spatial(), initialScale = 0.8f),
                    exit = fadeOut(motion.fastEffects()),
                    modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 12.dp),
                ) {
                    val still by animateFloatAsState(settling ?: 1f, motion.fastSpatial(), label = "stillness")
                    Row(
                        Modifier
                            .background(colors.surfaceContainerHighest, RoundedCornerShape(50))
                            .padding(start = 8.dp, end = 16.dp, top = 8.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        CircularWavyProgressIndicator(progress = { still }, modifier = Modifier.size(36.dp))
                        Text(stringResource(R.string.head_freeze_for_a_sec), style = MaterialTheme.typography.titleSmall)
                    }
                }
            }
            AnimatedContent(
                targetState = ui.step,
                transitionSpec = {
                    (fadeIn(motion.effects()) + slideInVertically(motion.spatial()) { it / 6 }) togetherWith
                        (fadeOut(motion.fastEffects()) + slideOutVertically(motion.fastSpatial()) { -it / 8 })
                },
                label = "teachStep",
                modifier = Modifier.fillMaxWidth(),
            ) { step ->
                Column(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(max = 460.dp)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 24.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    if (ui.paused && step != TeachStep.PICK && step != TeachStep.DONE && step != TeachStep.ACTION) {
                        PausedBanner()
                    }
                    when (step) {
                        TeachStep.PICK -> PickStep(ui, actions)
                        TeachStep.SYNC -> SyncStep(sync)
                        TeachStep.RECORD -> RecordStep(ui, actions)
                        TeachStep.TEST -> TestStep(ui, actions)
                        TeachStep.ACTION -> ActionStep(ui, actions)
                        TeachStep.DONE -> DoneStep(ui, actions)
                    }
                }
            }
        }
    }
}

@Composable
private fun CoachLine(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.headlineMediumEmphasized,
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
    )
}

@Composable
private fun PausedBanner() {
    val colors = MaterialTheme.colorScheme
    Surface(shape = MaterialTheme.shapes.extraLarge, color = colors.errorContainer) {
        Row(
            Modifier.fillMaxWidth().padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            ContainedLoadingIndicator(
                modifier = Modifier.size(40.dp),
                containerColor = colors.error,
                indicatorColor = colors.onError,
            )
            Text(
                stringResource(R.string.head_lost_your_buds_put_them_back_in),
                style = MaterialTheme.typography.bodyLarge,
                color = colors.onErrorContainer,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun PickStep(ui: TeachUi, actions: TeachActions) {
    val haptic = LocalHapticController.current
    CoachLine(stringResource(R.string.head_pick_a_move))
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.selectableGroup(),
    ) {
        HeadMotion.entries.forEach { motion ->
            ToggleButton(
                checked = motion == ui.motion,
                onCheckedChange = {
                    if (motion != ui.motion) {
                        haptic.quickClick()
                        actions.pick(motion, ui.repetitions)
                    }
                },
                shapes = ToggleButtonDefaults.shapesFor(ToggleButtonDefaults.MinHeight),
                modifier = Modifier.semantics { role = Role.RadioButton },
            ) {
                Icon(motion.icon, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                Text(motion.label, modifier = Modifier.padding(start = 8.dp))
            }
        }
    }
    Row(
        Modifier.fillMaxWidth().selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
    ) {
        listOf(1 to "Once", 2 to "Twice", 3 to "3 times").forEachIndexed { index, (count, label) ->
            ToggleButton(
                checked = count == ui.repetitions,
                onCheckedChange = {
                    if (count != ui.repetitions) {
                        haptic.quickClick()
                        actions.pick(ui.motion, count)
                    }
                },
                shapes = when (index) {
                    0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                    2 -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                    else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                },
                modifier = Modifier.weight(1f).heightIn(min = 48.dp).semantics { role = Role.RadioButton },
            ) { Text(label) }
        }
    }
    Text(
        ui.motion.instruction(ui.repetitions) +
            (ui.target?.let { stringResource(R.string.head_this_replaces_your_current, it.name.lowercase()) } ?: ""),
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Button(
        onClick = {
            haptic.quickClick()
            actions.confirmPick()
        },
        enabled = !ui.paused,
        shapes = ButtonDefaults.shapes(),
        modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
    ) { Text(stringResource(R.string.head_start_recording), style = MaterialTheme.typography.titleMedium) }
}

@Composable
private fun SyncStep(sync: SyncUi) {
    val active = sync as? SyncUi.Active
    val settling = active?.phase is HeadSync.Phase.Settling
    CoachLine(if (settling || active == null) stringResource(R.string.head_first_look_straight_ahead) else stringResource(R.string.head_now_nod_once))
    Text(
        when (active?.rejection) {
            HeadSync.Rejection.NOT_A_NOD -> stringResource(R.string.head_that_looked_like_a_turn_nod_your)
            HeadSync.Rejection.HELD_TOO_LONG -> stringResource(R.string.head_little_quicker_down_and_straight_back_up)
            HeadSync.Rejection.TOO_SMALL -> stringResource(R.string.head_a_bit_shy_go_a_little_further)
            null -> stringResource(R.string.head_one_quick_sync_teaches_me_which_way)
        },
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun RecordStep(ui: TeachUi, actions: TeachActions) {
    TakeDots(ui, actions)
    val recorder = ui.recorder
    CoachLine(
        when (recorder) {
            is RecorderUi.Settling -> if (ui.kept.isEmpty()) stringResource(R.string.head_freeze_for_a_sec) else stringResource(R.string.head_again_freeze_for_a_sec)
            is RecorderUi.Capturing -> when (recorder.bumps) {
                0 -> stringResource(R.string.head_go)
                1 -> if (ui.repetitions == 1) stringResource(R.string.head_one) else stringResource(R.string.head_one_2)
                2 -> if (ui.repetitions == 2) stringResource(R.string.head_two) else stringResource(R.string.head_two_2)
                else -> stringResource(R.string.head_three)
            }
            is RecorderUi.Judged -> verdictLine(recorder.analysis.verdict, recorder.analysis.peakDegrees, recorder.analysis.bumps, ui)
        },
    )
    Text(
        when (recorder) {
            is RecorderUi.Capturing -> "${ui.motion.instruction(ui.repetitions)}  ${recorder.degrees.roundToInt()}°"
            is RecorderUi.Judged -> if (recorder.analysis.verdict == TakeVerdict.GOOD) {
                stringResource(R.string.head_take_kept_to_go, ui.takesNeeded - ui.kept.size).takeIf { ui.kept.size < ui.takesNeeded } ?: stringResource(R.string.head_thats_all_of_them)
            } else {
                stringResource(R.string.head_no_worries_the_next_take_starts_by)
            }
            else -> ui.motion.instruction(ui.repetitions)
        },
        style = MaterialTheme.typography.bodyLarge.merge(TextStyle(fontFeatureSettings = "tnum")),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

private fun verdictLine(verdict: TakeVerdict, peak: Double, bumps: Int, ui: TeachUi): String = when (verdict) {
    TakeVerdict.GOOD -> when (ui.repetitions) {
        1 -> "Clean move, ${peak.roundToInt()}°. Nice."
        2 -> "Clean double, ${peak.roundToInt()}°. Nice."
        else -> "Clean triple, ${peak.roundToInt()}°. Nice."
    }
    TakeVerdict.HICCUP -> "Connection hiccup. One more time."
    TakeVerdict.NO_MOVE -> "Didn't catch a move. Go once the ring fills."
    TakeVerdict.TOO_SMALL -> "A bit shy, go a little further."
    TakeVerdict.WRONG_COUNT -> when (ui.repetitions) {
        1 -> "I counted $bumps. Just one this time."
        2 -> "I counted $bumps. Just two, like a knock-knock."
        else -> "I counted $bumps. Three quick ones."
    }
    TakeVerdict.TOO_SLOW -> "Little quicker, or give yourself more Move time under Sensitivity."
    TakeVerdict.WRONG_DIRECTION -> "That went another way. ${ui.motion.label}, please."
    TakeVerdict.WANDERED -> "That one wandered. Aim the same way as before."
}

/** Outlined circles that morph into filled cookies as takes are kept; tap a kept one to redo it. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun TakeDots(ui: TeachUi, actions: TeachActions) {
    val haptic = LocalHapticController.current
    val motion = InamiMotion.current
    val colors = MaterialTheme.colorScheme
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        repeat(ui.takesNeeded) { index ->
            val kept = index < ui.kept.size
            val scale by animateFloatAsState(
                if (kept) 1f else 0.82f,
                motion.tuned(dampingRatio = 0.45f, stiffness = 500f),
                label = "takeDot",
            )
            val fill by animateColorAsState(if (kept) colors.tertiary else colors.surface, motion.effects(), label = "takeDotFill")
            val shape = (if (kept) MaterialShapes.Cookie4Sided else MaterialShapes.Circle).toShape()
            Box(
                Modifier
                    .size(32.dp)
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                    }
                    .background(fill, shape)
                    .border(2.dp, if (kept) colors.tertiary else colors.outline, shape)
                    .clickable(enabled = kept, onClickLabel = stringResource(R.string.head_redo_take, index + 1), role = Role.Button) {
                        haptic.quickClick()
                        actions.redoTake(index)
                    }
                    .semantics { contentDescription = if (kept) "Take ${index + 1} kept" else "Take ${index + 1} to record" },
                contentAlignment = Alignment.Center,
            ) {
                if (kept) Icon(Icons.Filled.Check, contentDescription = null, tint = colors.onTertiary, modifier = Modifier.size(18.dp))
            }
        }
        Text(
            "${ui.kept.size} of ${ui.takesNeeded}",
            style = MaterialTheme.typography.labelLarge.merge(TextStyle(fontFeatureSettings = "tnum")),
            color = colors.onSurfaceVariant,
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun TestStep(ui: TeachUi, actions: TeachActions) {
    val haptic = LocalHapticController.current
    RoundShapes(ui)
    val last = ui.rounds.lastOrNull()
    val name = (ui.draft ?: ui.target)?.name?.lowercase() ?: ui.motion.label.lowercase()
    when {
        ui.testFinished -> {
            CoachLine(if (ui.testPassed) stringResource(R.string.head_youre_set_your_head_is_a_remote) else stringResource(R.string.head_almost_there))
            Text(
                testSummary(ui),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            val primaryLabel = when (ui.mode) {
                TeachMode.NEW -> stringResource(R.string.head_choose_what_it_does)
                TeachMode.MORE_SCANS -> stringResource(R.string.head_save_scans)
                TeachMode.TRY -> stringResource(R.string.shell_done)
            }
            if (ui.testPassed) {
                Button(
                    onClick = { haptic.quickClick(); actions.continueAfterTest() },
                    shapes = ButtonDefaults.shapes(),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
                ) { Text(primaryLabel, style = MaterialTheme.typography.titleMedium) }
                OutlinedButton(
                    onClick = { haptic.quickClick(); actions.retest() },
                    shapes = ButtonDefaults.shapes(),
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(stringResource(R.string.head_test_again)) }
            } else {
                Button(
                    onClick = { haptic.quickClick(); actions.recordAgain() },
                    shapes = ButtonDefaults.shapes(),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
                ) { Text(if (ui.mode == TeachMode.TRY) stringResource(R.string.head_add_scans_to_teach_it) else stringResource(R.string.head_record_again), style = MaterialTheme.typography.titleMedium) }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(
                        onClick = { haptic.quickClick(); actions.retest() },
                        shapes = ButtonDefaults.shapes(),
                        modifier = Modifier.weight(1f),
                    ) { Text(stringResource(R.string.head_test_again)) }
                    TextButton(
                        onClick = { haptic.quickClick(); actions.continueAfterTest() },
                        shapes = ButtonDefaults.shapes(),
                        modifier = Modifier.weight(1f),
                    ) { Text(if (ui.mode == TeachMode.TRY) stringResource(R.string.shell_close) else stringResource(R.string.head_keep_anyway)) }
                }
            }
        }
        ui.roundActive -> {
            CoachLine(stringResource(R.string.head_your_turn_do_your, name))
            Text(ui.motion.instruction(ui.repetitions), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        else -> {
            CoachLine(
                when (last?.outcome) {
                    TestOutcome.HIT -> stringResource(R.string.head_got_it)
                    TestOutcome.WRONG -> stringResource(R.string.head_that_looked_like, last.wrongName?.lowercase() ?: "another gesture")
                    TestOutcome.MISS -> stringResource(R.string.head_didnt_catch_that_again)
                    null -> stringResource(R.string.head_test_time_freeze_for_a_sec)
                },
            )
            Text(
                stringResource(R.string.head_round_of_starts_in_a_moment, (ui.rounds.size + 1).coerceAtMost(TeachUi.TEST_ROUNDS), TeachUi.TEST_ROUNDS),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

private fun testSummary(ui: TeachUi): String {
    val hits = ui.rounds.count { it.outcome == TestOutcome.HIT }
    val wrong = ui.rounds.firstOrNull { it.outcome == TestOutcome.WRONG }
    return when {
        ui.testPassed -> "Caught $hits of ${TeachUi.TEST_ROUNDS}, with no mix-ups."
        wrong != null -> "It got mixed up with ${wrong.wrongName?.lowercase() ?: "another gesture"}. Record it again with a bigger, cleaner move."
        else -> "Caught $hits of ${TeachUi.TEST_ROUNDS}. A few more scans usually fixes that."
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun RoundShapes(ui: TeachUi) {
    val motion = InamiMotion.current
    val colors = MaterialTheme.colorScheme
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        repeat(TeachUi.TEST_ROUNDS) { index ->
            val round = ui.rounds.getOrNull(index)
            val outcome = round?.outcome
            val running = round != null && outcome == null
            val container by animateColorAsState(
                when (outcome) {
                    TestOutcome.HIT -> colors.tertiary
                    TestOutcome.WRONG -> colors.error
                    TestOutcome.MISS -> colors.surfaceContainerHighest
                    null -> if (running) colors.primaryContainer else colors.surfaceContainerHigh
                },
                motion.effects(),
                label = "roundShape",
            )
            val scale by animateFloatAsState(
                if (outcome != null || running) 1f else 0.85f,
                motion.tuned(dampingRatio = 0.4f, stiffness = 450f),
                label = "roundScale",
            )
            val shape = when (outcome) {
                TestOutcome.HIT -> MaterialShapes.Sunny
                TestOutcome.WRONG -> MaterialShapes.Puffy
                TestOutcome.MISS -> MaterialShapes.Circle
                null -> if (running) MaterialShapes.SoftBurst else MaterialShapes.Circle
            }.toShape()
            Box(
                Modifier
                    .size(44.dp)
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                    }
                    .background(container, shape)
                    .semantics {
                        contentDescription = "Round ${index + 1}: " + when (outcome) {
                            TestOutcome.HIT -> "caught"
                            TestOutcome.WRONG -> "mixed up"
                            TestOutcome.MISS -> "missed"
                            null -> if (running) "waiting for your move" else "not started"
                        }
                    },
                contentAlignment = Alignment.Center,
            ) {
                when (outcome) {
                    TestOutcome.HIT -> Icon(Icons.Filled.Check, contentDescription = null, tint = colors.onTertiary)
                    TestOutcome.WRONG -> Icon(Icons.Filled.PriorityHigh, contentDescription = null, tint = colors.onError)
                    TestOutcome.MISS -> Icon(Icons.Filled.QuestionMark, contentDescription = null, tint = colors.onSurfaceVariant)
                    null -> Text("${index + 1}", style = MaterialTheme.typography.titleMedium)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ActionStep(ui: TeachUi, actions: TeachActions) {
    val haptic = LocalHapticController.current
    CoachLine(stringResource(R.string.head_what_should_it_do))
    ActionPicker(selected = ui.action, onSelect = actions.chooseAction)
    Button(
        onClick = { haptic.quickClick(); actions.save() },
        shapes = ButtonDefaults.shapes(),
        modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
    ) { Text(stringResource(R.string.head_save_gesture), style = MaterialTheme.typography.titleMedium) }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun DoneStep(ui: TeachUi, actions: TeachActions) {
    val haptic = LocalHapticController.current
    val colors = MaterialTheme.colorScheme
    val preset = ui.draft ?: ui.target
    Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.size(64.dp).background(colors.tertiary, MaterialShapes.Sunny.toShape()),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Filled.Check, contentDescription = null, tint = colors.onTertiary, modifier = Modifier.size(32.dp))
        }
        Column(Modifier.weight(1f)) {
            CoachLine(
                when (ui.mode) {
                    TeachMode.NEW -> stringResource(R.string.head_saved)
                    TeachMode.MORE_SCANS -> stringResource(R.string.head_sharper_now)
                    TeachMode.TRY -> if (ui.testPassed) stringResource(R.string.head_working_nicely) else stringResource(R.string.head_test_finished)
                },
            )
            Text(
                preset?.let { "${it.name} → ${(if (ui.mode == TeachMode.NEW) ui.action else it.action).label}" } ?: "",
                style = MaterialTheme.typography.titleMedium,
                color = colors.onSurfaceVariant,
                textAlign = TextAlign.Start,
            )
        }
    }
    Button(
        onClick = { haptic.quickClick(); actions.close() },
        shapes = ButtonDefaults.shapes(),
        modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
    ) { Text(stringResource(R.string.shell_done), style = MaterialTheme.typography.titleMedium) }
}

/** Pops a big numbered shape per counted bump while recording. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun StageOverlay(ui: TeachUi, modifier: Modifier) {
    val motion = InamiMotion.current
    val colors = MaterialTheme.colorScheme
    val bumps = (ui.recorder as? RecorderUi.Capturing)?.bumps?.takeIf { ui.step == TeachStep.RECORD }
    AnimatedContent(
        targetState = bumps,
        transitionSpec = {
            (scaleIn(motion.tuned(dampingRatio = 0.4f, stiffness = 600f), initialScale = 0.4f) + fadeIn(motion.fastEffects())) togetherWith
                (scaleOut(motion.fastSpatial(), targetScale = 1.3f) + fadeOut(motion.fastEffects()))
        },
        label = "bumpPop",
        modifier = modifier,
    ) { count ->
        when {
            count == null -> Box(Modifier.size(1.dp))
            count == 0 -> Text(
                stringResource(R.string.head_go),
                style = MaterialTheme.typography.titleLarge,
                color = colors.onPrimary,
                modifier = Modifier.background(colors.primary, RoundedCornerShape(50)).padding(horizontal = 20.dp, vertical = 8.dp),
            )
            else -> Box(
                Modifier.size(64.dp).background(colors.tertiary, MaterialShapes.Cookie9Sided.toShape()),
                contentAlignment = Alignment.Center,
            ) {
                Text("$count", style = MaterialTheme.typography.headlineMediumEmphasized, color = colors.onTertiary)
            }
        }
    }
}
