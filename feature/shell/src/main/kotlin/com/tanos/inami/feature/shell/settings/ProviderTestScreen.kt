package com.tanos.inami.feature.shell.settings

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.PriorityHigh
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonShapes
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.graphics.shapes.Morph
import androidx.graphics.shapes.RoundedPolygon
import com.tanos.inami.data.metadata.ProviderTestResult
import com.tanos.inami.data.metadata.ProviderTestStatus
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.InamiTooltip
import com.tanos.inami.designsystem.component.RevealColumn
import com.tanos.inami.designsystem.theme.cardShapes
import com.tanos.inami.designsystem.theme.connectedButtonShapes

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ProviderTestScreen(
    state: ProviderTestUiState,
    onRetest: () -> Unit,
    onNavigateUp: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptic = LocalHapticController.current
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    var problemsOnly by rememberSaveable { mutableStateOf(false) }
    var wasRunning by remember { mutableStateOf(state.running) }
    LaunchedEffect(state.running) {
        if (wasRunning && state.finished) {
            if (state.count(ProviderTestStatus.FAILED) == 0) haptic.successPulse() else haptic.elasticBounce()
        }
        wasRunning = state.running
    }
    val retest = {
        haptic.quickClick()
        problemsOnly = false
        onRetest()
    }

    Scaffold(
        modifier = modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            LargeFlexibleTopAppBar(
                title = { Text("Test sources", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                subtitle = {
                    Text(
                        "Test song: ${TEST_SONG_LABEL}",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                navigationIcon = {
                    InamiTooltip("Back") {
                        IconButton(onClick = onNavigateUp, shapes = IconButtonDefaults.shapes()) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                        }
                    }
                },
                actions = {
                    InamiTooltip("Test again") {
                        IconButton(
                            onClick = retest,
                            enabled = !state.running && state.total > 0,
                            shapes = IconButtonDefaults.shapes(),
                        ) {
                            Icon(Icons.Filled.Refresh, contentDescription = "Test again")
                        }
                    }
                },
                scrollBehavior = scrollBehavior,
            )
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
            if (state.total == 0) {
                NothingToTest(onNavigateUp)
                return@Box
            }
            val problemKeys = remember(state.results) {
                state.results.values.filter { it.status != ProviderTestStatus.WORKING }.mapTo(HashSet()) { it.key }
            }
            val visibleSections = remember(state.sections, problemKeys, problemsOnly) {
                if (!problemsOnly) {
                    state.sections
                } else {
                    state.sections.mapNotNull { section ->
                        section.copy(items = section.items.filter { it.key in problemKeys }).takeIf { it.items.isNotEmpty() }
                    }
                }
            }
            LazyColumn(
                state = rememberLazyListState(),
                modifier = Modifier.fillMaxWidth().widthIn(max = 720.dp),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 32.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                item(key = "summary") { SummaryCard(state = state, onRetest = retest) }
                if (state.offline) {
                    item(key = "offline") { OfflineBanner() }
                }
                item(key = "filter") {
                    ResultFilter(
                        problemsOnly = problemsOnly,
                        problemCount = problemKeys.size,
                        enabled = state.completed > 0,
                        onChange = {
                            haptic.quickClick()
                            problemsOnly = it
                        },
                    )
                }
                if (problemsOnly && visibleSections.isEmpty()) {
                    item(key = "no-problems") { NoProblems(running = state.running) }
                }
                visibleSections.forEach { section ->
                    item(key = "section:${section.title}") {
                        SectionCard(section = section, results = state.results, modifier = Modifier.animateItem(fadeInSpec = InamiMotion.current.effects(), placementSpec = InamiMotion.current.spatial(), fadeOutSpec = InamiMotion.current.effects()))
                    }
                }
                item(key = "footnote") {
                    Text(
                        "A miss on the test song doesn't mean a source is broken.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 8.dp),
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun SummaryCard(state: ProviderTestUiState, onRetest: () -> Unit) {
    val motion = InamiMotion.current
    val progress by animateFloatAsState(
        targetValue = if (state.total == 0) 0f else state.completed.toFloat() / state.total,
        animationSpec = motion.spatial(),
        label = "provider test progress",
    )
    val failed = state.count(ProviderTestStatus.FAILED)
    val overall = when {
        state.running -> null
        failed > 0 -> ProviderTestStatus.FAILED
        state.count(ProviderTestStatus.NEEDS_SETUP) > 0 -> ProviderTestStatus.NEEDS_SETUP
        state.count(ProviderTestStatus.NO_MATCH) > 0 -> ProviderTestStatus.NO_MATCH
        else -> ProviderTestStatus.WORKING
    }
    RevealColumn(
        modifier = Modifier
            .fillMaxWidth()
            .clip(cardShapes.extraLarge)
            .background(MaterialTheme.colorScheme.primaryContainer)
            .padding(20.dp),
        spacing = 16.dp,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            AnimatedContent(
                targetState = overall,
                transitionSpec = {
                    (fadeIn(motion.effects()) + scaleIn(motion.spatial(), initialScale = 0.7f)) togetherWith
                        fadeOut(motion.fastEffects())
                },
                label = "summary badge",
            ) { status ->
                if (status == null) {
                    ContainedLoadingIndicator(modifier = Modifier.size(64.dp))
                } else {
                    StatusBadge(status = status, size = 64.dp)
                }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                AnimatedContent(
                    targetState = summaryHeadline(state),
                    transitionSpec = { fadeIn(motion.effects()) togetherWith fadeOut(motion.fastEffects()) },
                    label = "summary headline",
                ) { headline ->
                    Text(headline, style = MaterialTheme.typography.headlineSmall)
                }
                Text(
                    if (state.running) {
                        "${state.completed} of ${state.total} answered · all at the same time"
                    } else {
                        "Tap a source to see exactly what happened."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f),
                )
            }
        }
        AnimatedVisibility(
            visible = state.running,
            enter = fadeIn(motion.effects()) + expandVertically(motion.spatial()),
            exit = fadeOut(motion.fastEffects()) + shrinkVertically(motion.spatial()),
        ) {
            LinearWavyProgressIndicator(
                progress = { progress },
                modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
                trackColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.55f),
            )
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ProviderTestStatus.entries.forEach { status ->
                CountPill(status = status, count = state.count(status), modifier = Modifier.weight(1f))
            }
        }
        Button(
            onClick = onRetest,
            enabled = !state.running,
            modifier = Modifier.fillMaxWidth(),
            shapes = ButtonDefaults.shapes(),
        ) {
            Icon(Icons.Filled.Refresh, contentDescription = null)
            Text(if (state.running) "  Testing…" else "  Test again")
        }
    }
}

private fun summaryHeadline(state: ProviderTestUiState): String {
    val working = state.count(ProviderTestStatus.WORKING)
    return when {
        state.running -> "Testing ${state.total} sources"
        working == state.total -> "Every source works"
        working == 0 -> "No source answered"
        else -> "$working of ${state.total} working"
    }
}

@Composable
private fun CountPill(status: ProviderTestStatus, count: Int, modifier: Modifier = Modifier) {
    val style = status.style()
    Surface(
        shape = cardShapes.large,
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.7f),
        modifier = modifier.semantics(mergeDescendants = true) {},
    ) {
        Column(
            modifier = Modifier.padding(vertical = 10.dp, horizontal = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            AnimatedContent(targetState = count, label = "count ${status.name}") { value ->
                Text(
                    value.toString(),
                    style = MaterialTheme.typography.titleLarge,
                    color = if (value > 0) style.accent() else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(
                style.label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ResultFilter(problemsOnly: Boolean, problemCount: Int, enabled: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
    ) {
        FilterToggle(
            label = "All providers",
            checked = !problemsOnly,
            enabled = enabled,
            shapes = connectedButtonShapes(0, 1),
            onClick = { onChange(false) },
            modifier = Modifier.weight(1f),
        )
        FilterToggle(
            label = if (problemCount > 0) "Problems ($problemCount)" else "Problems",
            checked = problemsOnly,
            enabled = enabled,
            shapes = connectedButtonShapes(1, 1),
            onClick = { onChange(true) },
            modifier = Modifier.weight(1f),
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun FilterToggle(
    label: String,
    checked: Boolean,
    enabled: Boolean,
    shapes: ToggleButtonShapes,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    ToggleButton(
        checked = checked,
        onCheckedChange = { if (!checked) onClick() },
        enabled = enabled,
        shapes = shapes,
        modifier = modifier.heightIn(min = 48.dp),
    ) {
        if (checked) Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(18.dp))
        Text(
            label,
            style = MaterialTheme.typography.labelLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = if (checked) 6.dp else 0.dp),
        )
    }
}

@Composable
private fun SectionCard(
    section: ProviderTestSection,
    results: Map<String, ProviderTestResult>,
    modifier: Modifier = Modifier,
) {
    val working = section.items.count { results[it.key]?.status == ProviderTestStatus.WORKING }
    val answered = section.items.count { it.key in results }
    Surface(
        shape = cardShapes.large,
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = modifier.fillMaxWidth().animateContentSize(InamiMotion.current.spatial()),
    ) {
        Column(Modifier.padding(vertical = 12.dp)) {
            Row(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Icon(section.icon, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                Text(section.title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                Surface(shape = cardShapes.extraLarge, color = MaterialTheme.colorScheme.surfaceContainerHighest) {
                    Text(
                        if (answered < section.items.size) "$answered/${section.items.size}" else "$working/${section.items.size} working",
                        style = MaterialTheme.typography.labelMedium,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    )
                }
            }
            section.items.forEach { item ->
                ProviderRow(item = item, result = results[item.key])
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ProviderRow(item: ProviderTestItem, result: ProviderTestResult?) {
    val haptic = LocalHapticController.current
    val motion = InamiMotion.current
    var expanded by rememberSaveable(item.key, result) { mutableStateOf(false) }
    val chevron by animateFloatAsState(if (expanded) 180f else 0f, motion.spatial(), label = "chevron")
    val style = result?.status?.style()
    val summaryColor by animateColorAsState(
        targetValue = style?.accent() ?: MaterialTheme.colorScheme.onSurfaceVariant,
        animationSpec = motion.effects(),
        label = "summary color",
    )
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = result != null) {
                haptic.quickClick()
                expanded = !expanded
            }
            .semantics {
                stateDescription = style?.label ?: "Testing"
                if (result != null) contentDescription = "${item.label}, ${style?.label}, ${result.summary}"
            }
            .padding(horizontal = 16.dp, vertical = 10.dp)
            .animateContentSize(motion.spatial()),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            AnimatedContent(
                targetState = result?.status,
                transitionSpec = {
                    (fadeIn(motion.effects()) + scaleIn(motion.spatial(), initialScale = 0.6f)) togetherWith
                        fadeOut(motion.fastEffects())
                },
                label = "row badge ${item.key}",
            ) { status ->
                if (status == null) LoadingIndicator(modifier = Modifier.size(40.dp)) else StatusBadge(status, 40.dp)
            }
            Column(Modifier.weight(1f)) {
                Text(item.label, style = MaterialTheme.typography.titleSmall)
                Text(
                    result?.summary ?: "Testing…",
                    style = MaterialTheme.typography.bodyMedium,
                    color = summaryColor,
                    maxLines = if (expanded) Int.MAX_VALUE else 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (result != null) {
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        formatLatency(result.latencyMs),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Icon(
                        Icons.Filled.ExpandMore,
                        contentDescription = if (expanded) "Hide details" else "Show details",
                        modifier = Modifier.rotate(chevron),
                    )
                }
            }
        }
        if (expanded && result != null) {
            ResultDetails(result)
        }
    }
}

@Composable
private fun ResultDetails(result: ProviderTestResult) {
    Column(
        modifier = Modifier
            .padding(top = 10.dp, start = 54.dp)
            .fillMaxWidth()
            .clip(cardShapes.medium)
            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(result.status.explanation(), style = MaterialTheme.typography.bodySmall)
        if (result.details.isNotEmpty()) {
            Text(
                "Requests that went wrong",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            result.details.forEach { line ->
                Text(
                    line,
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Text(
            "Took ${formatLatency(result.latencyMs)}",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun OfflineBanner() {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(cardShapes.large)
            .background(MaterialTheme.colorScheme.errorContainer)
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(Icons.Filled.CloudOff, contentDescription = null, tint = MaterialTheme.colorScheme.onErrorContainer)
        Text(
            "You're offline. Sources fail until you reconnect or turn off offline mode in Settings › Data & offline.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onErrorContainer,
        )
    }
}

@Composable
private fun NoProblems(running: Boolean) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        StatusBadge(ProviderTestStatus.WORKING, 56.dp)
        Text(
            if (running) "No problems so far" else "No problems found",
            style = MaterialTheme.typography.titleMedium,
        )
    }
}

@Composable
private fun NothingToTest(onNavigateUp: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
    ) {
        StatusBadge(ProviderTestStatus.NEEDS_SETUP, 88.dp)
        Text("Nothing to test", style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
        Text(
            "Turn on at least one source in Settings › Song info, then test again.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Button(onClick = onNavigateUp, shapes = ButtonDefaults.shapes()) { Text("Choose sources") }
    }
}

/** Badge that morphs from a circle into the shape of its status, M3 Expressive style. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun StatusBadge(status: ProviderTestStatus, size: Dp) {
    val motion = InamiMotion.current
    val style = status.style()
    val container by animateColorAsState(style.container(), motion.effects(), label = "badge container")
    val content by animateColorAsState(style.content(), motion.effects(), label = "badge content")
    var from by remember { mutableStateOf(BADGE_START) }
    var to by remember { mutableStateOf(BADGE_START) }
    val progress = remember { Animatable(1f) }
    val morphs = remember { HashMap<Pair<RoundedPolygon, RoundedPolygon>, Morph>() }
    val path = remember { Path() }
    LaunchedEffect(status) {
        val target = style.polygon
        if (target == to && progress.value == 1f) return@LaunchedEffect
        from = to
        to = target
        progress.snapTo(0f)
        progress.animateTo(1f, motion.spatial())
    }
    Box(Modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val morph = morphs.getOrPut(from to to) { Morph(from, to) }
            path.rewind()
            val cubics = morph.asCubics(progress.value)
            cubics.firstOrNull()?.let { path.moveTo(it.anchor0X * this.size.width, it.anchor0Y * this.size.height) }
            cubics.forEach { cubic ->
                path.cubicTo(
                    cubic.control0X * this.size.width,
                    cubic.control0Y * this.size.height,
                    cubic.control1X * this.size.width,
                    cubic.control1Y * this.size.height,
                    cubic.anchor1X * this.size.width,
                    cubic.anchor1Y * this.size.height,
                )
            }
            path.close()
            drawPath(path, container)
        }
        Icon(style.icon, contentDescription = null, tint = content, modifier = Modifier.size(size * 0.45f))
    }
}

private class StatusStyle(
    val label: String,
    val icon: ImageVector,
    val polygon: RoundedPolygon,
    val accent: @Composable () -> Color,
    val container: @Composable () -> Color,
    val content: @Composable () -> Color,
)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
private val BADGE_START: RoundedPolygon = MaterialShapes.Circle.normalized()

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
private val STATUS_STYLES: Map<ProviderTestStatus, StatusStyle> = mapOf(
    ProviderTestStatus.WORKING to StatusStyle(
        label = "Working",
        icon = Icons.Filled.Check,
        polygon = MaterialShapes.Cookie9Sided.normalized(),
        accent = { MaterialTheme.colorScheme.primary },
        container = { MaterialTheme.colorScheme.primary },
        content = { MaterialTheme.colorScheme.onPrimary },
    ),
    ProviderTestStatus.NO_MATCH to StatusStyle(
        label = "No match",
        icon = Icons.Filled.SearchOff,
        polygon = MaterialShapes.Clover4Leaf.normalized(),
        accent = { MaterialTheme.colorScheme.tertiary },
        container = { MaterialTheme.colorScheme.tertiaryContainer },
        content = { MaterialTheme.colorScheme.onTertiaryContainer },
    ),
    ProviderTestStatus.FAILED to StatusStyle(
        label = "Failed",
        icon = Icons.Filled.PriorityHigh,
        polygon = MaterialShapes.SoftBurst.normalized(),
        accent = { MaterialTheme.colorScheme.error },
        container = { MaterialTheme.colorScheme.errorContainer },
        content = { MaterialTheme.colorScheme.onErrorContainer },
    ),
    ProviderTestStatus.NEEDS_SETUP to StatusStyle(
        label = "Setup",
        icon = Icons.Filled.Tune,
        polygon = MaterialShapes.Puffy.normalized(),
        accent = { MaterialTheme.colorScheme.secondary },
        container = { MaterialTheme.colorScheme.secondaryContainer },
        content = { MaterialTheme.colorScheme.onSecondaryContainer },
    ),
)

private fun ProviderTestStatus.style(): StatusStyle = STATUS_STYLES.getValue(this)

private fun ProviderTestStatus.explanation(): String = when (this) {
    ProviderTestStatus.WORKING -> "Returned usable data for the test song."
    ProviderTestStatus.NO_MATCH ->
        "The source answered but had nothing for the test song. It may still find other songs."
    ProviderTestStatus.FAILED -> "The request failed, so this source can't help right now."
    ProviderTestStatus.NEEDS_SETUP -> "This source needs setup before it can answer."
}

private fun formatLatency(ms: Long): String = when {
    ms < 1_000L -> "$ms ms"
    else -> "%.1f s".format(java.util.Locale.ROOT, ms / 1_000f)
}

private const val TEST_SONG_LABEL = "Coldplay — Yellow"
