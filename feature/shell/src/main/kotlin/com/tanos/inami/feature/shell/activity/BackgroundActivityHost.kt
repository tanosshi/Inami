package com.tanos.inami.feature.shell.activity

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.outlined.NotificationsOff
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.MiniPlayerArtworkInset
import com.tanos.inami.designsystem.component.ModalBottomSheet
import com.tanos.inami.designsystem.component.RevealColumn
import com.tanos.inami.designsystem.component.SegmentedListHeader
import com.tanos.inami.designsystem.component.rememberModalBottomSheetState
import com.tanos.inami.designsystem.theme.badgeShape
import com.tanos.inami.designsystem.theme.cardShape
import com.tanos.inami.designsystem.theme.cardShapes
import com.tanos.inami.model.ActivityIndicatorStyle
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@HiltViewModel
class BackgroundActivityViewModel @Inject constructor(
    private val monitor: BackgroundActivityMonitor,
    private val settingsRepository: com.tanos.inami.data.SettingsRepository,
) : ViewModel() {
    val tasks = monitor.tasks

    val mutedUntilMs: kotlinx.coroutines.flow.StateFlow<Long> = settingsRepository.observeSettings()
        .map { it.activityIndicatorMutedUntilMs }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0L)

    fun mute(untilMs: Long) {
        viewModelScope.launch { settingsRepository.setActivityIndicatorMutedUntil(untilMs) }
    }

    fun cancel(task: ActivityTask) = monitor.cancel(task)

    fun retry(task: ActivityTask) = monitor.retry(task)

    fun pause(task: ActivityTask) = monitor.pause(task)

    fun resume(task: ActivityTask) = monitor.resume(task)

    fun dismiss(task: ActivityTask) = monitor.dismiss(task)

    fun dismissFinished() = monitor.dismissFinished()

    val demo = monitor.demo

    fun setDemo(kind: ActivityKind, enabled: Boolean) = monitor.setDemo(kind, enabled)

    fun setDemoEndsWithProblem(enabled: Boolean) = monitor.setDemoEndsWithProblem(enabled)

    fun stopAllDemos() = monitor.stopAllDemos()
}

@Stable
class MiniPlayerAnchor {
    var topInWindow by mutableFloatStateOf(Float.NaN)
    var leftInWindow by mutableFloatStateOf(Float.NaN)

    /** Top of the bottom navigation bar, or NaN while none is shown. */
    var navBarTopInWindow by mutableFloatStateOf(Float.NaN)
}

val LocalMiniPlayerAnchor = staticCompositionLocalOf<MiniPlayerAnchor?> { null }

fun Modifier.reportMiniPlayerBounds(anchor: MiniPlayerAnchor?): Modifier =
    if (anchor == null) {
        this
    } else {
        onGloballyPositioned {
            val bounds = it.boundsInWindow()
            anchor.topInWindow = bounds.top
            anchor.leftInWindow = bounds.left
        }
    }

/**
 * Single place background work shows up, in the style picked under Personalization. Every style opens the
 * same list of tasks, and each task opens its own detail screen through [onOpen].
 */
