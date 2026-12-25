package com.tanos.inami.feature.shell.uipresets

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.tanos.inami.data.PlayerController
import com.tanos.inami.data.RecommendationRepository
import com.tanos.inami.data.StreamingRepository
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.ArtworkImage
import com.tanos.inami.designsystem.component.ModalBottomSheet
import com.tanos.inami.designsystem.component.rememberModalBottomSheetState
import com.tanos.inami.model.RecommendationCandidate
import com.tanos.inami.model.RecommendationFailure
import com.tanos.inami.model.RecommendationProviderResult
import com.tanos.inami.model.RecommendationSeed
import com.tanos.inami.model.Song
import com.tanos.inami.model.SongSource
import com.tanos.inami.playback.freshmix.FreshMixSeedPicker
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

@Immutable
sealed interface RelatedUi {
    data object Loading : RelatedUi
    data class Ready(val items: List<RecommendationCandidate>, val queued: Map<String, Boolean> = emptyMap()) : RelatedUi
    data object Empty : RelatedUi
    data class Failed(val message: String, val offline: Boolean) : RelatedUi
}

@HiltViewModel
class ClassicRelatedViewModel @Inject constructor(
    private val recommendations: RecommendationRepository,
    private val playerController: PlayerController,
    private val seedPicker: FreshMixSeedPicker,
    streamingRepository: StreamingRepository,
) : ViewModel() {

    val available: Boolean = streamingRepository.isAvailable

    private val _state = MutableStateFlow<RelatedUi>(RelatedUi.Loading)
    val state: StateFlow<RelatedUi> = _state.asStateFlow()

    private var loadedFor: Song? = null
    private var job: Job? = null

    fun load(song: Song) {
        if (song.id == loadedFor?.id && _state.value !is RelatedUi.Failed) return
        loadedFor = song
        job?.cancel()
        job = viewModelScope.launch {
            _state.value = RelatedUi.Loading
            _state.value = try {
                when (val result = recommendations.relatedTracks(song.seed(), RELATED_LIMIT)) {
                    is RecommendationProviderResult.Success ->
                        result.page.candidates.takeIf { it.isNotEmpty() }?.let { RelatedUi.Ready(it) } ?: RelatedUi.Empty
                    is RecommendationProviderResult.Failure -> result.reason.toUi()
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                RelatedUi.Failed("Couldn't load related songs", offline = false)
            }
        }
    }

    fun retry() {
        val song = loadedFor ?: return
        loadedFor = null
        load(song)
    }

    /** [next] true plays it after the current song, false adds it to the end of the queue. */
    fun queue(item: RecommendationCandidate, next: Boolean) {
        playerController.insertRadioItem(item, next)
        _state.update { current ->
            if (current is RelatedUi.Ready) current.copy(queued = current.queued + (item.remoteId to next)) else current
        }
    }

    private suspend fun Song.seed(): RecommendationSeed =
        if (source == SongSource.STREAM) {
            RecommendationSeed(
                videoId = null,
                title = title,
                artist = artist,
                album = album.takeIf { it.isNotBlank() },
                sourceUrl = streamSourceUrl,
            )
        } else {
            seedPicker.radioSeed(this)
        }

    private fun RecommendationFailure.toUi(): RelatedUi = when (this) {
        RecommendationFailure.EMPTY, RecommendationFailure.UNAVAILABLE -> RelatedUi.Empty
        RecommendationFailure.OFFLINE -> RelatedUi.Failed("You're offline", offline = true)
        RecommendationFailure.TIMEOUT -> RelatedUi.Failed("That took too long", offline = false)
        RecommendationFailure.RATE_LIMITED -> RelatedUi.Failed("Too many requests right now, try again soon", offline = false)
        RecommendationFailure.AUTHENTICATION_EXPIRED,
        RecommendationFailure.PARSE_CHANGED,
        -> RelatedUi.Failed("Couldn't load related songs", offline = false)
    }

    private companion object {
        const val RELATED_LIMIT = 25
    }
}

@Composable
internal fun ClassicRelatedSheet(
    song: Song,
    onDismiss: () -> Unit,
    viewModel: ClassicRelatedViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LaunchedEffect(song.id) { viewModel.load(song) }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(Modifier.fillMaxWidth().fillMaxHeight(0.88f)) {
            Text(
                text = "Related",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(start = 24.dp, end = 24.dp, bottom = 4.dp),
            )
            Text(
                text = "Like ${song.title}",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 24.dp, end = 24.dp, bottom = 12.dp),
            )
            AnimatedContent(
                targetState = state,
                contentKey = { it::class },
                transitionSpec = { fadeIn() togetherWith fadeOut() },
                modifier = Modifier.fillMaxWidth().weight(1f),
                label = "classicRelated",
            ) { ui ->
                when (ui) {
                    RelatedUi.Loading -> RelatedMessage(content = { LoadingIndicator(Modifier.size(48.dp)) })
                    RelatedUi.Empty -> RelatedMessage(
                        icon = { Icon(Icons.Rounded.MusicNote, null, Modifier.size(40.dp)) },
                        text = "No related songs found for this one",
                    )
                    is RelatedUi.Failed -> RelatedMessage(
                        icon = {
                            Icon(
                                if (ui.offline) Icons.Rounded.CloudOff else Icons.Rounded.MusicNote,
                                contentDescription = null,
                                modifier = Modifier.size(40.dp),
                            )
                        },
                        text = ui.message,
                        onRetry = viewModel::retry,
                    )
                    is RelatedUi.Ready -> RelatedList(ui, onQueue = viewModel::queue)
                }
            }
        }
    }
}

