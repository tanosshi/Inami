package com.tanos.inami.feature.shell

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewModelScope
import com.tanos.inami.data.AdaptiveRepository
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.InamiTooltip
import com.tanos.inami.designsystem.theme.cardShapes
import com.tanos.inami.model.WeeklyHabit
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.DayOfWeek
import java.time.format.TextStyle
import java.util.Locale
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

@HiltViewModel
class HabitQuickActionViewModel @Inject constructor(
    private val adaptive: AdaptiveRepository,
) : ViewModel() {

    private val _due = MutableStateFlow<WeeklyHabit?>(null)
    val due: StateFlow<WeeklyHabit?> = _due.asStateFlow()

    /** Shown once per visit; a dismissed or timed-out card stays away until the app is opened again. */
    private val hiddenThisVisit = HashSet<String>()
    private var refreshJob: Job? = null

    fun onVisitStarted() {
        hiddenThisVisit.clear()
    }

    fun refresh() {
        if (refreshJob?.isActive == true) return
        refreshJob = viewModelScope.launch {
            _due.value = runCatching { adaptive.habitDueNow() }.getOrNull()?.takeUnless { it.key in hiddenThisVisit }
        }
    }

    fun hideForVisit() {
        _due.value?.let { hiddenThisVisit += it.key }
        _due.value = null
    }

    fun notToday(habit: WeeklyHabit) {
        hideForVisit()
        viewModelScope.launch { adaptive.snoozeHabit(habit) }
    }

    fun stop(habit: WeeklyHabit) {
        hideForVisit()
        viewModelScope.launch { adaptive.stopHabit(habit) }
    }
}

private const val CARD_VISIBLE_MS = 15_000L
private const val RECHECK_MS = 5 * 60_000L

/**
 * "Your Tuesday morning playlist" above the mini player when the app opens in a weekly habit's slot. It only
 * appears for habits Inami is sure of (see AdaptivePolicy.weeklyHabits), hides itself after a while and never
 * comes back in the same visit.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun HabitQuickAction(
    hidden: Boolean,
    onOpenPlaylist: (Long) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: HabitQuickActionViewModel = hiltViewModel(),
) {
    val due by viewModel.due.collectAsStateWithLifecycle()
    val motion = InamiMotion.current
    val haptic = LocalHapticController.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(viewModel, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            viewModel.onVisitStarted()
            while (isActive) {
                viewModel.refresh()
                delay(RECHECK_MS)
            }
        }
    }
    var shown by remember { mutableStateOf<WeeklyHabit?>(null) }
    due?.let { shown = it }
    val visible = due != null && !hidden
    LaunchedEffect(due?.key, visible) {
        if (!visible) return@LaunchedEffect
        delay(CARD_VISIBLE_MS)
        viewModel.hideForVisit()
    }

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(motion.effects()) + scaleIn(motion.spatial(), initialScale = 0.9f) +
            slideInVertically(motion.spatial()) { it / 2 },
        exit = fadeOut(motion.fastEffects()) + scaleOut(motion.fastSpatial(), targetScale = 0.95f) +
            slideOutVertically(motion.fastSpatial()) { it / 2 },
        modifier = modifier,
    ) {
        val habit = shown ?: return@AnimatedVisibility
        val colors = MaterialTheme.colorScheme
        val open = {
            haptic.quickClick()
            viewModel.hideForVisit()
            onOpenPlaylist(habit.playlistId)
        }
        Surface(
            onClick = open,
            shape = cardShapes.extraLarge,
            color = colors.tertiaryContainer,
            contentColor = colors.onTertiaryContainer,
            shadowElevation = 6.dp,
            modifier = Modifier.widthIn(max = 440.dp).semantics { liveRegion = LiveRegionMode.Polite },
        ) {
            Row(
                modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 12.dp, bottom = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Surface(
                    shape = MaterialShapes.Cookie9Sided.toShape(),
                    color = colors.tertiary,
                    contentColor = colors.onTertiary,
                    modifier = Modifier.size(44.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.AutoMirrored.Rounded.QueueMusic, contentDescription = null, modifier = Modifier.size(22.dp))
                    }
                }
                Column(Modifier.weight(1f).padding(top = 2.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "Your ${weekdayName(habit.weekday)} ${habit.part.label} playlist",
                        style = MaterialTheme.typography.labelLarge,
                        color = LocalContentColor.current.copy(alpha = 0.8f),
                    )
                    Text(
                        text = habit.name,
                        style = MaterialTheme.typography.titleSmallEmphasized,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Row(
                        modifier = Modifier.padding(top = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Button(
                            onClick = open,
                            shapes = ButtonDefaults.shapes(),
                            contentPadding = ButtonDefaults.contentPaddingFor(ButtonDefaults.MinHeight),
                            colors = ButtonDefaults.buttonColors(containerColor = colors.tertiary, contentColor = colors.onTertiary),
                        ) { Text("Open", maxLines = 1) }
                        TextButton(
                            onClick = { haptic.quickClick(); viewModel.stop(habit) },
                            shapes = ButtonDefaults.shapes(),
                            colors = ButtonDefaults.textButtonColors(contentColor = colors.onTertiaryContainer),
                        ) { Text("Stop suggesting", maxLines = 1) }
                    }
                }
                InamiTooltip("Not today") {
                    IconButton(
                        onClick = { haptic.quickClick(); viewModel.notToday(habit) },
                        shapes = IconButtonDefaults.shapes(),
                    ) {
                        Icon(Icons.Rounded.Close, contentDescription = "Not today")
                    }
                }
            }
        }
    }
}

internal fun weekdayName(weekday: Int): String = DayOfWeek.of(weekday).getDisplayName(TextStyle.FULL, Locale.getDefault())
