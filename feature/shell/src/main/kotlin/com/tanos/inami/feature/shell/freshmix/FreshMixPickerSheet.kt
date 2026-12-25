package com.tanos.inami.feature.shell.freshmix

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.ArtworkImage
import com.tanos.inami.designsystem.component.InamiArtworkShapes
import com.tanos.inami.designsystem.component.InamiTooltip
import com.tanos.inami.designsystem.component.ModalBottomSheet
import com.tanos.inami.designsystem.component.rememberModalBottomSheetState
import com.tanos.inami.designsystem.theme.cardShapes
import com.tanos.inami.designsystem.theme.partShape
import com.tanos.inami.model.CornerPart
import com.tanos.inami.model.FreshMixChoice
import com.tanos.inami.model.FreshMixPrompt
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.Song
import kotlinx.coroutines.launch

/**
 * Asks which song the user wants more of, then stays open while the radio is built. Closing it mid-build keeps the
 * build going; the chip carries on showing its progress.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun FreshMixPickerSheet(
    onDismiss: () -> Unit,
    viewModel: FreshMixPickerViewModel = hiltViewModel(),
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticController.current
    val prompt by viewModel.prompt.collectAsStateWithLifecycle()
    val currentOnDismiss by rememberUpdatedState(onDismiss)
    val close: () -> Unit = {
        scope.launch { sheetState.hide() }.invokeOnCompletion { currentOnDismiss() }
    }

    LaunchedEffect(viewModel) { viewModel.open() }
    var wasBuilding by remember { mutableStateOf(prompt is FreshMixPrompt.Starting) }
    LaunchedEffect(prompt) {
        when (prompt) {
            is FreshMixPrompt.Starting -> wasBuilding = true
            FreshMixPrompt.Hidden -> if (wasBuilding) {
                haptic.successPulse()
                close()
            }
            is FreshMixPrompt.Failed -> wasBuilding = false
            is FreshMixPrompt.Offer -> Unit
        }
    }

    ModalBottomSheet(
        onDismissRequest = {
            if (prompt is FreshMixPrompt.Failed) viewModel.dismiss()
            onDismiss()
        },
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        val motion = InamiMotion.current
        AnimatedContent(
            targetState = when (prompt) {
                is FreshMixPrompt.Starting -> PickerStage.Building
                is FreshMixPrompt.Failed -> PickerStage.Failed
                else -> PickerStage.Picking
            },
            transitionSpec = {
                (fadeIn(motion.effects()) + scaleIn(motion.spatial(), initialScale = 0.94f)) togetherWith fadeOut(motion.fastEffects())
            },
            label = "freshMixStage",
        ) { stage ->
            when (stage) {
                PickerStage.Picking -> PickingContent(viewModel)
                PickerStage.Building -> BuildingContent(
                    prompt = prompt as? FreshMixPrompt.Starting ?: FreshMixPrompt.Starting(),
                    onCancel = {
                        haptic.quickClick()
                        wasBuilding = false
                        viewModel.cancel()
                    },
                    onHide = close,
                )
                PickerStage.Failed -> FailedContent(
                    message = (prompt as? FreshMixPrompt.Failed)?.message.orEmpty(),
                    onRetry = {
                        haptic.quickClick()
                        viewModel.dismiss()
                    },
                    onClose = {
                        viewModel.dismiss()
                        close()
                    },
                )
            }
        }
    }
}

private enum class PickerStage { Picking, Building, Failed }

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun PickingContent(viewModel: FreshMixPickerViewModel) {
    val query by viewModel.query.collectAsStateWithLifecycle()
    val results by viewModel.results.collectAsStateWithLifecycle()
    val suggestions by viewModel.suggestions.collectAsStateWithLifecycle()
    val haptic = LocalHapticController.current
    val focus = LocalFocusManager.current
    val pick: (FreshMixChoice) -> Unit = { choice ->
        haptic.quickClick()
        focus.clearFocus()
        viewModel.start(choice)
    }
    val searching = query.trim().length >= 2

    Column(Modifier.fillMaxWidth().imePadding()) {
        Row(
            modifier = Modifier.padding(horizontal = 24.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .background(MaterialTheme.colorScheme.tertiaryContainer, MaterialShapes.Cookie9Sided.toShape()),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Rounded.AutoAwesome,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onTertiaryContainer,
                    modifier = Modifier.size(28.dp),
                )
            }
            Column(Modifier.weight(1f)) {
                Text("What do you want more of?", style = MaterialTheme.typography.headlineSmallEmphasized)
                Text(
                    "Pick a song or type one in. A radio is built around it before it plays.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Spacer(Modifier.size(20.dp))
        TextField(
            value = query,
            onValueChange = viewModel::onQueryChange,
            placeholder = { Text("Song or artist") },
            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
            trailingIcon = {
                AnimatedVisibility(visible = query.isNotEmpty(), enter = fadeIn(InamiMotion.current.effects()), exit = fadeOut(InamiMotion.current.effects())) {
                    InamiTooltip("Clear search") {
                        IconButton(onClick = { viewModel.onQueryChange("") }, shapes = IconButtonDefaults.shapes()) {
                            Icon(Icons.Rounded.Close, contentDescription = "Clear search")
                        }
                    }
                }
            },
            singleLine = true,
            shape = partShape(CornerPart.BUTTON),
            colors = TextFieldDefaults.colors(
                focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                focusedIndicatorColor = androidx.compose.ui.graphics.Color.Transparent,
                unfocusedIndicatorColor = androidx.compose.ui.graphics.Color.Transparent,
            ),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
        )
        LazyColumn(
            modifier = Modifier.fillMaxWidth().heightIn(max = 520.dp),
            contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 24.dp),
        ) {
            if (searching) {
                searchSections(results, pick)
            } else {
                item(key = "surprise") {
                    SurpriseRow(onClick = { pick(FreshMixChoice.Surprise) })
                }
                suggestionSection(suggestions, pick)
            }
        }
        Spacer(Modifier.navigationBarsPadding())
    }
}

private fun LazyListScope.suggestionSection(suggestions: FreshMixSuggestions, pick: (FreshMixChoice) -> Unit) {
    item(key = "suggested-header") { SectionHeader("From your favourites") }
    when {
        suggestions.loading && suggestions.songs.isEmpty() -> item(key = "suggested-loading") { SectionLoading() }
        suggestions.songs.isEmpty() -> item(key = "suggested-empty") {
            SectionMessage("Songs you play often or favourite show up here. Search for any song meanwhile.")
        }
        else -> items(suggestions.songs, key = { "s-${it.id}" }) { song ->
            SongChoiceRow(song.title, song.artist, song.artworkUri) { pick(FreshMixChoice.Library(song)) }
        }
    }
}

private fun LazyListScope.searchSections(results: FreshMixSearchResults, pick: (FreshMixChoice) -> Unit) {
    if (results.library.isNotEmpty()) {
        item(key = "library-header") { SectionHeader("In your library") }
        items(results.library, key = { "l-${it.id}" }) { song: Song ->
            SongChoiceRow(song.title, song.artist, song.artworkUri) { pick(FreshMixChoice.Library(song)) }
        }
    }
    item(key = "online-header") { SectionHeader("Online", loading = results.searchingOnline) }
    when {
        results.online.isNotEmpty() -> items(results.online, key = { "o-${it.sourceId}" }) { track: RemoteTrack ->
            SongChoiceRow(track.title, track.artist.orEmpty(), track.thumbnailUrl, online = true) {
                pick(FreshMixChoice.Online(track))
            }
        }
        results.searchingOnline -> item(key = "online-loading") { SectionLoading() }
        results.onlineFailed -> item(key = "online-failed") {
            SectionMessage("Couldn't search online. Check your connection.", Icons.Rounded.CloudOff)
        }
        else -> item(key = "online-empty") {
            SectionMessage("No songs found for “${results.query}”. Try the artist and title together.")
        }
    }
}

@Composable
private fun SurpriseRow(onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .clip(cardShapes.extraLarge)
            .background(MaterialTheme.colorScheme.tertiaryContainer)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Box(
            Modifier.size(48.dp).background(MaterialTheme.colorScheme.tertiary, MaterialShapes.Sunny.toShape()),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = MaterialTheme.colorScheme.onTertiary)
        }
        Column(Modifier.weight(1f)) {
            Text(
                "Surprise me",
                style = MaterialTheme.typography.titleMediumEmphasized,
                color = MaterialTheme.colorScheme.onTertiaryContainer,
            )
            Text(
                "A song you love by an artist you weren't just playing",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onTertiaryContainer.copy(alpha = 0.8f),
            )
        }
    }
}

@Composable
private fun SongChoiceRow(title: String, artist: String, artwork: String?, online: Boolean = false, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(cardShapes.largeIncreased)
            .clickable(role = Role.Button, onClickLabel = "Start a mix from this song", onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        ArtworkImage(
            model = artwork,
            contentDescription = null,
            modifier = Modifier.size(52.dp),
            shape = InamiArtworkShapes.tile,
            requestSizePx = 192,
        )
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (artist.isNotBlank()) {
                Text(
                    artist,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (online) {
            Icon(
                Icons.Rounded.Public,
                contentDescription = "Not in your library",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Composable
private fun SectionHeader(text: String, loading: Boolean = false) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 16.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.weight(1f),
        )
        AnimatedVisibility(
            visible = loading,
            enter = fadeIn(InamiMotion.current.effects()) + expandVertically(InamiMotion.current.spatial()),
            exit = fadeOut(InamiMotion.current.effects()) + shrinkVertically(InamiMotion.current.spatial()),
        ) {
            LoadingIndicator(modifier = Modifier.size(24.dp))
        }
    }
}

@Composable
private fun SectionLoading() {
    Box(Modifier.fillMaxWidth().padding(vertical = 20.dp), contentAlignment = Alignment.Center) {
        LoadingIndicator()
    }
}

@Composable
private fun SectionMessage(text: String, icon: ImageVector? = null) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (icon != null) Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun BuildingContent(prompt: FreshMixPrompt.Starting, onCancel: () -> Unit, onHide: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(top = 8.dp, bottom = 24.dp).navigationBarsPadding(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.size(176.dp)) {
            if (prompt.artworkUri != null) {
                ArtworkImage(
                    model = prompt.artworkUri,
                    contentDescription = null,
                    modifier = Modifier.size(144.dp),
                    shape = MaterialShapes.Cookie9Sided.toShape(),
                    requestSizePx = 384,
                )
            }
            LoadingIndicator(
                color = MaterialTheme.colorScheme.tertiary,
                modifier = Modifier.size(if (prompt.artworkUri != null) 64.dp else 112.dp),
            )
        }
        Spacer(Modifier.size(20.dp))
        Text(
            "Building your mix",
            style = MaterialTheme.typography.headlineSmallEmphasized,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.size(6.dp))
        Text(
            prompt.seedTitle?.let { "Finding songs that go with “$it”" } ?: "Picking a song you love to start from",
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.size(28.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = onCancel, shapes = ButtonDefaults.shapes()) { Text("Cancel") }
            FilledTonalButton(onClick = onHide, shapes = ButtonDefaults.shapes()) { Text("Keep going in background") }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun FailedContent(message: String, onRetry: () -> Unit, onClose: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(top = 8.dp, bottom = 24.dp).navigationBarsPadding(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier.size(88.dp).background(MaterialTheme.colorScheme.errorContainer, MaterialShapes.Cookie9Sided.toShape()),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Rounded.ErrorOutline,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.size(40.dp),
            )
        }
        Spacer(Modifier.size(20.dp))
        Text("Couldn't build a mix", style = MaterialTheme.typography.headlineSmallEmphasized, textAlign = TextAlign.Center)
        Spacer(Modifier.size(6.dp))
        Text(
            message,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.size(28.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(onClick = onClose, shapes = ButtonDefaults.shapes()) { Text("Close") }
            Button(onClick = onRetry, shapes = ButtonDefaults.shapes()) { Text("Pick another song") }
        }
    }
}
