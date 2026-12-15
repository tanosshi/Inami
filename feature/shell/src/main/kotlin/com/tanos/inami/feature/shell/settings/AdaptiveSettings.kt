package com.tanos.inami.feature.shell.settings

import android.text.format.DateUtils
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.WifiTethering
import com.tanos.inami.feature.shell.weekdayName
import com.tanos.inami.model.CacheWarmReport
import com.tanos.inami.model.WeeklyHabit
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DoNotDisturbOn
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.model.AdaptiveChange
import com.tanos.inami.model.AdaptiveChangeKind
import com.tanos.inami.model.AdaptiveSuggestion
import com.tanos.inami.model.SourceHealthStatus

internal const val AdaptiveSearchTitle = "Adapt Inami to me"

@Composable
internal fun AdaptiveSettingsSection(viewModel: AdaptiveViewModel = hiltViewModel()) {
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    val current = ui ?: return
    var newSinceMs by remember { mutableStateOf<Long?>(null) }
    LaunchedEffect(Unit) {
        if (newSinceMs == null) newSinceMs = current.seenUpToMs
        viewModel.markSeen()
    }

    SettingsSubheader("Adapts to you")
    SwitchRow(
        title = AdaptiveSearchTitle,
        subtitle = "Learns from how you use Inami on this device and tunes it. Every change shows up here and can be undone.",
        checked = current.enabled,
        enabled = "enabled" !in current.busy,
        onCheckedChange = viewModel::setEnabled,
        icon = Icons.Rounded.AutoAwesome,
    )
    when {
        !current.enabled -> SettingsExplainer(
            "Inami keeps everything as you set it. Changes it already made stay until you undo them below.",
        )
        !current.telemetryEnabled -> SettingsExplainer(
            "Telemetry is off, so Inami can only keep an eye on lyrics sources. Turn it on to let it learn your habits too.",
        )
    }

    current.suggestions.forEach { suggestion ->
        AdaptiveSuggestionCard(
            suggestion = suggestion,
            busy = suggestion.kind.name in current.busy,
            onApply = { viewModel.apply(suggestion.kind) },
            onDecline = { viewModel.decline(suggestion.kind) },
        )
    }

    val newChanges = current.changes.count { newSinceMs?.let { since -> it.atMs > since } == true && !it.reverted }
    SettingsAdvancedSection(
        stateKey = "adaptive",
        titles = setOf("What changed", "Weekly habits", "Slow hours") + current.sourceAreas.map { it.title },
        title = "What's changed?",
        subtitle = when {
            newChanges > 0 -> "$newChanges new since you last looked"
            current.changes.isEmpty() -> "Changes, habits and source checks"
            else -> "${current.changes.size} changes, habits and source checks"
        },
        icon = Icons.Rounded.AutoAwesome,
    ) {
        SettingsSubheader("What changed")
        if (current.changes.isEmpty()) {
            Text(
                text = "Nothing yet. As you listen, Inami watches how lookups and playback go and tunes itself here.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            current.changes.forEach { change ->
                AdaptiveChangeRow(
                    change = change,
                    isNew = newSinceMs?.let { change.atMs > it } == true && !change.reverted,
                    busy = change.id in current.busy,
                    onUndo = { viewModel.revert(change) },
                )
            }
        }

        SettingsSubheader("Weekly habits")
        if (current.habits.isEmpty()) {
            Text(
                text = "None yet. A playlist you open on the same weekday and time for at least four weeks, and rarely at " +
                    "that time on other days, is offered right when you open Inami then.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            current.habits.forEach { habit ->
                AdaptiveHabitRow(habit = habit, busy = habit.key in current.busy, onStop = { viewModel.stopHabit(habit) })
            }
        }

        if (current.roughHours.isNotEmpty()) {
            SettingsSubheader("Slow hours")
            AdaptiveSlowHoursRow(
                roughHours = current.roughHours,
                warming = current.cacheWarming,
                report = current.lastCacheWarm,
            )
        }

        current.sourceAreas.forEach { area ->
            SettingsSubheader(area.title)
            area.sources.forEach { source ->
                AdaptiveSourceRow(
                    source = source,
                    busy = source.key in current.busy,
                    onKeepOn = { viewModel.restoreSource(source, keepOn = true) },
                    onLetInamiDecide = { viewModel.restoreSource(source, keepOn = false) },
                )
            }
        }
        if (current.sourceAreas.isNotEmpty()) {
            SettingsExplainer(
                "A source that keeps coming back empty while others in its group answer starts later than they do, once " +
                    "it has missed about 30 lookups. If it still finds nothing after 25 more, it sits out for a week and then gets " +
                    "another try. Tag lookups (iTunes, MusicBrainz, Last.fm, Discogs) are not gated yet. " +
                    "Stream fallbacks are judged per play: one that keeps failing while another plays starts 1 s late, " +
                    "then sits out for a week after 12 more failures. A song a fallback cannot match never counts. No verdict is " +
                    "permanent: after three weeks every source starts fresh, including \"Always use\", so things that " +
                    "broke or got fixed are noticed again.",
            )
        }
    }
}

