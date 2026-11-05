package com.tanos.inami.feature.shell.settings

import com.tanos.inami.designsystem.component.InamiSwitch
import com.tanos.inami.designsystem.component.InamiTooltip
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Lyrics
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.QueueMusic
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tanos.inami.provider.DistributionChannel
import com.tanos.inami.provider.ui.LocalProviders
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.ReorderHandle
import com.tanos.inami.designsystem.component.rememberReorderState
import com.tanos.inami.designsystem.component.reorderableRow
import com.tanos.inami.model.ArtistImageSource
import com.tanos.inami.model.CoverSource
import com.tanos.inami.model.CustomProviderCategory
import com.tanos.inami.model.EnricherBehavior
import com.tanos.inami.model.EnrichmentContext

@Composable
internal fun EnricherBehaviorDialog(onDismiss: () -> Unit) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        EnricherBehaviorScreen(onNavigateUp = onDismiss)
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun EnricherBehaviorScreen(
    onNavigateUp: () -> Unit,
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val behavior = settings.enricherBehavior
    val haptic = LocalHapticController.current
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    var raceWarning by remember { mutableStateOf<RaceTarget?>(null) }
    val enabledCoverSources = remember(settings.metadataEnricherOptions, settings.customMetadataProviders) {
        CoverSource.entries.filter { source ->
            source.option?.let { it in settings.metadataEnricherOptions }
                ?: settings.customMetadataProviders.any { it.enabled && it.category == CustomProviderCategory.COVERS }
        }.toSet()
    }
    val enabledArtistSources = remember(settings.metadataEnricherOptions) {
        ArtistImageSource.entries.filter { it.option in settings.metadataEnricherOptions }.toSet()
    }
    val metadataLabels = LocalProviders.current.metadataLabels
    val customProvidersAllowed = LocalProviders.current.channel == DistributionChannel.FULL
    val visibleCoverSources = remember(behavior.orderedCoverSources, metadataLabels, customProvidersAllowed) {
        behavior.orderedCoverSources.filter { source ->
            when (source) {
                CoverSource.CUSTOM -> customProvidersAllowed
                else -> source.option == null || source.option in metadataLabels.keys
            }
        }
    }
    val visibleArtistSources = remember(behavior.orderedArtistImageSources, metadataLabels) {
        behavior.orderedArtistImageSources.filter { source ->
            source.option in metadataLabels.keys
        }
    }
    val update: (EnricherBehavior) -> Unit = viewModel::setEnricherBehavior
    val onCount = behavior.contexts.size + if (settings.autoEnrichEnabled) 1 else 0
    val totalCount = EnrichmentContext.entries.size + 1

    Scaffold(
        modifier = Modifier.fillMaxSize().nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            LargeFlexibleTopAppBar(
                title = { Text("Enricher behaviour", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                subtitle = { Text("$onCount of $totalCount places on", maxLines = 1) },
                navigationIcon = {
                    InamiTooltip("Back") {
                        IconButton(onClick = onNavigateUp, shapes = IconButtonDefaults.shapes()) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                        }
                    }
                },
                scrollBehavior = scrollBehavior,
            )
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
            LazyColumn(
                modifier = Modifier.fillMaxWidth().widthIn(max = 720.dp),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 32.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                item(key = "hero") { BehaviorHero(onCount, totalCount) }
                item(key = "where") { BehaviorHeader("Where it runs", "Switch a place off and the enricher leaves it alone. Your provider choices stay as they are.") }
                item(key = "library") {
                    ContextRow(
                        icon = Icons.Filled.LibraryMusic,
                        title = "Library after scans",
                        description = "Fill missing artwork, lyrics and tags for songs on this device",
                        checked = settings.autoEnrichEnabled,
                        position = RowPosition.FIRST,
                        onCheckedChange = {
                            haptic.toggleSwitch()
                            viewModel.setAutoEnrichEnabled(it)
                        },
                    )
                }
                itemsIndexed(EnrichmentContext.entries, key = { _, context -> context.name }) { index, context ->
                    ContextRow(
                        icon = context.icon,
                        title = context.label,
                        description = context.description,
                        checked = behavior.allows(context),
                        position = if (index == EnrichmentContext.entries.lastIndex) RowPosition.LAST else RowPosition.MIDDLE,
                        onCheckedChange = { on ->
                            haptic.toggleSwitch()
                            update(behavior.copy(contexts = if (on) behavior.contexts + context else behavior.contexts - context))
                        },
                    )
                }
                item(key = "covers") {
                    BehaviorHeader(
                        "Cover order",
                        "Drag to choose which source wins. A slow source lets the next one start early, but a cover " +
                            "from higher up always wins. Greyed sources are off in Customize enricher.",
                    )
                }
                item(key = "cover-list") {
                    PriorityList(
                        entries = visibleCoverSources.map { PriorityEntry(it.name, it.label, it in enabledCoverSources) },
                        onMove = { from, to ->
                            val order = visibleCoverSources.toMutableList().apply { add(to, removeAt(from)) }
                            val fullOrder = order + (behavior.orderedCoverSources - order.toSet())
                            update(behavior.copy(coverOrder = fullOrder))
                        },
                    )
                }
                item(key = "cover-race") {
                    RaceRow(
                        title = "Race cover sources",
                        description = "Ask all at once, keep the first",
                        checked = behavior.raceCovers,
                        onCheckedChange = { on ->
                            if (on) raceWarning = RaceTarget.COVERS else update(behavior.copy(raceCovers = false))
                        },
                    )
                }
                item(key = "artists") {
                    BehaviorHeader("Artist photo order", "Which source is asked first for artist photos.")
                }
                item(key = "artist-list") {
                    PriorityList(
                        entries = visibleArtistSources.map { PriorityEntry(it.name, it.label, it in enabledArtistSources) },
                        onMove = { from, to ->
                            val order = visibleArtistSources.toMutableList().apply { add(to, removeAt(from)) }
                            val fullOrder = order + (behavior.orderedArtistImageSources - order.toSet())
                            update(behavior.copy(artistImageOrder = fullOrder))
                        },
                    )
                }
                item(key = "artist-race") {
                    RaceRow(
                        title = "Race artist photo sources",
                        description = "Ask both at once, keep the first",
                        checked = behavior.raceArtistImages,
                        onCheckedChange = { on ->
                            if (on) raceWarning = RaceTarget.ARTISTS else update(behavior.copy(raceArtistImages = false))
                        },
                    )
                }
                item(key = "lyrics-note") {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Icon(Icons.Filled.Lyrics, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(
                            "Lyrics sources always race each other; the closest synced match wins.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                item(key = "reset") {
                    TextButton(
                        onClick = {
                            haptic.quickClick()
                            update(EnricherBehavior())
                        },
                        shapes = ButtonDefaults.shapes(),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(Icons.Filled.RestartAlt, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                        Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                        Text("Reset to everything on")
                    }
                }
            }
        }
    }

    raceWarning?.let { target ->
        AlertDialog(
            onDismissRequest = { raceWarning = null },
            icon = { Icon(Icons.Filled.Warning, contentDescription = null) },
            title = { Text("Race every source?") },
            text = {
                Text(
                    "Racing uses more data and requests. Sources may rate-limit you.",
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        update(
                            when (target) {
                                RaceTarget.COVERS -> behavior.copy(raceCovers = true)
                                RaceTarget.ARTISTS -> behavior.copy(raceArtistImages = true)
                            },
                        )
                        raceWarning = null
                    },
                    shapes = ButtonDefaults.shapes(),
                ) { Text("Race anyway") }
            },
            dismissButton = {
                TextButton(onClick = { raceWarning = null }, shapes = ButtonDefaults.shapes()) { Text("Keep the order") }
            },
        )
    }
}

private enum class RaceTarget { COVERS, ARTISTS }

private enum class RowPosition { FIRST, MIDDLE, LAST }

private data class PriorityEntry(val key: String, val label: String, val enabled: Boolean)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun BehaviorHero(onCount: Int, total: Int) {
    Surface(
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
    ) {
        Row(Modifier.padding(20.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Box(
                Modifier.size(56.dp).background(MaterialTheme.colorScheme.primary, MaterialShapes.Cookie9Sided.toShape()),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Filled.AutoFixHigh, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimary)
            }
            Column(Modifier.weight(1f)) {
                Text("You decide where it helps", style = MaterialTheme.typography.titleLargeEmphasized)
                Text(
                    if (onCount == total) {
                        "The enricher works everywhere it can. Turn off any place you'd rather keep as it is."
                    } else {
                        "On in $onCount of $total places. Everything else stays exactly as it was."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
    }
}

@Composable
private fun BehaviorHeader(title: String, note: String) {
    Column(Modifier.fillMaxWidth().padding(start = 8.dp, end = 8.dp, top = 20.dp, bottom = 8.dp)) {
        Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
        Text(note, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ContextRow(
    icon: ImageVector,
    title: String,
    description: String,
    checked: Boolean,
    position: RowPosition,
    onCheckedChange: (Boolean) -> Unit,
) {
    val container by animateColorAsState(
        if (checked) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainer,
        InamiMotion.current.effects(),
        label = "enricherContext",
    )
    val top = if (position == RowPosition.FIRST) 24.dp else 6.dp
    val bottom = if (position == RowPosition.LAST) 24.dp else 6.dp
    Surface(
        onClick = { onCheckedChange(!checked) },
        shape = RoundedCornerShape(topStart = top, topEnd = top, bottomStart = bottom, bottomEnd = bottom),
        color = container,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Icon(icon, contentDescription = null, tint = if (checked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
            Column(Modifier.weight(1f)) {
                Text(title, style = if (checked) MaterialTheme.typography.titleMediumEmphasized else MaterialTheme.typography.titleMedium)
                Text(description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            InamiSwitch(checked = checked, onCheckedChange = onCheckedChange)
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun PriorityList(entries: List<PriorityEntry>, onMove: (Int, Int) -> Unit) {
    val reorder = rememberReorderState()
    var rowHeightPx by remember { mutableFloatStateOf(1f) }
    val haptic = LocalHapticController.current
    Column(Modifier.fillMaxWidth().animateContentSize(InamiMotion.current.spatial()), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        entries.forEachIndexed { index, entry ->
            val dragging = reorder.draggingIndex == index
            val top = if (index == 0) 24.dp else 6.dp
            val bottom = if (index == entries.lastIndex) 24.dp else 6.dp
            Surface(
                shape = RoundedCornerShape(topStart = top, topEnd = top, bottomStart = bottom, bottomEnd = bottom),
                color = if (dragging) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainer,
                shadowElevation = if (dragging) 6.dp else 0.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .reorderableRow(reorder, index)
                    .onSizeChanged { rowHeightPx = it.height.toFloat() },
            ) {
                Row(
                    Modifier.padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 12.dp).alpha(if (entry.enabled) 1f else 0.5f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.primary) {
                        Text(
                            "${index + 1}",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        )
                    }
                    Column(Modifier.weight(1f)) {
                        Text(entry.label, style = MaterialTheme.typography.bodyLarge)
                        if (!entry.enabled) {
                            Text("Off in Customize enricher", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    ReorderHandle(
                        state = reorder,
                        index = index,
                        count = entries.size,
                        rowHeightPx = rowHeightPx,
                        onMove = { from, to ->
                            haptic.quickClick()
                            onMove(from, to)
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun RaceRow(title: String, description: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    val haptic = LocalHapticController.current
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        InamiSwitch(
            checked = checked,
            onCheckedChange = {
                haptic.toggleSwitch()
                onCheckedChange(it)
            },
        )
    }
}

private val EnrichmentContext.icon: ImageVector
    get() = when (this) {
        EnrichmentContext.STREAMING -> Icons.Filled.PlayCircle
        EnrichmentContext.SEARCH -> Icons.Filled.Search
        EnrichmentContext.ARTIST_PAGES -> Icons.Filled.Person
        EnrichmentContext.PLAYLISTS -> Icons.Filled.QueueMusic
        EnrichmentContext.DOWNLOADS -> Icons.Filled.Download
        EnrichmentContext.LAST_FM -> Icons.Filled.GraphicEq
        EnrichmentContext.LYRICS -> Icons.Filled.Lyrics
    }
