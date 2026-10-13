package com.tanos.inami.feature.shell.settings

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.tanos.inami.data.IndexState
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.LYRICS_TIMING_OFFSET_LIMIT_MS
import com.tanos.inami.model.LYRICS_TIMING_OFFSET_STEP_MS
import com.tanos.inami.model.LyricsLook
import com.tanos.inami.model.LyricsSource
import com.tanos.inami.model.normalizeLyricsTimingOffsetMs
import com.tanos.inami.model.playerLyricsFontScale
import java.util.Locale
import kotlin.math.abs

@Composable
internal fun LyricsSettingsContent(
    settings: AppSettings,
    lyricsExportState: LyricsExportUiState,
    canCancelLyricsExport: Boolean,
    lyricsIndexState: IndexState,
    onOpenLyricsAppearance: () -> Unit,
    onLyricsLookChange: (LyricsLook) -> Unit,
    onTimingOffsetChange: (Int) -> Unit,
    onWordSyncedLyricsChange: (Boolean) -> Unit,
    onPredictiveWordLyricsChange: (Boolean) -> Unit,
    onLyricsSourceChange: (LyricsSource) -> Unit,
    onOpenLyricsProviders: () -> Unit,
    onLooseFileMatchingChange: (Boolean) -> Unit,
    onProcessLyricsChange: (Boolean) -> Unit,
    onFloatingLyricsChange: (Boolean) -> Unit,
    onOpenFloatingLyricsCustomizer: () -> Unit,
    onSearchByLyricsChange: (Boolean) -> Unit,
    onLyricsPreIndexChange: (Boolean) -> Unit,
    onStartLyricsIndex: () -> Unit,
    onPauseLyricsIndex: () -> Unit,
    onResumeLyricsIndex: () -> Unit,
    onCancelLyricsIndex: () -> Unit,
    onClearLyricsIndex: () -> Unit,
    onExportSyncedLyrics: () -> Unit,
    onCancelLyricsExport: () -> Unit,
) {
    val haptic = LocalHapticController.current
    val motion = InamiMotion.current

    SettingsSubheader("Appearance")
    Column(Modifier.fillMaxWidth()) {
        SettingsTitleRow(
            title = "Lyrics look",
            subtitle = settings.lyricsLook.description,
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(top = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            LyricsLook.entries.forEach { option ->
                FilterChip(
                    shape = RoundedCornerShape(32.dp),
                    selected = settings.lyricsLook == option,
                    onClick = {
                        if (settings.lyricsLook != option) {
                            haptic.quickClick()
                            onLyricsLookChange(option)
                        }
                    },
                    label = { Text(option.label) },
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        LyricsLivePreview(
            look = settings.lyricsLook,
            style = settings.lyricsStyle,
            fontScale = playerLyricsFontScale(settings.playerLyricsFontScalePercent),
            modifier = Modifier
                .fillMaxWidth()
                .height(220.dp)
                .clip(MaterialTheme.shapes.large),
            onClick = {
                haptic.quickClick()
                onOpenLyricsAppearance()
            },
        )
    }
    SettingsActionRow(
        title = "Customize lyrics look",
        subtitle = "Text, colours, background, position, motion and blur.",
        actionLabel = "Customize",
        onClick = onOpenLyricsAppearance,
        icon = settingsIconFor("Lyrics look"),
    )

    SettingsSubheader("Timing")
    SwitchRow(
        title = "Word-by-word lyrics",
        subtitle = "Highlight each word as it's sung when the lyrics include word timing.",
        checked = settings.wordSyncedLyrics,
        onCheckedChange = onWordSyncedLyricsChange,
    )
    SwitchRow(
        title = "Predictive word-by-word",
        subtitle = if (settings.wordSyncedLyrics) {
            "Estimate word timing for lyrics that only sync by line. Timing is approximate."
        } else {
            "Turn on word-by-word lyrics to use predicted word timing."
        },
        checked = settings.predictiveWordLyrics && settings.wordSyncedLyrics,
        onCheckedChange = onPredictiveWordLyricsChange,
        enabled = settings.wordSyncedLyrics,
    )
    LyricsTimingOffsetRow(
        offsetMs = settings.lyricsTimingOffsetMs,
        onOffsetChange = onTimingOffsetChange,
    )

    SettingsSubheader("Sources")
    LyricsSourceSelector(
        selected = settings.lyricsSource,
        onSelect = onLyricsSourceChange,
    )
    AnimatedVisibility(
        visible = settings.lyricsSource == LyricsSource.PREFER_LOCAL ||
            settings.lyricsSource == LyricsSource.PREFER_ONLINE,
        enter = fadeIn(motion.fadeThroughEnter()) + expandVertically(motion.spatial(), expandFrom = Alignment.Top),
        exit = fadeOut(motion.effects()) + shrinkVertically(motion.spatial(), shrinkTowards = Alignment.Top),
    ) {
        SettingsActionRow(
            title = "Lyrics providers",
            subtitle = "Choose the built-in and custom providers used to fetch online lyrics.",
            actionLabel = "Change",
            onClick = onOpenLyricsProviders,
        )
    }
    SwitchRow(
        title = "Match similar file names",
        subtitle = if (settings.lyricsSource == LyricsSource.NONE) {
            "Lyrics are turned off."
        } else {
            "Use .lrc or .txt files named like the song, such as \"Title - Artist\" or \"Title (Lyrics)\"."
        },
        checked = settings.lyricsLooseFileMatching,
        onCheckedChange = onLooseFileMatchingChange,
        enabled = settings.lyricsSource != LyricsSource.NONE,
    )
    SwitchRow(
        title = "Process lyrics",
        subtitle = "Clean up lyrics by removing credit lines and section markers.",
        checked = settings.processLyrics,
        onCheckedChange = onProcessLyricsChange,
    )

    SettingsSubheader("Floating lyrics")
    SwitchRow(
        title = "Floating lyrics",
        subtitle = "Show synced lyrics in an overlay window.",
        checked = settings.floatingLyricsEnabled,
        onCheckedChange = onFloatingLyricsChange,
    )
    AnimatedVisibility(
        visible = settings.floatingLyricsEnabled,
        enter = fadeIn(motion.fadeThroughEnter()) + expandVertically(motion.spatial(), expandFrom = Alignment.Top),
        exit = fadeOut(motion.effects()) + shrinkVertically(motion.spatial(), shrinkTowards = Alignment.Top),
    ) {
        SettingsActionRow(
            title = "Customize floating lyrics",
            subtitle = "Background, font, colors, size, radius, padding, lock, line count",
            actionLabel = "Customize",
            onClick = onOpenFloatingLyricsCustomizer,
        )
    }

    SettingsSubheader("Search & export")
    SwitchRow(
        title = "Search by lyrics",
        subtitle = "Search through cached lyrics to find songs by their words",
        checked = settings.searchByLyricsEnabled,
        onCheckedChange = onSearchByLyricsChange,
    )
    AnimatedVisibility(
        visible = settings.searchByLyricsEnabled,
        enter = fadeIn(motion.fadeThroughEnter()) + expandVertically(motion.spatial(), expandFrom = Alignment.Top),
        exit = fadeOut(motion.effects()) + shrinkVertically(motion.spatial(), shrinkTowards = Alignment.Top),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            SwitchRow(
                title = "Pre-index lyrics",
                subtitle = "Build a search index for faster lyrics search (uses more storage)",
                checked = settings.lyricsPreIndexEnabled,
                onCheckedChange = onLyricsPreIndexChange,
            )
            AnimatedVisibility(visible = settings.lyricsPreIndexEnabled) {
                LyricsIndexCard(
                    state = lyricsIndexState,
                    onStart = onStartLyricsIndex,
                    onPause = onPauseLyricsIndex,
                    onResume = onResumeLyricsIndex,
                    onCancel = onCancelLyricsIndex,
                    onClear = onClearLyricsIndex,
                )
            }
        }
    }
    val exporting = lyricsExportState is LyricsExportUiState.Exporting
    SettingsActionRow(
        title = "Export synced lyrics",
        subtitle = when (lyricsExportState) {
            LyricsExportUiState.Exporting -> "Exporting synced lyrics…"
            is LyricsExportUiState.Success -> lyricsExportState.message
            is LyricsExportUiState.Failed -> lyricsExportState.message
            LyricsExportUiState.Idle -> "Save synced lyrics as .lrc files in a folder you choose."
        },
        subtitleColor = when (lyricsExportState) {
            is LyricsExportUiState.Success -> MaterialTheme.colorScheme.primary
            is LyricsExportUiState.Failed -> MaterialTheme.colorScheme.error
            else -> MaterialTheme.colorScheme.onSurfaceVariant
        },
        actionLabel = if (exporting) "Cancel" else "Export",
        onClick = if (exporting) onCancelLyricsExport else onExportSyncedLyrics,
        enabled = !exporting || canCancelLyricsExport,
        busy = exporting,
    )
}

@Composable
private fun LyricsTimingOffsetRow(offsetMs: Int, onOffsetChange: (Int) -> Unit) {
    val haptic = LocalHapticController.current
    var draft by remember(offsetMs) { mutableIntStateOf(offsetMs) }
    fun commit(value: Int) {
        val normalized = normalizeLyricsTimingOffsetMs(value)
        draft = normalized
        if (normalized != offsetMs) onOffsetChange(normalized)
    }
    Column(Modifier.fillMaxWidth()) {
        SettingsTitleRow(
            title = "Timing offset",
            subtitle = "Shift synced lyrics when they run ahead of or behind the song.",
        )
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = timingOffsetLabel(draft),
                style = MaterialTheme.typography.labelLarge,
                color = if (draft == 0) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary,
                modifier = Modifier.weight(1f),
            )
            AnimatedVisibility(visible = draft != 0, enter = fadeIn(), exit = fadeOut()) {
                TextButton(
                    onClick = {
                        haptic.quickClick()
                        commit(0)
                    },
                    shapes = ButtonDefaults.shapes(),
                ) { Text("Reset") }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilledTonalIconButton(
                onClick = {
                    haptic.microDialPrecision()
                    commit(draft - LYRICS_TIMING_OFFSET_STEP_MS)
                },
                enabled = draft > -LYRICS_TIMING_OFFSET_LIMIT_MS,
                shapes = IconButtonDefaults.shapes(),
            ) { Icon(Icons.Filled.Remove, contentDescription = "Show lyrics later") }
            Slider(
                value = draft.toFloat(),
                onValueChange = { raw ->
                    val snapped = normalizeLyricsTimingOffsetMs(raw.toInt())
                    if (snapped != draft) {
                        haptic.infiniteScrollTick()
                        draft = snapped
                    }
                },
                onValueChangeFinished = { commit(draft) },
                valueRange = -LYRICS_TIMING_OFFSET_LIMIT_MS.toFloat()..LYRICS_TIMING_OFFSET_LIMIT_MS.toFloat(),
                modifier = Modifier
                    .weight(1f)
                    .semantics {
                        contentDescription = "Timing offset"
                        stateDescription = timingOffsetLabel(draft)
                    },
            )
            FilledTonalIconButton(
                onClick = {
                    haptic.microDialPrecision()
                    commit(draft + LYRICS_TIMING_OFFSET_STEP_MS)
                },
                enabled = draft < LYRICS_TIMING_OFFSET_LIMIT_MS,
                shapes = IconButtonDefaults.shapes(),
            ) { Icon(Icons.Filled.Add, contentDescription = "Show lyrics earlier") }
        }
    }
}

private fun timingOffsetLabel(offsetMs: Int): String {
    if (offsetMs == 0) return "In sync with the song"
    val seconds = String.format(Locale.ROOT, "%.2f", abs(offsetMs) / 1000f)
    return if (offsetMs > 0) "$seconds s earlier" else "$seconds s later"
}
