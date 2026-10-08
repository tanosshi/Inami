package com.tanos.inami.feature.shell.screens

import com.tanos.inami.common.userMessage

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.tanos.inami.data.MetadataRepository
import com.tanos.inami.data.MusicRepository
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.StreamingRepository
import com.tanos.inami.data.TrueSongRepository
import com.tanos.inami.data.TrueSongVerdict
import com.tanos.inami.data.metadata.MetadataInput
import com.tanos.inami.data.metadata.MetadataResult
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.ArtworkImage
import com.tanos.inami.designsystem.component.InamiTopBar
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.Song
import com.tanos.inami.model.SongSource
import com.tanos.inami.model.StreamSource
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject

data class SongPropertiesState(
    val title: String = "",
    val artist: String? = null,
    val album: String? = null,
    val artworkModel: Any? = null,
    val details: List<Pair<String, String>> = emptyList(),
    val enriched: MetadataResult? = null,
    val enrichedRows: List<Triple<String, String, String>> = emptyList(),
    val fetching: Boolean = false,
    val isLocalFile: Boolean = false,
    val selectiveEnriching: Boolean = false,
    val selectiveMessage: String? = null,
    val selectiveFailed: Boolean = false,
    val trueSongChecking: Boolean = false,
    val trueSongVerdict: TrueSongVerdict? = null,
    val trueSongMessage: String? = null,
    val resolvingOriginal: Boolean = false,
    val replacementSongId: Long? = null,
)

