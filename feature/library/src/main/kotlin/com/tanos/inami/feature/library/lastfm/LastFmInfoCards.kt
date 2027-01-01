package com.tanos.inami.feature.library.lastfm

import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.onClick
import java.net.URLEncoder
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.ArtworkImage
import com.tanos.inami.designsystem.theme.badgeShape
import com.tanos.inami.designsystem.theme.cardShapes
import com.tanos.inami.model.LastFmSimilarArtist
import com.tanos.inami.provider.DistributionChannel
import com.tanos.inami.provider.ui.LocalProviders
import java.text.NumberFormat
import java.util.Locale
import kotlinx.coroutines.flow.collectLatest

private sealed interface Lookup<out T> {
    data object Loading : Lookup<Nothing>
    data class Ready<T>(val value: T?) : Lookup<T>
}

@Composable
private fun <T> rememberLookup(
    viewModel: LastFmInfoViewModel,
    vararg keys: Any,
    fetch: suspend () -> T?,
): State<Lookup<T>> = produceState<Lookup<T>>(Lookup.Ready(null), viewModel, *keys) {
    viewModel.allowed.collectLatest { allowed ->
        if (!allowed) {
            value = Lookup.Ready(null)
            return@collectLatest
        }
        if (value !is Lookup.Ready || (value as Lookup.Ready).value == null) value = Lookup.Loading
        value = Lookup.Ready(fetch())
    }
}

@Composable
fun LastFmArtistCard(
    artist: String,
    onOpenArtist: (String) -> Unit,
    modifier: Modifier = Modifier,
    inset: Dp = 16.dp,
    viewModel: LastFmInfoViewModel = hiltViewModel(),
) {
    val lookup by rememberLookup(viewModel, artist) { viewModel.artist(artist) }
    LastFmCardFrame(lookup, modifier, inset) { info ->
        StatLine(listeners = info.listeners, plays = info.playCount, yours = info.userPlayCount)
        Tags(info.tags)
        info.bio?.let { ExpandableText(it) }
        val providers = LocalProviders.current
        if (info.similar.isNotEmpty() && providers.channel != DistributionChannel.PLAY) {
            Text("Similar artists", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 4.dp))
            val similar by remember(info.similar) { viewModel.similarWithPhotos(info.similar) }
                .collectAsStateWithLifecycle(initialValue = info.similar)
            SimilarArtists(similar, onOpenArtist)
        }
        info.url?.let { OpenOnLastFm(it) }
    }
}

@Composable
fun LastFmAlbumCard(
    artist: String,
    album: String,
    modifier: Modifier = Modifier,
    inset: Dp = 16.dp,
    viewModel: LastFmInfoViewModel = hiltViewModel(),
) {
    val lookup by rememberLookup(viewModel, artist, album) { viewModel.album(artist, album) }
    LastFmCardFrame(lookup, modifier, inset) { info ->
        StatLine(listeners = info.listeners, plays = info.playCount, yours = info.userPlayCount)
        Tags(info.tags)
        info.summary?.let { ExpandableText(it) }
        info.url?.let { OpenOnLastFm(it) }
    }
}

@Composable
fun LastFmTrackCard(
    artist: String,
    title: String,
    modifier: Modifier = Modifier,
    inset: Dp = 16.dp,
    viewModel: LastFmInfoViewModel = hiltViewModel(),
) {
    val lookup by rememberLookup(viewModel, artist, title) { viewModel.track(artist, title) }
    LastFmCardFrame(lookup, modifier, inset) { info ->
        if (info.loved) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Favorite, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(6.dp))
                Text("Loved on Last.fm", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            }
        }
        StatLine(listeners = info.listeners, plays = info.playCount, yours = info.userPlayCount)
        Tags(info.tags)
        info.summary?.let { ExpandableText(it) }
        info.url?.let { OpenOnLastFm(it) }
    }
}

