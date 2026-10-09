package com.tanos.inami.feature.shell.settings

import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import com.tanos.inami.common.userMessage

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.tanos.inami.data.MusicRepository
import com.tanos.inami.data.TrueSongCheck
import com.tanos.inami.data.TrueSongRepository
import com.tanos.inami.data.TrueSongVerdict
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.ArtworkImage
import com.tanos.inami.designsystem.component.InamiTopBar
import com.tanos.inami.designsystem.component.scrollTopFade
import com.tanos.inami.model.Song
import com.tanos.inami.model.SongSource
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject

data class UntrueSong(val song: Song, val check: TrueSongCheck)

data class TrueSongsState(
    val scanning: Boolean = false,
    val resolving: Boolean = false,
    val scanned: Int = 0,
    val total: Int = 0,
    val untrueSongs: List<UntrueSong> = emptyList(),
    val scanComplete: Boolean = false,
    val message: String? = null,
)

@HiltViewModel
class TrueSongsViewModel @Inject constructor(
    private val musicRepository: MusicRepository,
    private val trueSongRepository: TrueSongRepository,
) : ViewModel() {
    private val _state = MutableStateFlow(TrueSongsState())
    val state: StateFlow<TrueSongsState> = _state.asStateFlow()

    fun scan() {
        if (_state.value.scanning || _state.value.resolving) return
        viewModelScope.launch {
            val songs = musicRepository.observeSongs().first().filter { it.source == SongSource.LOCAL }
            _state.value = TrueSongsState(scanning = true, total = songs.size)
            try {
                val untrue = buildList {
                    songs.forEachIndexed { index, song ->
                        _state.value = _state.value.copy(scanned = index, message = "Checking ${song.title}")
                        val check = trueSongRepository.check(song)
                        if (check.verdict == TrueSongVerdict.FALSE) add(UntrueSong(song, check))
                    }
                }
                _state.value = _state.value.copy(
                    scanning = false,
                    scanned = songs.size,
                    untrueSongs = untrue,
                    scanComplete = true,
                    message = if (untrue.isEmpty()) "All checked songs match online sources" else "${untrue.size} untrue songs found",
                )
            } catch (error: CancellationException) {
                throw error
            } catch (error: Throwable) {
                _state.value = _state.value.copy(scanning = false, message = error.userMessage ?: "Scan failed")
            }
        }
    }

    fun resolveAll() {
        if (_state.value.scanning || _state.value.resolving || _state.value.untrueSongs.isEmpty()) return
        viewModelScope.launch {
            _state.value = _state.value.copy(resolving = true)
            try {
                val pending = _state.value.untrueSongs.toMutableList()
                pending.toList().forEach { item ->
                    trueSongRepository.resolve(item.song) { progress ->
                        _state.value = _state.value.copy(message = progress)
                    }
                    pending.remove(item)
                    _state.value = _state.value.copy(untrueSongs = pending.toList())
                }
                _state.value = _state.value.copy(resolving = false, message = "All replacements downloaded and enriched")
            } catch (error: CancellationException) {
                throw error
            } catch (error: Throwable) {
                _state.value = _state.value.copy(resolving = false, message = error.userMessage ?: "Resolve failed")
            }
        }
    }
}

@Composable
fun TrueSongsScreen(
    onNavigateUp: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: TrueSongsViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val haptic = LocalHapticController.current
    Scaffold(
        modifier = modifier,
        topBar = { InamiTopBar(title = "True songs", onNavigateUp = onNavigateUp) },
    ) { innerPadding ->
        TrueSongsContent(
            state = state,
            onScan = {
                haptic.quickClick()
                viewModel.scan()
            },
            onResolve = {
                haptic.quickClick()
                viewModel.resolveAll()
            },
            modifier = Modifier.fillMaxSize().padding(innerPadding),
        )
    }
}