@HiltViewModel
class SongPropertiesViewModel @Inject constructor(
    private val musicRepository: MusicRepository,
    private val metadataRepository: MetadataRepository,
    private val streamingRepository: StreamingRepository,
    private val settingsRepository: SettingsRepository,
    private val trueSongRepository: TrueSongRepository,
) : ViewModel() {

    private val _state = MutableStateFlow(SongPropertiesState())
    val state: StateFlow<SongPropertiesState> = _state.asStateFlow()

    fun loadLocal(songId: Long) {
        viewModelScope.launch {
            val song = musicRepository.getSong(songId) ?: return@launch
            _state.value = SongPropertiesState(
                title = song.title,
                artist = song.artist,
                album = song.album,
                artworkModel = song.artworkUri,
                details = song.detailRows(),
                isLocalFile = song.source == SongSource.LOCAL,
            )
            runCatching { metadataRepository.observe(songId).first() }
                .getOrNull()
                ?.let { result ->
                    _state.value = _state.value.copy(
                        enriched = result,
                        enrichedRows = enrichedRows(song, result),
                    )
                }
        }
    }

    fun enrichLocal(songId: Long) {
        if (_state.value.selectiveEnriching) return
        viewModelScope.launch {
            val song = musicRepository.getSong(songId)
            if (song == null || song.source != SongSource.LOCAL) {
                _state.value = _state.value.copy(
                    selectiveMessage = "Metadata download is only available for local files",
                    selectiveFailed = true,
                )
                return@launch
            }
            val settings = settingsRepository.observeSettings().first()
            val options = settings.metadataEnricherOptions
            val hasCustomProvider = settings.customMetadataProviders.any { it.enabled }
            if (options.isEmpty() && !hasCustomProvider) {
                _state.value = _state.value.copy(
                    selectiveMessage = "Customize the metadata enricher before downloading metadata",
                    selectiveFailed = true,
                )
                return@launch
            }

            _state.value = _state.value.copy(
                selectiveEnriching = true,
                selectiveMessage = "Preparing metadata download…",
                selectiveFailed = false,
            )
            try {
                val (result, differences) = metadataRepository.enrich(
                    songId = song.id,
                    input = MetadataInput(
                        title = song.title,
                        artist = song.artist,
                        album = song.album,
                        durationMs = song.durationMs,
                        sourceUrl = song.streamSourceUrl,
                    ),
                    options = options,
                    onProgress = { _, step ->
                        _state.value = _state.value.copy(selectiveMessage = step)
                    },
                )
                val refreshed = musicRepository.getSong(songId) ?: song
                _state.value = _state.value.copy(
                    title = refreshed.title,
                    artist = refreshed.artist,
                    album = refreshed.album,
                    artworkModel = refreshed.artworkUri ?: result.artworkUrl,
                    details = refreshed.detailRows(),
                    enriched = result,
                    enrichedRows = enrichedRows(refreshed, result),
                    selectiveEnriching = false,
                    selectiveMessage = if (differences.isEmpty()) {
                        "Metadata is already up to date"
                    } else {
                        "Metadata downloaded"
                    },
                    selectiveFailed = false,
                )
            } catch (error: CancellationException) {
                throw error
            } catch (error: Throwable) {
                _state.value = _state.value.copy(
                    selectiveEnriching = false,
                    selectiveMessage = error.userMessage?.takeIf { it.isNotBlank() }
                        ?: "Metadata download failed",
                    selectiveFailed = true,
                )
            }
        }
    }

    fun checkTrueSong(songId: Long) {
        if (_state.value.trueSongChecking) return
        viewModelScope.launch {
            val song = musicRepository.getSong(songId) ?: return@launch
            _state.value = _state.value.copy(
                trueSongChecking = true,
                trueSongMessage = "Checking iTunes and YouTube Music…",
            )
            runCatching { trueSongRepository.check(song) }
                .onSuccess { check ->
                    val sources = check.referenceDurationsMs.keys.joinToString(" and ")
                    _state.value = _state.value.copy(
                        trueSongChecking = false,
                        trueSongVerdict = check.verdict,
                        trueSongMessage = when (check.verdict) {
                            TrueSongVerdict.TRUE -> "Verified against $sources"
                            TrueSongVerdict.FALSE -> "Duration does not match $sources"
                            TrueSongVerdict.UNAVAILABLE -> "No reliable online duration was found"
                        },
                    )
                }
                .onFailure { error ->
                    _state.value = _state.value.copy(
                        trueSongChecking = false,
                        trueSongVerdict = TrueSongVerdict.UNAVAILABLE,
                        trueSongMessage = error.userMessage ?: "Song check failed",
                    )
                }
        }
    }

    fun downloadOriginal(songId: Long) {
        if (_state.value.resolvingOriginal) return
        viewModelScope.launch {
            val song = musicRepository.getSong(songId) ?: return@launch
            _state.value = _state.value.copy(
                resolvingOriginal = true,
                trueSongMessage = "Preparing replacement…",
            )
            runCatching {
                trueSongRepository.resolve(song) { progress ->
                    _state.value = _state.value.copy(trueSongMessage = progress)
                }
            }.onSuccess { replacementId ->
                _state.value = _state.value.copy(
                    resolvingOriginal = false,
                    trueSongMessage = "Original downloaded and enriched",
                    replacementSongId = replacementId,
                )
            }.onFailure { error ->
                _state.value = _state.value.copy(
                    resolvingOriginal = false,
                    trueSongMessage = error.userMessage ?: "Original download failed",
                )
            }
        }
    }

    fun loadOnline(title: String, artist: String?, artworkUrl: String?, sourceUrl: String, durationMs: Long) {
        _state.value = SongPropertiesState(
            title = title,
            artist = artist,
            artworkModel = artworkUrl,
            details = buildList {
                if (durationMs > 0) add("Duration" to formatDurationMs(durationMs))
                add("Source" to sourceUrl)
                add("Type" to "Online stream")
            },
        )
        viewModelScope.launch {
            val settings = settingsRepository.observeSettings().first()
            if (settings.metadataEnricherOptions.isEmpty()) return@launch
            _state.value = _state.value.copy(fetching = true)
            val fetched = runCatching {
                streamingRepository.cleanTrackMetadata(
                    RemoteTrack(
                        sourceId = sourceUrl.substringAfter("watch?v=").substringBefore('&'),
                        sourceUrl = sourceUrl,
                        title = title,
                        artist = artist,
                        durationMs = durationMs,
                        thumbnailUrl = artworkUrl,
                        backend = StreamSource.NEWPIPE,
                    ),
                )
            }.getOrNull()
            _state.value = _state.value.copy(
                fetching = false,
                enrichedRows = fetched?.let { track ->
                    buildList {
                        if (track.title != title) add(Triple("Title", title, track.title))
                        val fetchedArtist = track.artist
                        if (fetchedArtist != null && fetchedArtist != artist) {
                            add(Triple("Artist", artist.orEmpty(), fetchedArtist))
                        }
                        if (track.thumbnailUrl != null && track.thumbnailUrl != artworkUrl) {
                            add(Triple("Cover", "Original", "Fetched"))
                        }
                    }
                }.orEmpty(),
            )
        }
    }
}

