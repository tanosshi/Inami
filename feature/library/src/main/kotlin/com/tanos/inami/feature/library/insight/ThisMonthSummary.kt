package com.tanos.inami.feature.library.insight

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.tanos.inami.data.MusicInsightRepository
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.tabularFigures
import com.tanos.inami.designsystem.theme.cardShapes
import com.tanos.inami.model.InsightRange
import com.tanos.inami.model.ListeningInsight
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn

/** What this phone counted this month, for people without a Last.fm account. */
sealed interface ThisMonth {
    data object Loading : ThisMonth

    /** The listening stats are switched off, so nothing is counted. */
    data object Off : ThisMonth

    data object Failed : ThisMonth

    data class Counted(val insight: ListeningInsight) : ThisMonth
}

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class ThisMonthViewModel @Inject constructor(
    repository: MusicInsightRepository,
    settings: SettingsRepository,
) : ViewModel() {
    val state: StateFlow<ThisMonth> = combine(
        settings.observeSettings().map { it.telemetryEnabled }.distinctUntilChanged(),
        repository.observeChanges(),
    ) { counting, _ -> counting }
        .mapLatest { counting ->
            if (!counting) return@mapLatest ThisMonth.Off
            try {
                ThisMonth.Counted(repository.insight(InsightRange.MONTH))
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                ThisMonth.Failed
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ThisMonth.Loading)
}

/** The profile without an account: this month on this phone, then the offer to sign in. */
@Composable
fun SignedOutProfile(onSignIn: () -> Unit, modifier: Modifier = Modifier, viewModel: ThisMonthViewModel = hiltViewModel()) {
    val month by viewModel.state.collectAsStateWithLifecycle()
    SignedOutProfileContent(month, onSignIn, modifier)
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun SignedOutProfileContent(month: ThisMonth, onSignIn: () -> Unit, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(20.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(56.dp).background(MaterialTheme.colorScheme.secondaryContainer, MaterialShapes.Cookie9Sided.toShape()),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Rounded.Headphones, contentDescription = null, tint = MaterialTheme.colorScheme.onSecondaryContainer)
            }
            Column(Modifier.weight(1f)) {
                Text("This month", style = MaterialTheme.typography.titleLargeEmphasized, modifier = Modifier.semantics { heading() })
                Text(
                    "Counted on this phone, no account needed",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        AnimatedContent(
            targetState = month,
            contentKey = { it::class },
            transitionSpec = InamiMotion.current.crossfade(),
            label = "thisMonth",
        ) { shown ->
            when (shown) {
                ThisMonth.Loading -> Box(Modifier.fillMaxWidth().height(112.dp), contentAlignment = Alignment.Center) {
                    LoadingIndicator(Modifier.size(48.dp))
                }
                ThisMonth.Off -> Hint("Listening stats are off. You can turn them on in Settings › Help & diagnostics.")
                ThisMonth.Failed -> Hint("Your stats can't be read right now. Open Insights to try again.")
                is ThisMonth.Counted ->
                    if (shown.insight.isEmpty) Hint("Play a song and your month shows up here.") else Figures(shown.insight)
            }
        }
        Surface(
            shape = cardShapes.largeIncreased,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                Modifier.padding(16.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Last.fm", style = MaterialTheme.typography.titleMediumEmphasized)
                    Text(
                        "Keeps your history in an account, whatever phone you use",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                val haptic = LocalHapticController.current
                Button(onClick = { haptic.quickClick(); onSignIn() }, shapes = ButtonDefaults.shapes()) { Text("Sign in", maxLines = 1) }
            }
        }
    }
}

@Composable
private fun Hint(text: String) {
    Text(text, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun Figures(insight: ListeningInsight) {
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        val spoken = "${InsightFormat.duration(insight.totals.listenedMs)} listened this month"
        Text(
            durationFigure(insight.totals.listenedMs),
            style = MaterialTheme.typography.displayMediumEmphasized.tabularFigures(),
            modifier = Modifier.clearAndSetSemantics { contentDescription = spoken },
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Figure(insight.totals.songs, if (insight.totals.songs == 1) "song" else "songs", Modifier.weight(1f))
            Figure(insight.totals.artists, if (insight.totals.artists == 1) "artist" else "artists", Modifier.weight(1f))
            Figure(insight.activeDays, if (insight.activeDays == 1) "day with music" else "days with music", Modifier.weight(1f))
        }
        insight.songs.firstOrNull()?.let { song ->
            Text(
                "Most played: ${song.title} by ${song.artist}",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun Figure(value: Int, label: String, modifier: Modifier) {
    Column(modifier.semantics(mergeDescendants = true) {}) {
        Text(InsightFormat.count(value), style = MaterialTheme.typography.titleLargeEmphasized.tabularFigures())
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
