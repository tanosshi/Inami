package com.tanos.inami.feature.player

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.component.InamiRowText
import com.tanos.inami.designsystem.component.InamiSheet
import com.tanos.inami.designsystem.component.SegmentedListDefaults
import com.tanos.inami.designsystem.component.SegmentedListItem
import com.tanos.inami.designsystem.theme.cardShapes
import com.tanos.inami.model.LyricsSourceAttempt
import com.tanos.inami.model.LyricsSourceReport
import com.tanos.inami.model.LyricsSourceState
import com.tanos.inami.model.Song

/** What every lyrics source said about [song], live while they are still being asked. */
@Composable
internal fun LyricsSourcesSheet(song: Song?, report: LyricsSourceReport?, onDismiss: () -> Unit) {
    InamiSheet(
        title = "Lyric sources",
        subtitle = song?.let { listOf(it.title, it.artist).filter(String::isNotBlank).joinToString(" · ") },
        onDismiss = onDismiss,
    ) {
        val rows = report.sourceRows()
        LyricsSearchStatus(report)
        if (rows.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(SegmentedListDefaults.Gap)) {
                rows.forEachIndexed { index, attempt ->
                    LyricsSourceRow(attempt, inUse = attempt.source == report?.chosen, index = index, count = rows.size)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun LyricsSearchStatus(report: LyricsSourceReport?) {
    val searching = report == null || report.searching
    Surface(
        shape = cardShapes.extraLarge,
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                AnimatedContent(searching, transitionSpec = InamiMotion.current.crossfade(), label = "lyricsSearchState") { busy ->
                    if (busy) {
                        LoadingIndicator(Modifier.size(48.dp), color = MaterialTheme.colorScheme.onPrimaryContainer)
                    } else {
                        Icon(
                            if (report?.chosen == null) Icons.Rounded.SearchOff else Icons.Rounded.Lyrics,
                            contentDescription = null,
                            modifier = Modifier.size(32.dp),
                        )
                    }
                }
            }
            Column(Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite }) {
                Text(report.headline(), style = MaterialTheme.typography.titleLargeEmphasized)
                Text(report.explanation(), style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun LyricsSourceRow(attempt: LyricsSourceAttempt, inUse: Boolean, index: Int, count: Int) {
    val colors = MaterialTheme.colorScheme
    val ink = if (inUse) colors.onSecondaryContainer else colors.onSurface
    SegmentedListItem(
        index = index,
        count = count,
        containerColor = if (inUse) colors.secondaryContainer else colors.surfaceContainerHigh,
    ) {
        InamiRowText(
            title = attempt.source,
            detail = attempt.outcome(inUse),
            color = ink,
            detailColor = if (inUse) ink else colors.onSurfaceVariant,
        )
        when {
            attempt.state == LyricsSourceState.CHECKING -> LoadingIndicator(Modifier.size(32.dp))
            inUse -> Icon(Icons.Rounded.Check, contentDescription = null, tint = ink)
        }
    }
}

/** The lyrics on screen can come from a place that was not part of the search, such as an earlier one. */
internal fun LyricsSourceReport?.sourceRows(): List<LyricsSourceAttempt> {
    if (this == null) return emptyList()
    val used = chosen ?: return attempts
    if (attempts.any { it.source == used }) return attempts
    return listOf(LyricsSourceAttempt(used, matched = true, accuracyPercent = 100)) + attempts
}

internal fun LyricsSourceReport?.headline(): String = when {
    this == null || searching -> if (this?.chosen == null) "Looking for lyrics" else "Looking for better lyrics"
    chosen != null -> "Lyrics found"
    attempts.isEmpty() -> "No sources to ask"
    attempts.any { it.state == LyricsSourceState.NO_ANSWER } -> "No lyrics so far"
    else -> "No lyrics found"
}

internal fun LyricsSourceReport?.explanation(): String {
    if (this == null || (searching && attempts.isEmpty())) return "Checking this phone first"
    if (searching) {
        val done = attempts.count { it.state != LyricsSourceState.CHECKING }
        return "$done of ${attempts.size} sources checked"
    }
    val silent = attempts.count { it.state == LyricsSourceState.NO_ANSWER }
    return when {
        chosen != null -> "From $chosen"
        attempts.isEmpty() -> "Lyrics are turned off, or this library has none for this song"
        silent > 0 -> "$silent of ${attempts.size} sources didn't answer. Check your connection"
        else -> "None of the sources has this song"
    }
}

internal fun LyricsSourceAttempt.outcome(inUse: Boolean): String {
    val match = if (accuracyPercent in 1..99) " · $accuracyPercent% match" else ""
    return when {
        inUse -> "In use$match"
        state == LyricsSourceState.CHECKING -> "Checking…"
        state == LyricsSourceState.NO_ANSWER -> "Didn't answer"
        state == LyricsSourceState.SKIPPED -> "Not needed, others were faster"
        state == LyricsSourceState.ASKED_RECENTLY -> "Had nothing lately, asked again in a few days"
        accuracyPercent == 0 -> "Nothing found"
        accuracyPercent <= CloseMatchPercent -> "Too different$match"
        else -> "Also found$match"
    }
}

/** Titles that agree less than this are treated as another song. */
private const val CloseMatchPercent = 60