private fun Song.detailRows(): List<Pair<String, String>> = buildList {
    if (album.isNotBlank()) add("Album" to album)
    if (durationMs > 0) add("Duration" to formatDurationMs(durationMs))
    if (trackNumber > 0) add("Track number" to trackNumber.toString())
    if (discNumber > 0) add("Disc" to discNumber.toString())
    if (year > 0) add("Year" to year.toString())
    if (genres.isNotEmpty()) add("Genres" to genres.joinToString(", "))
    mimeType?.let { add("Format" to it) }
    bitrate?.takeIf { it > 0 }?.let { add("Bitrate" to "${it / 1000} kbps") }
    sampleRate?.takeIf { it > 0 }?.let { add("Sample rate" to sampleRateLabel(it, mimeType)) }
    if (sizeBytes > 0) add("File size" to formatBytes(sizeBytes))
    trackGainDb?.let { add("Track gain" to "${"%.2f".format(it)} dB") }
    albumGainDb?.let { add("Album gain" to "${"%.2f".format(it)} dB") }
    streamSourceBackend?.let { add("Stream backend" to it.name) }
    add("Path" to (streamSourceUrl ?: sourceUri))
}

private fun formatBytes(bytes: Long): String = when {
    bytes >= 1_073_741_824 -> "%.2f GB".format(bytes / 1_073_741_824.0)
    bytes >= 1_048_576 -> "%.1f MB".format(bytes / 1_048_576.0)
    bytes >= 1_024 -> "%.0f KB".format(bytes / 1_024.0)
    else -> "$bytes B"
}

private fun enrichedRows(song: Song, result: MetadataResult): List<Triple<String, String, String>> = buildList {
    result.title?.takeIf { it.isNotBlank() }?.let { add(Triple("Title", song.title, it)) }
    result.artist?.takeIf { it.isNotBlank() }?.let { add(Triple("Artist", song.artist, it)) }
    result.album?.takeIf { it.isNotBlank() }?.let { add(Triple("Album", song.album, it)) }
    result.releaseDate?.takeIf { it.isNotBlank() }?.let {
        add(Triple("Release date", song.year.takeIf { y -> y > 0 }?.toString().orEmpty(), it))
    }
    if (result.genres.isNotEmpty()) {
        add(Triple("Genres", song.genres.joinToString(", "), result.genres.joinToString(", ")))
    }
    if (!result.lyrics.isNullOrBlank()) add(Triple("Lyrics", "Not embedded", "Fetched"))
    if (!result.artworkUrl.isNullOrBlank()) add(Triple("Cover", "Original", "Fetched"))
    if (result.sources.isNotEmpty()) add(Triple("Sources", "", result.sources.joinToString(", ")))
}

private fun formatDurationMs(durationMs: Long): String {
    val totalSec = durationMs / 1_000
    val minutes = totalSec / 60
    val seconds = totalSec % 60
    return "%d:%02d".format(minutes, seconds)
}