@Composable
private fun TrueSongsContent(
    state: TrueSongsState,
    onScan: () -> Unit,
    onResolve: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val gridState = rememberLazyGridState()
    LazyVerticalGrid(
        columns = GridCells.Adaptive(320.dp),
        modifier = modifier.scrollTopFade(gridState),
        state = gridState,
        contentPadding = PaddingValues(16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            TrueSongsHero(
                state = state,
                onScan = onScan,
                modifier = Modifier.trueSongsFullSpan(),
            )
        }
        state.message?.let { message ->
            item(span = { GridItemSpan(maxLineSpan) }) {
                Surface(
                    modifier = Modifier.trueSongsFullSpan().animateContentSize(),
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                ) {
                    Text(
                        message,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
        }
        if (state.scanComplete && state.untrueSongs.isEmpty() && !state.scanning) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Card(
                    modifier = Modifier.trueSongsFullSpan(),
                    shape = RoundedCornerShape(24.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                    ),
                ) {
                    Row(
                        modifier = Modifier.padding(20.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        Icon(
                            Icons.Filled.CheckCircle,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                        )
                        Column {
                            Text("Your library looks genuine", style = MaterialTheme.typography.titleMedium)
                            Text(
                                "Every checked local song matched an online duration.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                            )
                        }
                    }
                }
            }
        }
        items(items = state.untrueSongs, key = { it.song.id }) { item ->
            UntrueSongCard(item)
        }
        if (state.scanComplete && state.untrueSongs.isNotEmpty()) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Button(
                    onClick = onResolve,
                    enabled = !state.resolving,
                    modifier = Modifier.trueSongsFullSpan(),
                    shapes = ButtonDefaults.shapes(),
                ) {
                    if (state.resolving) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(Icons.Filled.AutoFixHigh, contentDescription = null)
                    }
                    Spacer(Modifier.size(8.dp))
                    Text(if (state.resolving) "Resolving…" else "Resolve ${state.untrueSongs.size} songs")
                }
            }
        }
    }
}