@Composable
private fun <T> LastFmCardFrame(lookup: Lookup<T>, modifier: Modifier, inset: Dp, content: @Composable (T) -> Unit) {
    AnimatedContent(
        targetState = lookup,
        transitionSpec = InamiMotion.current.crossfade(),
        contentKey = { it is Lookup.Ready },
        label = "lastFmCard",
        modifier = modifier,
    ) { state ->
        when (state) {
            Lookup.Loading -> Surface(
                modifier = Modifier.fillMaxWidth().padding(horizontal = inset, vertical = 8.dp),
                shape = cardShapes.extraLarge,
                color = MaterialTheme.colorScheme.surfaceContainer,
            ) {
                Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    CardHeader()
                    Box(Modifier.width(200.dp).height(12.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHighest))
                    Box(Modifier.width(140.dp).height(12.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHighest))
                }
            }
            is Lookup.Ready -> state.value?.let { value ->
                Surface(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = inset, vertical = 8.dp),
                    shape = cardShapes.extraLarge,
                    color = MaterialTheme.colorScheme.surfaceContainer,
                ) {
                    Column(
                        Modifier.padding(20.dp).animateContentSize(InamiMotion.current.spatial()),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        CardHeader()
                        content(value)
                    }
                }
            } ?: Spacer(Modifier.height(0.dp))
        }
    }
}

@Composable
private fun CardHeader() {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(28.dp).clip(badgeShape).background(MaterialTheme.colorScheme.primary), contentAlignment = Alignment.Center) {
            Text("as", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onPrimary)
        }
        Spacer(Modifier.width(10.dp))
        Column {
            Text("On Last.fm", style = MaterialTheme.typography.titleMediumEmphasized)
            Text(
                "Powered by AudioScrobbler",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun StatLine(listeners: Long?, plays: Long?, yours: Long?) {
    val format = remember { android.icu.text.CompactDecimalFormat.getInstance(Locale.getDefault(), android.icu.text.CompactDecimalFormat.CompactStyle.SHORT) }
    Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
        listeners?.let { Stat(format.format(it), "listeners") }
        plays?.let { Stat(format.format(it), "scrobbles") }
        yours?.let { Stat(NumberFormat.getIntegerInstance().format(it), "your plays", emphasized = true) }
    }
}

@Composable
private fun Stat(value: String, label: String, emphasized: Boolean = false) {
    Column {
        Text(
            value,
            style = MaterialTheme.typography.titleLargeEmphasized,
            color = if (emphasized) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
        )
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

private fun lastFmTagUrl(tag: String): String = "https://www.last.fm/tag/" + URLEncoder.encode(tag, "UTF-8")

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Tags(tags: List<String>) {
    if (tags.isEmpty()) return
    val uriHandler = LocalUriHandler.current
    val haptic = LocalHapticController.current
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        tags.forEach { tag ->
            SuggestionChip(
                onClick = {
                    haptic.quickClick()
                    runCatching { uriHandler.openUri(lastFmTagUrl(tag)) }
                },
                label = { Text(tag) },
                modifier = Modifier.semantics { onClick(label = "Open this tag on Last.fm", action = null) },
            )
        }
    }
}

@Composable
private fun ExpandableText(text: String) {
    var expanded by rememberSaveable(text) { mutableStateOf(false) }
    val haptic = LocalHapticController.current
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = if (expanded) Int.MAX_VALUE else 4,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.clickable {
            haptic.quickClick()
            expanded = !expanded
        },
    )
}

@Composable
private fun SimilarArtists(artists: List<LastFmSimilarArtist>, onOpenArtist: (String) -> Unit) {
    val haptic = LocalHapticController.current
    LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp), contentPadding = PaddingValues(end = 4.dp)) {
        items(artists, key = { it.name }) { artist ->
            val interaction = remember { MutableInteractionSource() }
            Column(
                // The ripple sits on the round photo: clipping the whole tile would cut the name at its corners.
                Modifier.width(84.dp).clickable(interactionSource = interaction, indication = null, role = Role.Button) {
                    haptic.quickClick()
                    onOpenArtist(artist.name)
                },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                ArtworkImage(
                    model = artist.imageUrl,
                    contentDescription = null,
                    modifier = Modifier.size(72.dp).clip(CircleShape).indication(interaction, LocalIndication.current),
                    shape = CircleShape,
                    fallbackIcon = {
                        Box(
                            Modifier.fillMaxSize().background(MaterialTheme.colorScheme.secondaryContainer),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(Icons.Filled.Person, null, Modifier.size(32.dp), tint = MaterialTheme.colorScheme.onSecondaryContainer)
                        }
                    },
                )
                Text(
                    artist.name,
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 2,
                    minLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
        }
    }
}

@Composable
private fun OpenOnLastFm(url: String) {
    val uriHandler = LocalUriHandler.current
    TextButton(onClick = { runCatching { uriHandler.openUri(url) } }) {
        Text("Open on Last.fm")
        Spacer(Modifier.width(6.dp))
        Icon(Icons.AutoMirrored.Filled.OpenInNew, null, Modifier.size(16.dp))
    }
}