@Composable
private fun AdaptiveSuggestionCard(
    suggestion: AdaptiveSuggestion,
    busy: Boolean,
    onApply: () -> Unit,
    onDecline: () -> Unit,
) {
    val haptic = LocalHapticController.current
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.settingsRole(SettingsItemRole.PLAIN).fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLarge,
        color = colors.tertiaryContainer,
        contentColor = colors.onTertiaryContainer,
    ) {
        Column(Modifier.padding(start = 20.dp, end = 12.dp, top = 18.dp, bottom = 10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(20.dp))
                Text(suggestion.title, style = MaterialTheme.typography.titleMediumEmphasized)
            }
            Text(
                text = suggestion.detail,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(top = 6.dp, end = 8.dp),
            )
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
            ) {
                TextButton(
                    onClick = { haptic.quickClick(); onDecline() },
                    enabled = !busy,
                    shapes = ButtonDefaults.shapes(),
                ) { Text("Not now") }
                Button(
                    onClick = { haptic.successPulse(); onApply() },
                    enabled = !busy,
                    shapes = ButtonDefaults.shapes(),
                    colors = ButtonDefaults.buttonColors(containerColor = colors.tertiary, contentColor = colors.onTertiary),
                ) { Text(suggestion.actionLabel) }
            }
        }
    }
}

