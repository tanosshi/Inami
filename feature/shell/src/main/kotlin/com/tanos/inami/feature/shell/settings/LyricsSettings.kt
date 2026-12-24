package com.tanos.inami.feature.shell.settings

import com.tanos.inami.designsystem.health.LocalFeatureHealth
import com.tanos.inami.model.FeatureId
import com.tanos.inami.data.toggle
import com.tanos.inami.designsystem.component.InamiTooltip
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
    onOpenLyricsSources: () -> Unit,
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
    onOpenTranslation: () -> Unit,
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
                    shape = MaterialTheme.shapes.extraLargeIncreased,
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
    SettingsNavigationRow(
        icon = settingsIconFor("Lyrics look"),
        title = "Customize lyrics",
        subtitle = "Fonts, colours, spacing and motion",
        onClick = onOpenLyricsAppearance,
    )

    SettingsSubheader("Timing")
    SwitchRow(
        title = "Word-by-word lyrics",
        subtitle = "Highlight words as they're sung",
        checked = settings.wordSyncedLyrics,
        onCheckedChange = onWordSyncedLyricsChange,
    )

    val health = LocalFeatureHealth.current
    SettingsSubheader("Sources")
    LyricsSourceSelector(
        selected = settings.lyricsSource,
        onSelect = { source ->
            val online = source == LyricsSource.PREFER_LOCAL || source == LyricsSource.PREFER_ONLINE
            health.toggle(FeatureId.ONLINE_LYRICS, online) { onLyricsSourceChange(source) }
        },
    )
    SettingsFeatureLine(FeatureId.ONLINE_LYRICS)
    AnimatedVisibility(
        visible = settings.lyricsSource == LyricsSource.PREFER_LOCAL ||
            settings.lyricsSource == LyricsSource.PREFER_ONLINE,
        modifier = Modifier.settingsRole(SettingsItemRole.CARD_FILL),
        enter = fadeIn(motion.fadeThroughEnter()) + expandVertically(motion.spatial(), expandFrom = Alignment.Top),
        exit = fadeOut(motion.effects()) + shrinkVertically(motion.spatial(), shrinkTowards = Alignment.Top),
    ) {
        SettingsNavigationRow(
            icon = settingsIconFor("Lyrics sources"),
            title = "Lyrics sources",
            subtitle = "Which services Inami asks for lyrics",
            onClick = onOpenLyricsSources,
        )
    }

    SettingsSubheader("Translation")
    val network = settings.networking
    SettingsNavigationRow(
        icon = settingsCategoryIcon(SettingsCategory.TRANSLATION),
        title = SettingsCategory.TRANSLATION.title,
        subtitle = when {
            network.offlineMode -> "Off while offline mode is on"
            !network.translationsEnabled -> "Off"
            settings.autoTranslateLyrics -> "Translates lyrics by itself"
            else -> "Only when you ask"
        },
        onClick = onOpenTranslation,
    )
    SettingsFeatureLine(FeatureId.AUTO_TRANSLATE)

    SettingsSubheader("Floating lyrics")
    SwitchRow(
        title = "Floating lyrics",
        subtitle = "Lyrics over other apps",
        checked = settings.floatingLyricsEnabled,
        onCheckedChange = onFloatingLyricsChange,
        feature = FeatureId.FLOATING_LYRICS,
    )
    AnimatedVisibility(
        visible = settings.floatingLyricsEnabled,
        modifier = Modifier.settingsRole(SettingsItemRole.CARD_FILL),
        enter = fadeIn(motion.fadeThroughEnter()) + expandVertically(motion.spatial(), expandFrom = Alignment.Top),
        exit = fadeOut(motion.effects()) + shrinkVertically(motion.spatial(), shrinkTowards = Alignment.Top),
    ) {
        SettingsNavigationRow(
            icon = settingsIconFor("Customize floating lyrics"),
            title = "Customize floating lyrics",
            subtitle = "Position, text, lines and motion",
            onClick = onOpenFloatingLyricsCustomizer,
        )
    }

    SettingsSubheader("Search")
    SwitchRow(
        title = "Search by lyrics",
        subtitle = "Find songs by their words",
        checked = settings.searchByLyricsEnabled,
        onCheckedChange = onSearchByLyricsChange,
    )

    SettingsAdvancedSection(
        stateKey = "lyrics",
        titles = setOf(
            "Predictive word-by-word",
            "Timing offset",
            "Match similar file names",
            "Clean up lyrics",
            "Faster lyrics search",
            "Export synced lyrics",
        ),
    ) {
        SwitchRow(
            title = "Predictive word-by-word",
            subtitle = if (settings.wordSyncedLyrics) "Guess word timing for line-synced lyrics" else "Needs Word-by-word lyrics",
            checked = settings.predictiveWordLyrics && settings.wordSyncedLyrics,
            onCheckedChange = onPredictiveWordLyricsChange,
            enabled = settings.wordSyncedLyrics,
        )
        LyricsTimingOffsetRow(
            offsetMs = settings.lyricsTimingOffsetMs,
            onOffsetChange = onTimingOffsetChange,
        )
        SwitchRow(
            title = "Match similar file names",
            subtitle = if (settings.lyricsSource == LyricsSource.NONE) "Lyrics are off" else "Use .lrc and .txt files with similar names",
            checked = settings.lyricsLooseFileMatching,
            onCheckedChange = onLooseFileMatchingChange,
            enabled = settings.lyricsSource != LyricsSource.NONE,
        )
        SwitchRow(
            title = "Clean up lyrics",
            subtitle = "Remove credits and section markers",
            checked = settings.processLyrics,
            onCheckedChange = onProcessLyricsChange,
        )
        SwitchRow(
            title = "Faster lyrics search",
            subtitle = if (settings.searchByLyricsEnabled) "Index lyrics ahead of time; uses more storage" else "Needs Search by lyrics",
            checked = settings.lyricsPreIndexEnabled && settings.searchByLyricsEnabled,
            enabled = settings.searchByLyricsEnabled,
            onCheckedChange = onLyricsPreIndexChange,
        )
        AnimatedVisibility(visible = settings.lyricsPreIndexEnabled && settings.searchByLyricsEnabled) {
            LyricsIndexCard(
                state = lyricsIndexState,
                onStart = onStartLyricsIndex,
                onPause = onPauseLyricsIndex,
                onResume = onResumeLyricsIndex,
                onCancel = onCancelLyricsIndex,
                onClear = onClearLyricsIndex,
            )
        }
        val exporting = lyricsExportState is LyricsExportUiState.Exporting
        SettingsActionRow(
            title = "Export synced lyrics",
            subtitle = when (lyricsExportState) {
                LyricsExportUiState.Exporting -> "Exporting synced lyrics…"
                is LyricsExportUiState.Success -> lyricsExportState.message
                is LyricsExportUiState.Failed -> lyricsExportState.message
                LyricsExportUiState.Idle -> "Save as .lrc files"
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
            subtitle = "Shift lyrics earlier or later",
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
            AnimatedVisibility(visible = draft != 0, enter = fadeIn(InamiMotion.current.effects()), exit = fadeOut(InamiMotion.current.effects())) {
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
            InamiTooltip("Show lyrics later") {
                FilledTonalIconButton(
                    onClick = {
                        haptic.microDialPrecision()
                        commit(draft - LYRICS_TIMING_OFFSET_STEP_MS)
                    },
                    enabled = draft > -LYRICS_TIMING_OFFSET_LIMIT_MS,
                    shapes = IconButtonDefaults.shapes(),
                ) { Icon(Icons.Filled.Remove, contentDescription = "Show lyrics later") }
            }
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
            InamiTooltip("Show lyrics earlier") {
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
}

private fun timingOffsetLabel(offsetMs: Int): String {
    if (offsetMs == 0) return "In sync with the song"
    val seconds = String.format(Locale.ROOT, "%.2f", abs(offsetMs) / 1000f)
    return if (offsetMs > 0) "$seconds s earlier" else "$seconds s later"
}
