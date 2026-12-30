package com.tanos.inami.feature.shell.settings

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.tanos.inami.provider.DistributionChannel
import com.tanos.inami.provider.ui.LocalProviders
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.component.HeroButton
import com.tanos.inami.designsystem.component.InamiConfirmDialog
import com.tanos.inami.designsystem.component.InamiFactTag
import com.tanos.inami.designsystem.component.InamiTopBar
import com.tanos.inami.feature.shell.R
import com.tanos.inami.model.CustomMetadataProvider
import java.util.UUID

private enum class SourceStep(val label: Int, val question: Int) {
    WHAT(R.string.source_step_what, R.string.source_what_does_it_give),
    WHERE(R.string.source_step_where, R.string.source_where_does_it_look),
    TEST(R.string.source_step_test, R.string.source_does_it_work),
}

/**
 * Adds an own source in three steps. Saving needs a good test of exactly what is written, because the test also shows
 * which host the requests end up at.
 */
@Composable
fun CustomProviderEditorScreen(
    testState: CustomProviderTestState,
    onTest: (CustomMetadataProvider) -> Unit,
    onResetTest: () -> Unit,
    onSave: (CustomMetadataProvider) -> Unit,
    onNavigateUp: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var draft by rememberSaveable(stateSaver = ProviderDraft.Saver) { mutableStateOf(ProviderDraft()) }
    var tested by rememberSaveable(stateSaver = ProviderDraft.Saver) { mutableStateOf(null) }
    val id = rememberSaveable { UUID.randomUUID().toString() }
    var step by rememberSaveable { mutableStateOf(SourceStep.WHAT) }
    var problem by rememberSaveable { mutableStateOf<String?>(null) }
    // The play build ships no templates for other services and reminds the user that what they add is on them.
    val onYourOwn = LocalProviders.current.channel == DistributionChannel.PLAY
    var accepted by rememberSaveable { mutableStateOf(!onYourOwn) }
    val current = draft ?: ProviderDraft()

    LaunchedEffect(Unit) { if (tested == null) onResetTest() }
    val goBack: () -> Unit = {
        when (step) {
            SourceStep.WHAT -> onNavigateUp()
            SourceStep.WHERE -> step = SourceStep.WHAT
            SourceStep.TEST -> step = SourceStep.WHERE
        }
    }
    BackHandler(enabled = step != SourceStep.WHAT, onBack = goBack)
    val change: (ProviderDraft) -> Unit = {
        draft = it
        problem = null
    }
    val runTest = {
        problem = current.problem()
        if (problem == null) {
            tested = current
            step = SourceStep.TEST
            onTest(current.toProvider(id))
        }
    }

    if (!accepted) {
        InamiConfirmDialog(
            title = stringResource(R.string.settings_youre_on_your_own),
            text = stringResource(R.string.settings_this_is_a_source_you_add_yourself),
            confirmLabel = stringResource(R.string.settings_i_understand),
            onConfirm = { accepted = true },
            onDismiss = onNavigateUp,
            icon = Icons.Rounded.Warning,
            dismissLabel = stringResource(R.string.settings_go_back),
        )
    }

    Scaffold(
        modifier = modifier,
        topBar = {
            InamiTopBar(
                title = stringResource(R.string.settings_add_a_source),
                onNavigateUp = goBack,
                navigationLabel = stringResource(R.string.shell_back),
            )
        },
        bottomBar = {
            StepBar(
                step = step,
                named = current.name.isNotBlank(),
                testState = testState,
                worked = testState is CustomProviderTestState.Success && tested == current,
                onNext = { step = SourceStep.WHERE },
                onTest = runTest,
                onSave = { onSave(current.toProvider(id)) },
            )
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
            AnimatedContent(targetState = step, transitionSpec = InamiMotion.current.crossfade(), label = "sourceStep") { shown ->
                Column(
                    modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Column(Modifier.widthIn(max = 720.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        StepHeading(shown)
                        when (shown) {
                            SourceStep.WHAT -> SourceWhatStep(current, change, onYourOwn)
                            SourceStep.WHERE -> SourceWhereStep(
                                draft = current,
                                presets = if (onYourOwn) playProviderPresets else providerPresets,
                                problem = problem,
                                onChange = change,
                            )
                            SourceStep.TEST -> SourceTestStep(testState)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StepHeading(step: SourceStep) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SourceStep.entries.forEach { InamiFactTag("${it.ordinal + 1} ${stringResource(it.label)}", highlighted = it == step) }
        }
        Text(
            stringResource(step.question),
            style = MaterialTheme.typography.headlineMediumEmphasized,
            modifier = Modifier.semantics { heading() },
        )
    }
}

@Composable
private fun StepBar(
    step: SourceStep,
    named: Boolean,
    testState: CustomProviderTestState,
    worked: Boolean,
    onNext: () -> Unit,
    onTest: () -> Unit,
    onSave: () -> Unit,
) {
    val running = testState is CustomProviderTestState.Running
    Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
        Box(Modifier.fillMaxWidth().imePadding().navigationBarsPadding().padding(16.dp), contentAlignment = Alignment.Center) {
            Column(Modifier.widthIn(max = 720.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val wide = Modifier.fillMaxWidth()
                when {
                    step == SourceStep.WHAT ->
                        HeroButton(stringResource(R.string.source_next), primary = true, enabled = named, modifier = wide, onClick = onNext)
                    step == SourceStep.WHERE ->
                        HeroButton(stringResource(R.string.source_test_it), primary = true, enabled = !running, modifier = wide, onClick = onTest)
                    worked || running ->
                        HeroButton(stringResource(R.string.settings_save), primary = true, enabled = worked, modifier = wide, onClick = onSave)
                    else -> HeroButton(stringResource(R.string.source_test_again), primary = true, modifier = wide, onClick = onTest)
                }
                if (!worked && step != SourceStep.WHAT) {
                    Text(
                        stringResource(R.string.source_save_unlocks),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = wide,
                    )
                }
            }
        }
    }
}