@Composable
private fun AdaptiveChangeRow(
    change: AdaptiveChange,
    isNew: Boolean,
    busy: Boolean,
    onUndo: () -> Unit,
) {
    val haptic = LocalHapticController.current
    val colors = MaterialTheme.colorScheme
    val motion = InamiMotion.current
    val container by animateColorAsState(
        if (change.reverted) colors.surfaceContainerHighest else changeContainer(change.kind),
        motion.effects(),
        label = "Adaptive change tile",
    )
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        SettingsIconTile(
            icon = changeIcon(change.kind),
            container = container,
            tint = if (change.reverted) colors.onSurfaceVariant else colors.onSecondaryContainer,
            size = 40.dp,
        )
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = change.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = if (change.reverted) colors.onSurfaceVariant else colors.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                AnimatedVisibility(visible = isNew, enter = fadeIn(motion.effects()), exit = fadeOut(motion.effects())) {
                    Text(
                        text = "New",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.onPrimary,
                        modifier = Modifier.background(colors.primary, MaterialTheme.shapes.small).padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
            }
            Text(change.detail, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = relativeTime(change.atMs),
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.outline,
                    modifier = Modifier.weight(1f),
                )
                AnimatedContent(
                    targetState = change.reverted,
                    transitionSpec = { fadeIn(motion.effects()) togetherWith fadeOut(motion.effects()) },
                    label = "Adaptive change undo",
                ) { reverted ->
                    when {
                        reverted -> Text(
                            "Undone",
                            style = MaterialTheme.typography.labelLarge,
                            color = colors.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 12.dp, horizontal = 12.dp),
                        )
                        change.revertible -> TextButton(
                            onClick = { haptic.quickClick(); onUndo() },
                            enabled = !busy,
                            shapes = ButtonDefaults.shapes(),
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.Undo, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (change.kind == AdaptiveChangeKind.SOURCE_OFF) "Turn back on" else "Undo")
                        }
                        else -> Spacer(Modifier.size(1.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun AdaptiveHabitRow(habit: WeeklyHabit, busy: Boolean, onStop: () -> Unit) {
    val haptic = LocalHapticController.current
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        SettingsIconTile(
            icon = Icons.AutoMirrored.Rounded.QueueMusic,
            container = colors.tertiaryContainer,
            tint = colors.onTertiaryContainer,
            size = 40.dp,
        )
        Column(Modifier.weight(1f)) {
            Text(habit.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                text = "${weekdayName(habit.weekday)} ${habit.part.label}s · opened on ${habit.hits} of ${habit.chances}, " +
                    "${habit.otherPercent} % of other ${habit.part.label}s",
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
            )
        }
        TextButton(
            onClick = { haptic.quickClick(); onStop() },
            enabled = !busy,
            shapes = ButtonDefaults.shapes(),
        ) { Text("Stop") }
    }
}

@Composable
private fun AdaptiveSlowHoursRow(roughHours: List<Int>, warming: Boolean, report: CacheWarmReport?) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        SettingsIconTile(
            icon = Icons.Rounded.WifiTethering,
            container = if (warming) colors.tertiaryContainer else colors.surfaceContainerHighest,
            tint = if (warming) colors.onTertiaryContainer else colors.onSurfaceVariant,
            size = 40.dp,
        )
        Column(Modifier.weight(1f)) {
            Text(
                text = "Online songs are slow around " + roughHours.joinToString { "%02d:00".format(it) },
                style = MaterialTheme.typography.titleMedium,
            )
            Text(
                text = when {
                    !warming -> "Saving songs ahead for these hours is off."
                    report == null -> "Inami saves your favourites from these hours an hour before, once you're on Wi-Fi."
                    else -> "Saved ${report.songs} songs (${formatBytes(report.bytes)}) " + relativeTime(report.atMs) +
                        ". Next save is an hour before the next slow hour, on Wi-Fi."
                },
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
            )
        }
    }
}

private fun formatBytes(bytes: Long): String = when {
    bytes >= 1024L * 1024L -> "${bytes / (1024L * 1024L)} MB"
    bytes >= 1024L -> "${bytes / 1024L} KB"
    else -> "$bytes B"
}

@Composable
private fun AdaptiveSourceRow(
    source: AdaptiveSourceUi,
    busy: Boolean,
    onKeepOn: () -> Unit,
    onLetInamiDecide: () -> Unit,
) {
    val haptic = LocalHapticController.current
    val colors = MaterialTheme.colorScheme
    val health = source.health
    val (label, chipColor, chipContent) = when {
        health.pinned -> Triple("Always used", colors.primaryContainer, colors.onPrimaryContainer)
        health.status == SourceHealthStatus.OFF -> Triple("Off for now", colors.errorContainer, colors.onErrorContainer)
        health.status == SourceHealthStatus.SLOWED -> Triple("Waits its turn", colors.tertiaryContainer, colors.onTertiaryContainer)
        else -> Triple("Full speed", colors.secondaryContainer, colors.onSecondaryContainer)
    }
    val chip by animateColorAsState(chipColor, InamiMotion.current.effects(), label = "Source status")
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(source.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    color = chipContent,
                    modifier = Modifier.background(chip, MaterialTheme.shapes.small).padding(horizontal = 8.dp, vertical = 3.dp),
                )
            }
            Text(
                text = sourceSummary(health.recent.length, health.usefulCount, health.failedCount),
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
            )
        }
        when {
            health.pinned -> TextButton(
                onClick = { haptic.quickClick(); onLetInamiDecide() },
                enabled = !busy,
                shapes = ButtonDefaults.shapes(),
            ) { Text("Let Inami decide") }
            health.status != SourceHealthStatus.HEALTHY -> FilledTonalButton(
                onClick = { haptic.successPulse(); onKeepOn() },
                enabled = !busy,
                shapes = ButtonDefaults.shapes(),
            ) { Text("Always use") }
        }
    }
}

