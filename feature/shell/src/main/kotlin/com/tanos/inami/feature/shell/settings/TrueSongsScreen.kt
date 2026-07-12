package com.tanos.inami.feature.shell.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.tanos.inami.data.MusicRepository
import com.tanos.inami.data.TrueSongCheck
import com.tanos.inami.data.TrueSongRepository
import com.tanos.inami.data.TrueSongVerdict
import com.tanos.inami.designsystem.component.ArtworkImage
import com.tanos.inami.designsystem.component.InamiTopBar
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
                _state.value = _state.value.copy(scanning = false, message = error.message ?: "Scan failed")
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
                _state.value = _state.value.copy(resolving = false, message = error.message ?: "Resolve failed")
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
    Scaffold(
        modifier = modifier,
        topBar = { InamiTopBar(title = "True songs", onNavigateUp = onNavigateUp) },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(innerPadding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Text(
                    "Compare local song lengths with iTunes and YouTube Music. Only mismatches are shown.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            item {
                OutlinedButton(
                    onClick = viewModel::scan,
                    enabled = !state.scanning && !state.resolving,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    if (state.scanning) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        Text("  ${state.scanned}/${state.total}")
                    } else {
                        Text("Scan for untrue songs")
                    }
                }
            }
            state.message?.let { message ->
                item { Text(message, style = MaterialTheme.typography.bodySmall) }
            }
            items(state.untrueSongs, key = { it.song.id }) { item ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    ArtworkImage(
                        model = item.song.artworkUri,
                        contentDescription = null,
                        modifier = Modifier.size(52.dp),
                        shape = RoundedCornerShape(10.dp),
                    )
                    Column(Modifier.weight(1f)) {
                        Text(item.song.title, style = MaterialTheme.typography.titleSmall)
                        Text(item.song.artist, style = MaterialTheme.typography.bodySmall)
                        Text(
                            "Local ${item.check.localDurationMs / 1_000}s · " +
                                item.check.referenceDurationsMs.entries.joinToString { "${it.key} ${it.value / 1_000}s" },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }
            if (state.scanComplete && state.untrueSongs.isNotEmpty()) {
                item {
                    Button(
                        onClick = viewModel::resolveAll,
                        enabled = !state.resolving,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        if (state.resolving) CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        Text(if (state.resolving) "  Resolving…" else "Resolve songs")
                    }
                }
            }
        }
    }
}