@Composable
fun BackgroundActivityHost(
    style: ActivityIndicatorStyle,
    miniPlayerActive: Boolean,
    hidden: Boolean,
    navBarCovered: Boolean = false,
    onOpen: (ActivityKind) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: BackgroundActivityViewModel = hiltViewModel(),
    accessory: @Composable (placement: Modifier, menuOpen: Boolean) -> Unit = { _, _ -> },
) {
    val tasks by viewModel.tasks.collectAsStateWithLifecycle()
    val anchor = LocalMiniPlayerAnchor.current
    val density = LocalDensity.current
    var hostBottom by remember { mutableFloatStateOf(Float.NaN) }
    var hostLeft by remember { mutableFloatStateOf(Float.NaN) }
    var indicatorHeightPx by remember { mutableIntStateOf(0) }
    var sheetOpen by rememberSaveable { mutableStateOf(false) }
    var menuExpanded by rememberSaveable { mutableStateOf(false) }
    var muteDialogOpen by rememberSaveable { mutableStateOf(false) }
    val mutedUntil by viewModel.mutedUntilMs.collectAsStateWithLifecycle()
    val muted = rememberActivityMuted(mutedUntil)
    val currentOnOpen by rememberUpdatedState(onOpen)
    val actions = remember(viewModel) {
        ActivityActions(
            onOpen = { task ->
                sheetOpen = false
                menuExpanded = false
                currentOnOpen(task.kind)
            },
            onCancel = viewModel::cancel,
            onPause = viewModel::pause,
            onResume = viewModel::resume,
            onRetry = viewModel::retry,
            onDismiss = viewModel::dismiss,
            onDismissFinished = viewModel::dismissFinished,
            onMute = {
                sheetOpen = false
                menuExpanded = false
                muteDialogOpen = true
            },
        )
    }

    LaunchedEffect(tasks.isEmpty()) {
        if (tasks.isEmpty()) menuExpanded = false
    }

    val miniPlayerTop = if (miniPlayerActive) anchor?.topInWindow ?: Float.NaN else Float.NaN
    val navBarTop = if (navBarCovered) Float.NaN else anchor?.navBarTopInWindow ?: Float.NaN
    val anchorTop = when {
        miniPlayerTop.isNaN() -> navBarTop
        navBarTop.isNaN() -> miniPlayerTop
        else -> minOf(miniPlayerTop, navBarTop)
    }
    val restsOnChrome = !anchorTop.isNaN() && !hostBottom.isNaN() && hostBottom > anchorTop
    val restsOnMiniPlayer = restsOnChrome && anchorTop == miniPlayerTop
    val miniPlayerClearance: Dp = if (restsOnChrome) with(density) { (hostBottom - anchorTop).toDp() } else 0.dp
    val visible = tasks.isNotEmpty() && !hidden && !muted
    val floatingPlacement = Modifier
        .then(
            if (restsOnChrome) {
                Modifier.padding(bottom = miniPlayerClearance + 12.dp)
            } else {
                Modifier
                    .windowInsetsPadding(WindowInsets.navigationBars)
                    .padding(bottom = 16.dp)
            },
        )
    val anchorLeft = anchor?.leftInWindow ?: Float.NaN
    val floatingStart: Dp = if (restsOnMiniPlayer && !anchorLeft.isNaN() && !hostLeft.isNaN()) {
        with(density) { (anchorLeft - hostLeft).toDp() } + MiniPlayerArtworkInset
    } else {
        16.dp
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .onGloballyPositioned {
                val bounds = it.boundsInWindow()
                hostBottom = bounds.bottom
                hostLeft = bounds.left
            },
    ) {
        when {
            style == ActivityIndicatorStyle.FLOATING_BUTTON -> FloatingActivityMenu(
                tasks = tasks,
                visible = visible,
                expanded = menuExpanded && visible,
                onExpandedChange = { menuExpanded = it },
                actions = actions,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .then(floatingPlacement)
                    .padding(start = floatingStart, end = 16.dp)
                    .onSizeChanged { indicatorHeightPx = it.height },
            )
            style == ActivityIndicatorStyle.MINI_PLAYER_STRIP && restsOnMiniPlayer -> MiniPlayerActivityStrip(
                tasks = tasks,
                visible = visible,
                onClick = { sheetOpen = true },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = miniPlayerClearance)
                    .padding(horizontal = 12.dp),
            )
            else -> ActivityPill(
                tasks = tasks,
                visible = visible,
                onClick = { sheetOpen = true },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .then(floatingPlacement)
                    .padding(horizontal = 16.dp)
                    .onSizeChanged { indicatorHeightPx = it.height },
            )
        }
        val stripShown = style == ActivityIndicatorStyle.MINI_PLAYER_STRIP && restsOnMiniPlayer
        val stackedAbove = if (visible && !stripShown && indicatorHeightPx > 0) {
            with(density) { indicatorHeightPx.toDp() } + 8.dp
        } else {
            0.dp
        }
        accessory(
            Modifier
                .align(Alignment.BottomCenter)
                .then(floatingPlacement)
                .padding(bottom = stackedAbove)
                .padding(horizontal = 16.dp),
            menuExpanded && visible,
        )
    }

    if (sheetOpen && style != ActivityIndicatorStyle.FLOATING_BUTTON) {
        ActivitySheet(
            tasks = tasks,
            actions = actions,
            onDismissRequest = { sheetOpen = false },
        )
    }
    if (muteDialogOpen) {
        ActivityMuteDialog(
            onMute = { until ->
                viewModel.mute(until)
                muteDialogOpen = false
            },
            onDismiss = { muteDialogOpen = false },
        )
    }
}