@Composable
internal fun AdaptiveDirectoryItems(
    showPendingCard: Boolean = true,
    onOpenAdaptive: () -> Unit,
    onOpenCategory: (SettingsCategory) -> Unit,
    viewModel: AdaptiveViewModel = hiltViewModel(),
) {
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    val current = ui
    val haptic = LocalHapticController.current
    val motion = InamiMotion.current
    val colors = MaterialTheme.colorScheme
    val pending = current != null && current.enabled && (current.unseenChanges > 0 || current.suggestions.isNotEmpty())
    Column(Modifier.fillMaxWidth()) {
        AnimatedVisibility(
            visible = showPendingCard && pending,
            enter = expandVertically(motion.spatial()) + fadeIn(motion.effects()),
            exit = shrinkVertically(motion.spatial()) + fadeOut(motion.effects()),
        ) {
            Surface(
                onClick = { haptic.quickClick(); onOpenAdaptive() },
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                shape = MaterialTheme.shapes.extraLarge,
                color = colors.tertiaryContainer,
                contentColor = colors.onTertiaryContainer,
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Box(
                        modifier = Modifier.size(40.dp).background(colors.tertiary, MaterialTheme.shapes.large),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = colors.onTertiary)
                    }
                    Column(Modifier.weight(1f)) {
                        Text("Inami adapted to you", style = MaterialTheme.typography.titleMediumEmphasized)
                        Text(
                            text = current?.let { pendingSummary(it.unseenChanges, it.suggestions.size) }.orEmpty(),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }
            }
        }
        val shortcuts = current?.shortcuts.orEmpty()
        AnimatedVisibility(
            visible = current != null && current.enabled && shortcuts.size >= 2,
            enter = expandVertically(motion.spatial()) + fadeIn(motion.effects()),
            exit = shrinkVertically(motion.spatial()) + fadeOut(motion.effects()),
        ) {
            Column(Modifier.fillMaxWidth().padding(top = 16.dp)) {
                Text(
                    text = "Jump back in",
                    style = MaterialTheme.typography.titleSmallEmphasized,
                    color = colors.primary,
                    modifier = Modifier.padding(horizontal = 8.dp),
                )
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(top = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    shortcuts.forEach { category ->
                        FilledTonalButton(
                            onClick = { haptic.quickClick(); onOpenCategory(category) },
                            shapes = ButtonDefaults.shapes(),
                        ) {
                            Icon(settingsCategoryIcon(category), contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(category.title, maxLines = 1)
                        }
                    }
                }
            }
        }
    }
}

private fun pendingSummary(changes: Int, suggestions: Int): String = listOfNotNull(
    changes.takeIf { it > 0 }?.let { if (it == 1) "1 change" else "$it changes" },
    suggestions.takeIf { it > 0 }?.let { if (it == 1) "1 suggestion" else "$it suggestions" },
).joinToString(" · ") + " · tap to review"

private fun sourceSummary(lookups: Int, useful: Int, failed: Int): String = when {
    lookups < 3 -> "Not enough lookups yet"
    failed * 2 >= lookups -> "Failed $failed of its last $lookups lookups"
    else -> "Useful in $useful of its last $lookups lookups"
}

private fun relativeTime(atMs: Long): String =
    DateUtils.getRelativeTimeSpanString(atMs, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS).toString()

private fun changeIcon(kind: AdaptiveChangeKind): ImageVector = when (kind) {
    AdaptiveChangeKind.SOURCE_SLOWED -> Icons.Rounded.Schedule
    AdaptiveChangeKind.SOURCE_OFF -> Icons.Rounded.DoNotDisturbOn
    AdaptiveChangeKind.SOURCE_RETRY -> Icons.Rounded.Refresh
    AdaptiveChangeKind.SOURCE_RECOVERED -> Icons.Rounded.CheckCircle
    AdaptiveChangeKind.SOURCE_LAPSED, AdaptiveChangeKind.TUNING_LAPSED -> Icons.Rounded.Restore
    AdaptiveChangeKind.FAST_STREAM_STARTS -> Icons.Rounded.Bolt
    AdaptiveChangeKind.STREAM_CACHE_WARMING -> Icons.Rounded.WifiTethering
    AdaptiveChangeKind.SUGGESTION_APPLIED -> Icons.Rounded.AutoAwesome
}

@Composable
private fun changeContainer(kind: AdaptiveChangeKind): Color = when (kind) {
    AdaptiveChangeKind.SOURCE_OFF -> MaterialTheme.colorScheme.errorContainer
    AdaptiveChangeKind.FAST_STREAM_STARTS, AdaptiveChangeKind.SUGGESTION_APPLIED, AdaptiveChangeKind.STREAM_CACHE_WARMING ->
        MaterialTheme.colorScheme.tertiaryContainer
    else -> MaterialTheme.colorScheme.secondaryContainer
}