@Composable
private fun RelatedMessage(
    icon: (@Composable () -> Unit)? = null,
    text: String? = null,
    onRetry: (() -> Unit)? = null,
    content: (@Composable () -> Unit)? = null,
) {
    val haptic = LocalHapticController.current
    Column(
        modifier = Modifier.fillMaxWidth().padding(24.dp).navigationBarsPadding(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
    ) {
        Spacer(Modifier.height(48.dp))
        content?.invoke()
        icon?.let { Box(Modifier.size(56.dp), contentAlignment = Alignment.Center) { it() } }
        text?.let {
            Text(
                it,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
        onRetry?.let { retry ->
            FilledTonalButton(onClick = { haptic.quickClick(); retry() }, shapes = ButtonDefaults.shapes()) {
                Text("Try again")
            }
        }
    }
}

@Composable
private fun RelatedList(state: RelatedUi.Ready, onQueue: (RecommendationCandidate, Boolean) -> Unit) {
    val haptic = LocalHapticController.current
    LazyColumn(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 24.dp),
    ) {
        items(state.items, key = RecommendationCandidate::remoteId) { item ->
            val queued = state.queued[item.remoteId]
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 2.dp)
                    .clickable(enabled = queued == null) { haptic.quickClick(); onQueue(item, true) }
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ArtworkImage(
                    model = item.artworkUrl,
                    contentDescription = null,
                    modifier = Modifier.size(52.dp),
                    shape = RoundedCornerShape(10.dp),
                )
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        item.title,
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        when (queued) {
                            true -> "Playing next"
                            false -> "Added to queue"
                            null -> item.artists.joinToString().ifBlank { "Unknown artist" }
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (queued != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Crossfade(targetState = queued != null, label = "relatedQueued") { done ->
                    if (done) {
                        Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                            Icon(Icons.Rounded.Check, contentDescription = "Queued", tint = MaterialTheme.colorScheme.primary)
                        }
                    } else {
                        Row {
                            IconButton(onClick = { haptic.quickClick(); onQueue(item, true) }) {
                                Icon(Icons.AutoMirrored.Rounded.PlaylistPlay, contentDescription = "Play next")
                            }
                            IconButton(onClick = { haptic.quickClick(); onQueue(item, false) }) {
                                Icon(Icons.AutoMirrored.Rounded.PlaylistAdd, contentDescription = "Add to queue")
                            }
                        }
                    }
                }
            }
        }
    }
}