@Composable
private fun BoxScope.Scrim(visible: Boolean, onDismiss: () -> Unit) {
    val motion = InamiMotion.current
    val alpha by animateFloatAsState(if (visible) 0.32f else 0f, motion.effects(), label = "activityScrim")
    if (alpha > 0f) {
        Box(
            Modifier
                .matchParentSize()
                .background(Color.Black.copy(alpha = alpha))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClickLabel = "Close activity",
                    onClick = onDismiss,
                ),
        )
    }
}

@Composable
private fun FloatingActivityMenu(
    tasks: List<ActivityTask>,
    visible: Boolean,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    actions: ActivityActions,
    modifier: Modifier = Modifier,
) {
    val motion = InamiMotion.current
    val haptic = LocalHapticController.current
    BackHandler(enabled = expanded) { onExpandedChange(false) }
    Box(Modifier.fillMaxSize()) {
        Scrim(visible = expanded) { onExpandedChange(false) }
        AnimatedVisibility(
            visible = visible,
            enter = fadeIn(motion.effects()) + scaleIn(motion.spatial(), initialScale = 0.6f),
            exit = fadeOut(motion.fastEffects()) + scaleOut(motion.fastSpatial(), targetScale = 0.6f),
            modifier = modifier,
        ) {
            RevealColumn(spacing = 12.dp) {
                AnimatedVisibility(
                    visible = expanded,
                    enter = fadeIn(motion.effects()) +
                        scaleIn(motion.spatial(), initialScale = 0.85f, transformOrigin = TransformOrigin(0f, 1f)) +
                        expandVertically(motion.spatial(), expandFrom = Alignment.Bottom),
                    exit = fadeOut(motion.fastEffects()) +
                        scaleOut(motion.fastSpatial(), targetScale = 0.85f, transformOrigin = TransformOrigin(0f, 1f)) +
                        shrinkVertically(motion.fastSpatial(), shrinkTowards = Alignment.Bottom),
                ) {
                    ActivityPanel(tasks = tasks, actions = actions)
                }
                ActivityButton(
                    tasks = tasks,
                    expanded = expanded,
                    onClick = {
                        haptic.quickClick()
                        onExpandedChange(!expanded)
                    },
                )
            }
        }
    }
}