@Composable
private fun TrueSongsHero(
    state: TrueSongsState,
    onScan: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val phase = state.phase
    val containerColor by animateColorAsState(
        targetValue = when (phase) {
            TrueSongsPhase.READY -> MaterialTheme.colorScheme.secondaryContainer
            TrueSongsPhase.SCANNING -> MaterialTheme.colorScheme.tertiaryContainer
            TrueSongsPhase.FOUND -> MaterialTheme.colorScheme.errorContainer
            TrueSongsPhase.CLEAR -> MaterialTheme.colorScheme.primaryContainer
            TrueSongsPhase.RESOLVING -> MaterialTheme.colorScheme.primaryContainer
        },
        label = "True songs hero color",
    )
    Card(
        modifier = modifier.animateContentSize(animationSpec = spring()),
        shape = RoundedCornerShape(30.dp),
        colors = CardDefaults.cardColors(containerColor = containerColor),
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Surface(
                    modifier = Modifier.size(52.dp),
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.7f),
                ) {
                    Icon(
                        imageVector = when (phase) {
                            TrueSongsPhase.READY -> Icons.Filled.Search
                            TrueSongsPhase.SCANNING -> Icons.Filled.Search
                            TrueSongsPhase.FOUND -> Icons.Filled.Warning
                            TrueSongsPhase.CLEAR -> Icons.Filled.CheckCircle
                            TrueSongsPhase.RESOLVING -> Icons.Filled.AutoFixHigh
                        },
                        contentDescription = null,
                        modifier = Modifier.padding(13.dp),
                    )
                }
                AnimatedContent(
                    targetState = phase,
                    transitionSpec = {
                        (fadeIn() + scaleIn(initialScale = 0.96f)) togetherWith
                            (fadeOut() + scaleOut(targetScale = 0.96f))
                    },
                    label = "True songs phase",
                ) { currentPhase ->
                    Column {
                        Text(
                            text = when (currentPhase) {
                                TrueSongsPhase.READY -> "Check your local library"
                                TrueSongsPhase.SCANNING -> "Comparing song durations"
                                TrueSongsPhase.FOUND -> "Possible mismatches found"
                                TrueSongsPhase.CLEAR -> "Everything matches"
                                TrueSongsPhase.RESOLVING -> "Replacing mismatched songs"
                            },
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = when (currentPhase) {
                                TrueSongsPhase.READY -> "Compare local tracks with iTunes and YouTube Music."
                                TrueSongsPhase.SCANNING -> "Only duration mismatches will appear below."
                                TrueSongsPhase.FOUND -> "Review the differences, then resolve them together."
                                TrueSongsPhase.CLEAR -> "No suspicious duration differences were found."
                                TrueSongsPhase.RESOLVING -> "Downloads and metadata enrichment are running."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                TrueSongsMetric(
                    label = "Checked",
                    value = if (state.total > 0) "${state.scanned}/${state.total}" else "—",
                    modifier = Modifier.weight(1f),
                )
                TrueSongsMetric(
                    label = "Mismatches",
                    value = state.untrueSongs.size.toString(),
                    modifier = Modifier.weight(1f),
                )
            }
            if (state.scanning) {
                LinearProgressIndicator(
                    progress = { if (state.total == 0) 0f else state.scanned.toFloat() / state.total },
                    modifier = Modifier.fillMaxWidth(),
                )
            } else if (state.resolving) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
            OutlinedButton(
                onClick = onScan,
                enabled = !state.scanning && !state.resolving,
                modifier = Modifier.fillMaxWidth(),
                shapes = ButtonDefaults.shapes(),
            ) {
                Icon(Icons.Filled.Search, contentDescription = null)
                Spacer(Modifier.size(8.dp))
                Text(if (state.scanComplete) "Scan again" else "Scan for untrue songs")
            }
        }
    }
}

@Composable
private fun TrueSongsMetric(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.64f),
    ) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
            Text(label, style = MaterialTheme.typography.labelMedium)
            Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun UntrueSongCard(item: UntrueSong) {
    val localDuration = item.check.localDurationMs
    val closestReference = item.check.referenceDurationsMs.values.minByOrNull {
        kotlin.math.abs(it - localDuration)
    }
    val difference = closestReference?.let { kotlin.math.abs(it - localDuration) }
    Card(
        modifier = Modifier.fillMaxWidth().animateContentSize(animationSpec = spring()),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            ArtworkImage(
                model = item.song.artworkUri,
                contentDescription = null,
                modifier = Modifier.size(64.dp),
                shape = RoundedCornerShape(16.dp),
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    item.song.title,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    item.song.artist,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                difference?.let {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.errorContainer,
                    ) {
                        Text(
                            "${formatTrueSongDuration(it)} difference",
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                        )
                    }
                }
                Text(
                    "Local ${formatTrueSongDuration(localDuration)} · " +
                        item.check.referenceDurationsMs.entries.joinToString(" · ") {
                            "${it.key} ${formatTrueSongDuration(it.value)}"
                        },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

private enum class TrueSongsPhase { READY, SCANNING, FOUND, CLEAR, RESOLVING }

private val TrueSongsState.phase: TrueSongsPhase
    get() = when {
        resolving -> TrueSongsPhase.RESOLVING
        scanning -> TrueSongsPhase.SCANNING
        !scanComplete -> TrueSongsPhase.READY
        untrueSongs.isEmpty() -> TrueSongsPhase.CLEAR
        else -> TrueSongsPhase.FOUND
    }

private fun Modifier.trueSongsFullSpan(): Modifier =
    fillMaxWidth()
        .wrapContentWidth(Alignment.CenterHorizontally)
        .widthIn(max = 840.dp)
        .fillMaxWidth()

private fun formatTrueSongDuration(durationMs: Long): String {
    val totalSeconds = (durationMs / 1_000L).coerceAtLeast(0)
    val minutes = totalSeconds / 60
    val seconds = totalSeconds % 60
    return if (minutes == 0L) "${seconds}s" else "${minutes}m ${seconds}s"
}
