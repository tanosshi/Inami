package com.tanos.inami.feature.shell.settings

import android.content.ClipData
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.designsystem.component.scrollTopFade
import com.tanos.inami.feature.shell.R
import com.tanos.inami.model.RecommendationAnalysis
import java.util.Locale
import com.tanos.inami.designsystem.LocalHapticController
import kotlinx.coroutines.launch

@Composable
fun RecommendationAnalysisRoute(
    contentPadding: PaddingValues = PaddingValues(0.dp),
    viewModel: RecommendationAnalysisViewModel = hiltViewModel(),
) {
    val haptic = LocalHapticController.current
    val input by viewModel.input.collectAsStateWithLifecycle()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    val loading = state is RecommendationAnalysisUiState.Loading

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(contentPadding)
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        OutlinedTextField(
            value = input,
            onValueChange = { viewModel.input.value = it },
            label = { Text(stringResource(R.string.settings_song_name_or_youtube_url)) },
            placeholder = { Text(stringResource(R.string.settings_song_name_music_youtube_com_youtube_com)) },
            singleLine = true,
            enabled = !loading,
            modifier = Modifier.fillMaxWidth(),
        )
        Button(
            onClick = { haptic.quickClick(); viewModel.analyze() },
            enabled = input.isNotBlank() && !loading,
            modifier = Modifier.fillMaxWidth(),
            shapes = ButtonDefaults.shapes(),
        ) { Text(stringResource(R.string.settings_analyse_recommendations)) }
        if (loading) LinearWavyProgressIndicator(modifier = Modifier.fillMaxWidth())

        when (val current = state) {
            RecommendationAnalysisUiState.Idle -> Text(
                stringResource(R.string.settings_no_analysis_run),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            RecommendationAnalysisUiState.Loading -> Text(stringResource(R.string.settings_running_real_recommendation_pipeline))
            is RecommendationAnalysisUiState.Failed -> {
                Text(current.message, color = MaterialTheme.colorScheme.error)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { haptic.quickClick(); viewModel.analyze() }, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.shell_run_again)) }
                    OutlinedButton(onClick = { haptic.quickClick(); viewModel.clear() }, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.settings_clear)) }
                }
            }
            is RecommendationAnalysisUiState.Ready -> {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            haptic.quickClick()
                            val report = current.analysis.toDiagnosticText()
                            scope.launch { clipboard.setClipEntry(ClipEntry(ClipData.newPlainText("recommendation analysis", report))) }
                        },
                        shapes = ButtonDefaults.shapes(),
                    ) { Text(stringResource(R.string.settings_copy_results)) }
                    OutlinedButton(onClick = { haptic.quickClick(); viewModel.analyze() }, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.shell_run_again)) }
                    OutlinedButton(onClick = { haptic.quickClick(); viewModel.clear() }, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.settings_clear)) }
                }
                AnalysisResults(
                    analysis = current.analysis,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun AnalysisResults(analysis: RecommendationAnalysis, modifier: Modifier = Modifier) {
    val listState = rememberLazyListState()
    LazyColumn(
        modifier = modifier.fillMaxWidth().scrollTopFade(listState),
        state = listState,
        contentPadding = PaddingValues(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            AnalysisCard(
                title = stringResource(R.string.settings_pipeline_summary),
                lines = listOf(
                    "Seed: ${analysis.seed.title} — ${analysis.seed.artist}",
                    "Video ID: ${analysis.seed.videoId.orEmpty()}",
                    "Seed resolution: ${if (analysis.seedResolvedFromSearch) "music search" else "parsed URL"}",
                    "Mode: ${analysis.mode?.name ?: "UNAVAILABLE"}",
                    "YouTube Music: ${analysis.youtubeMode.name}",
                    "Last.fm refinement: ${analysis.lastFmRefinementUsed} (${analysis.lastFmMode.name})",
                    "NewPipe fallback: ${analysis.newPipeFallbackUsed}",
                    "Requests: ${analysis.requestCount}",
                    "Total time: ${analysis.totalAnalysisTimeMs} ms",
                ),
            )
        }
        item { Text(stringResource(R.string.settings_ordered_recommendations, analysis.results.size), style = MaterialTheme.typography.titleMedium) }
        items(analysis.results, key = { "${it.finalRank}:${it.videoId}" }) { item ->
            AnalysisCard(
                title = "${item.finalRank}. ${item.title}",
                lines = listOf(
                    item.artist,
                    "Video ID: ${item.videoId}",
                    "Provider rank: ${item.providerRank} · Final rank: ${item.finalRank}",
                    "Score adjustment: ${String.format(Locale.ROOT, "%+.3f", item.scoreAdjustment)}",
                ),
            )
        }
        item { HorizontalDivider() }
        item { Text(stringResource(R.string.settings_duplicate_or_rejected_items, analysis.rejectedItems.size), style = MaterialTheme.typography.titleMedium) }
        items(analysis.rejectedItems, key = { "${it.providerRank}:${it.videoId}:${it.reason}" }) { item ->
            AnalysisCard(
                title = item.title.ifBlank { stringResource(R.string.settings_missing_title) },
                lines = listOf(
                    item.artist.ifBlank { stringResource(R.string.settings_unknown_artist) },
                    "Video ID: ${item.videoId.ifBlank { "Missing" }}",
                    "Provider rank: ${item.providerRank} · Rejected: ${item.reason.name}",
                ),
            )
        }
        item { HorizontalDivider() }
        item { Text(stringResource(R.string.settings_provider_errors, analysis.providerErrors.size), style = MaterialTheme.typography.titleMedium) }
        items(analysis.providerErrors, key = { "${it.provider}:${it.failure}" }) { error ->
            Text(
                "${error.provider.name}: ${error.failure.name}",
                color = MaterialTheme.colorScheme.error,
                fontFamily = FontFamily.Monospace,
            )
        }
    }
}

@Composable
private fun AnalysisCard(title: String, lines: List<String>) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            lines.forEach { line ->
                Text(
                    line,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