@Composable
private fun ActivityButton(tasks: List<ActivityTask>, expanded: Boolean, onClick: () -> Unit) {
    val motion = InamiMotion.current
    val shown = tasks.getOrNull(rememberCycledIndex(if (expanded) 0 else tasks.size)) ?: tasks.firstOrNull() ?: return
    val tint = shown.tint()
    val corner by animateDpAsState(if (expanded) 28.dp else 18.dp, motion.fastSpatial(), label = "activityButtonCorner")
    val problems = tasks.count { it.phase == ActivityPhase.ATTENTION || it.phase == ActivityPhase.BLOCKED }
    BadgedBox(
        badge = {
            if (!expanded && tasks.size > 1) {
                Badge(
                    containerColor = if (problems > 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                    contentColor = if (problems > 0) MaterialTheme.colorScheme.onError else MaterialTheme.colorScheme.onPrimary,
                ) {
                    Text(tasks.size.toString())
                }
            }
        },
    ) {
        Surface(
            onClick = onClick,
            shape = cardShape(corner),
            color = tint.container,
            contentColor = tint.content,
            shadowElevation = 6.dp,
            modifier = Modifier
                .size(56.dp)
                .semantics {
                    contentDescription = if (expanded) "Close background activity" else "Background activity"
                    stateDescription = tasks.spokenSummary()
                },
        ) {
            Box(contentAlignment = Alignment.Center) {
                AnimatedContent(
                    targetState = expanded,
                    transitionSpec = { fadeIn(motion.effects()) + scaleIn(motion.spatial()) togetherWith fadeOut(motion.fastEffects()) },
                    label = "activityButtonContent",
                ) { open ->
                    if (open) {
                        Icon(Icons.Filled.Close, contentDescription = null)
                    } else {
                        ActivityRing(task = shown, size = 44.dp, color = tint.content)
                    }
                }
            }
        }
    }
}

@Composable
private fun ActivityPanel(tasks: List<ActivityTask>, actions: ActivityActions) {
    Surface(
        shape = cardShapes.extraLarge,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shadowElevation = 6.dp,
        modifier = Modifier.widthIn(min = 280.dp, max = 400.dp),
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            PanelHeader(tasks = tasks, onClearFinished = actions.onDismissFinished, onMute = actions.onMute)
            Column(
                modifier = Modifier
                    .heightIn(max = 380.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                tasks.forEachIndexed { index, task ->
                    androidx.compose.runtime.key(task.key) {
                        ActivityTaskRow(task = task, index = index, count = tasks.size, actions = actions)
                    }
                }
            }
        }
    }
}

@Composable
private fun PanelHeader(tasks: List<ActivityTask>, onClearFinished: () -> Unit, onMute: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text("Background activity", style = MaterialTheme.typography.titleMediumEmphasized)
            Text(
                tasks.headline(),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
        MuteActivityButton(onMute)
        if (tasks.any { !it.phase.active }) {
            TextButton(onClick = onClearFinished, shapes = ButtonDefaults.shapes()) {
                Icon(Icons.Filled.DoneAll, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                Text("Clear", modifier = Modifier.padding(start = ButtonDefaults.IconSpacing))
            }
        }
    }
}

@Composable
private fun ActivityPill(
    tasks: List<ActivityTask>,
    visible: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val motion = InamiMotion.current
    val haptic = LocalHapticController.current
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(motion.effects()) + slideInVertically(motion.spatial()) { it },
        exit = fadeOut(motion.fastEffects()) + slideOutVertically(motion.fastSpatial()) { it },
        modifier = modifier,
    ) {
        val lead = tasks.firstOrNull() ?: return@AnimatedVisibility
        val tint = lead.tint()
        Surface(
            onClick = {
                haptic.quickClick()
                onClick()
            },
            shape = badgeShape,
            color = tint.container,
            contentColor = tint.content,
            shadowElevation = 4.dp,
            modifier = Modifier
                .heightIn(min = 48.dp)
                .semantics {
                    contentDescription = "Background activity"
                    stateDescription = tasks.spokenSummary()
                },
        ) {
            Row(
                modifier = Modifier.padding(start = 6.dp, end = 18.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                ActivityRing(task = lead, size = 36.dp, color = tint.content)
                AnimatedContent(
                    targetState = tasks.headline(),
                    transitionSpec = { fadeIn(motion.effects()) togetherWith fadeOut(motion.fastEffects()) },
                    label = "activityPillLabel",
                ) { label ->
                    Text(
                        label,
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.widthIn(max = 240.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun MiniPlayerActivityStrip(
    tasks: List<ActivityTask>,
    visible: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val motion = InamiMotion.current
    val haptic = LocalHapticController.current
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(motion.effects()) + expandVertically(motion.spatial(), expandFrom = Alignment.Bottom),
        exit = fadeOut(motion.fastEffects()) + shrinkVertically(motion.fastSpatial(), shrinkTowards = Alignment.Bottom),
        modifier = modifier,
    ) {
        val shown = tasks.getOrNull(rememberCycledIndex(tasks.size)) ?: tasks.firstOrNull() ?: return@AnimatedVisibility
        Surface(
            onClick = {
                haptic.quickClick()
                onClick()
            },
            shape = cardShape(topStart = 18.dp, topEnd = 18.dp, bottomStart = 6.dp, bottomEnd = 6.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier
                .fillMaxWidth()
                .semantics {
                    contentDescription = "Background activity"
                    stateDescription = tasks.spokenSummary()
                },
        ) {
            Column(
                modifier = Modifier.padding(start = 14.dp, end = 10.dp, top = 8.dp, bottom = 8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                SegmentedActivityBar(tasks)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AnimatedContent(
                        targetState = shown,
                        contentKey = { it.key },
                        transitionSpec = {
                            (fadeIn(motion.effects()) + slideInVertically(motion.spatial()) { it }) togetherWith
                                (fadeOut(motion.fastEffects()) + slideOutVertically(motion.fastSpatial()) { -it })
                        },
                        label = "activityStripLabel",
                        modifier = Modifier.weight(1f),
                    ) { task ->
                        val tint = task.tint()
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(task.kind.icon(), contentDescription = null, tint = tint.accent, modifier = Modifier.size(18.dp))
                            Text(
                                task.counter?.takeIf { task.phase.active }?.let { "${task.title} · $it" } ?: task.title,
                                style = MaterialTheme.typography.labelLarge,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    if (tasks.size > 1) {
                        Text(
                            "+${tasks.size - 1}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Icon(
                        Icons.Filled.KeyboardArrowUp,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }
    }
}

/** One segment per task, each filled to its own progress; tasks with unknown progress show a soft full bar. */
@Composable
private fun SegmentedActivityBar(tasks: List<ActivityTask>) {
    val motion = InamiMotion.current
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        tasks.forEach { task ->
            androidx.compose.runtime.key(task.key) {
                val tint = task.tint()
                val target = when {
                    !task.phase.active -> 1f
                    else -> task.progress ?: 1f
                }
                val fill by animateFloatAsState(target, motion.slowSpatial(), label = "activitySegment")
                val unknown = task.phase.active && task.progress == null
                Box(
                    Modifier
                        .weight(1f)
                        .height(4.dp)
                        .background(tint.accent.copy(alpha = 0.22f), badgeShape),
                ) {
                    Box(
                        Modifier
                            .fillMaxWidth(fill.coerceIn(0f, 1f))
                            .fillMaxHeight()
                            .background(
                                tint.accent.copy(alpha = if (unknown) 0.55f else 1f),
                                badgeShape,
                            ),
                    )
                }
            }
        }
    }
}

@Composable
private fun ActivitySheet(
    tasks: List<ActivityTask>,
    actions: ActivityActions,
    onDismissRequest: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState()
    ModalBottomSheet(onDismissRequest = onDismissRequest, sheetState = sheetState) {
        val problems = tasks.filter { it.phase == ActivityPhase.ATTENTION || it.phase == ActivityPhase.BLOCKED }
        val running = tasks.filter { it.phase.active && it.phase != ActivityPhase.BLOCKED }
        val finished = tasks.filter { it.phase == ActivityPhase.DONE }
        LazyColumn(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            item(key = "header") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).padding(start = 8.dp, bottom = 4.dp)) {
                    Text("Background activity", style = MaterialTheme.typography.headlineSmallEmphasized)
                    Text(
                        if (tasks.isEmpty()) "Nothing is running right now." else tasks.headline(),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    )
                }
                MuteActivityButton(actions.onMute)
                }
            }
            section("Needs attention", problems, actions)
            section("Running", running, actions)
            section("Finished", finished, actions, onClear = actions.onDismissFinished)
        }
    }
}

private fun LazyListScope.section(
    title: String,
    tasks: List<ActivityTask>,
    actions: ActivityActions,
    onClear: (() -> Unit)? = null,
) {
    if (tasks.isEmpty()) return
    item(key = "header:$title", contentType = "header") {
        SegmentedListHeader(title, Modifier.animateItem(fadeInSpec = InamiMotion.current.effects(), placementSpec = InamiMotion.current.spatial(), fadeOutSpec = InamiMotion.current.effects())) {
            if (onClear != null) {
                TextButton(onClick = onClear, shapes = ButtonDefaults.shapes()) { Text("Clear") }
            }
        }
    }
    itemsIndexed(tasks, key = { _, task -> task.key }, contentType = { _, _ -> "task" }) { index, task ->
        ActivityTaskRow(
            task = task,
            index = index,
            count = tasks.size,
            actions = actions,
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier.animateItem(fadeInSpec = InamiMotion.current.effects(), placementSpec = InamiMotion.current.spatial(), fadeOutSpec = InamiMotion.current.effects()),
        )
    }
}

@Composable
private fun MuteActivityButton(onMute: () -> Unit) {
    val haptic = LocalHapticController.current
    com.tanos.inami.designsystem.component.InamiTooltip("Mute") {
        IconButton(onClick = { haptic.quickClick(); onMute() }, shapes = IconButtonDefaults.shapes()) {
            Icon(Icons.Outlined.NotificationsOff, contentDescription = "Mute background activity")
        }
    }
}