@Composable
fun SongPropertiesScreen(
    songId: Long?,
    onlineTitle: String? = null,
    onlineArtist: String? = null,
    onlineArtworkUrl: String? = null,
    onlineSourceUrl: String? = null,
    onlineDurationMs: Long = 0L,
    onNavigateUp: () -> Unit,
    onOpenReplacement: (Long) -> Unit = {},
    modifier: Modifier = Modifier,
    viewModel: SongPropertiesViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val haptic = LocalHapticController.current
    LaunchedEffect(songId, onlineSourceUrl) {
        when {
            songId != null -> viewModel.loadLocal(songId)
            onlineSourceUrl != null -> viewModel.loadOnline(
                title = onlineTitle.orEmpty(),
                artist = onlineArtist,
                artworkUrl = onlineArtworkUrl,
                sourceUrl = onlineSourceUrl,
                durationMs = onlineDurationMs,
            )
        }
    }
    LaunchedEffect(state.replacementSongId) {
        state.replacementSongId?.let(onOpenReplacement)
    }

    Scaffold(
        modifier = modifier,
        topBar = {
            InamiTopBar(
                title = "Song properties",
                onNavigateUp = onNavigateUp,
                actions = {
                    if (state.isLocalFile && songId != null) {
                        IconButton(
                            onClick = {
                                haptic.quickClick()
                                viewModel.enrichLocal(songId)
                            },
                            enabled = !state.selectiveEnriching,
                            shapes = IconButtonDefaults.shapes(),
                        ) {
                            if (state.selectiveEnriching) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(22.dp),
                                    strokeWidth = 2.dp,
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Filled.Download,
                                    contentDescription = "Download metadata",
                                )
                            }
                        }
                    }
                },
            )
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier.padding(innerPadding).fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "hero") {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(28.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        ArtworkImage(
                            model = state.artworkModel,
                            contentDescription = null,
                            modifier = Modifier.size(88.dp),
                            shape = RoundedCornerShape(16.dp),
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                state.title,
                                style = MaterialTheme.typography.titleLarge,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            state.artist?.takeIf { it.isNotBlank() }?.let {
                                Text(it, style = MaterialTheme.typography.bodyMedium)
                            }
                            state.album?.takeIf { it.isNotBlank() }?.let {
                                Text(
                                    it,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }
            state.artist?.takeIf { it.isNotBlank() }?.let { artist ->
                item(key = "lastfm-track") {
                    com.tanos.inami.feature.library.lastfm.LastFmTrackCard(artist = artist, title = state.title, inset = 0.dp)
                }
            }
            if (state.isLocalFile && songId != null) {
                item(key = "true-song-check") {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            when (state.trueSongVerdict) {
                                TrueSongVerdict.TRUE -> Icon(
                                    imageVector = Icons.Filled.Check,
                                    contentDescription = "True song",
                                    tint = Color(0xFF2E7D32),
                                )
                                TrueSongVerdict.FALSE -> Icon(
                                    imageVector = Icons.Filled.Close,
                                    contentDescription = "Untrue song",
                                    tint = MaterialTheme.colorScheme.error,
                                )
                                else -> Unit
                            }
                            OutlinedButton(
                                onClick = {
                                    haptic.quickClick()
                                    if (state.trueSongVerdict == TrueSongVerdict.FALSE) {
                                        viewModel.downloadOriginal(songId)
                                    } else {
                                        viewModel.checkTrueSong(songId)
                                    }
                                },
                                enabled = !state.trueSongChecking && !state.resolvingOriginal,
                                modifier = Modifier.weight(1f),
                                shapes = ButtonDefaults.shapes(),
                            ) {
                                if (state.trueSongChecking || state.resolvingOriginal) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(18.dp),
                                        strokeWidth = 2.dp,
                                    )
                                } else {
                                    Text(
                                        if (state.trueSongVerdict == TrueSongVerdict.FALSE) {
                                            "Download Original"
                                        } else {
                                            "Check true song"
                                        },
                                    )
                                }
                            }
                        }
                        state.trueSongMessage?.let { message ->
                            Text(
                                text = message,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
            state.selectiveMessage?.let { message ->
                item(key = "selective-enrichment-status") {
                    Text(
                        text = message,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (state.selectiveFailed) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                }
            }
            if (state.details.isNotEmpty()) {
                item(key = "details-header") {
                    Text("Details", style = MaterialTheme.typography.titleMedium)
                }
                items(state.details.size, key = { "detail_$it" }) { index ->
                    val (label, value) = state.details[index]
                    PropertyRow(label = label, value = value)
                }
            }
            if (state.fetching) {
                item(key = "fetching") {
                    Text(
                        "Fetching enriched data…",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (state.enrichedRows.isNotEmpty()) {
                item(key = "enriched-header") {
                    Column {
                        HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                        Text("Enriched data", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "What the metadata enricher found compared to the original.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                items(state.enrichedRows.size, key = { "enriched_$it" }) { index ->
                    val (label, old, new) = state.enrichedRows[index]
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Text(label, style = MaterialTheme.typography.labelLarge)
                        if (old.isNotBlank() && old != new) {
                            Text(
                                old,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textDecoration = androidx.compose.ui.text.style.TextDecoration.LineThrough,
                            )
                        }
                        Text(new, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
    }
}

@Composable
private fun PropertyRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            value,
            style = MaterialTheme.typography.bodyMedium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = 24.dp).weight(1f, fill = false),
        )
    }
}

private fun sampleRateLabel(sampleRate: Int, mimeType: String?): String {
    val dsd = mimeType?.lowercase()?.let { "dsf" in it || "dff" in it || "dsd" in it } == true || sampleRate > 1_000_000
    if (!dsd) return "${"%.1f".format(sampleRate / 1000.0)} kHz"
    val multiple = if (sampleRate % 44_100 == 0) sampleRate / 44_100 else sampleRate / 48_000
    return "DSD$multiple · ${"%.4f".format(sampleRate / 1_000_000.0)} MHz"
}
