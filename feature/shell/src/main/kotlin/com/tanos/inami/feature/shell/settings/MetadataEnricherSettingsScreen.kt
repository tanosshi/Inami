package com.tanos.inami.feature.shell.settings

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Lyrics
import androidx.compose.material.icons.filled.Sell
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.feature.streaming.download.DownloadsViewModel
import com.tanos.inami.model.MetadataEnricherOption

private data class EnricherGroup(
    val title: String,
    val description: String,
    val icon: ImageVector,
    val options: List<Pair<MetadataEnricherOption, String>>,
)

private val enricherGroups = listOf(
    EnricherGroup(
        "Lyrics",
        "Download lyrics from the providers you trust.",
        Icons.Filled.Lyrics,
        listOf(
            MetadataEnricherOption.LYRICS_LRCLIB to "LRCLIB",
            MetadataEnricherOption.LYRICS_NETEASE to "NetEase",
            MetadataEnricherOption.LYRICS_VOCADB to "VocaDB",
        ),
    ),
    EnricherGroup(
        "Covers",
        "Find higher-quality album and track artwork.",
        Icons.Filled.Image,
        listOf(
            MetadataEnricherOption.COVERS_ITUNES to "iTunes",
            MetadataEnricherOption.COVERS_BANDCAMP to "Bandcamp",
        ),
    ),
    EnricherGroup(
        "Artist covers",
        "Find profile artwork for artists in your library.",
        Icons.Filled.Image,
        listOf(
            MetadataEnricherOption.ARTIST_IMAGES_DEEZER to "Deezer",
            MetadataEnricherOption.ARTIST_IMAGES_WIKIMEDIA to "Wikimedia",
        ),
    ),
    EnricherGroup(
        "Tags and details",
        "Fill in genres, dates, credits, and artist details.",
        Icons.Filled.Sell,
        listOf(
            MetadataEnricherOption.TAGS_ITUNES to "iTunes",
            MetadataEnricherOption.TAGS_LAST_FM to "Last.fm",
            MetadataEnricherOption.TAGS_MUSICBRAINZ to "MusicBrainz",
        ),
    ),
    EnricherGroup(
        "Community comments",
        "Download public comments shown in the player.",
        Icons.Filled.Forum,
        listOf(
            MetadataEnricherOption.COMMENTS_YOUTUBE_MUSIC to "YouTube Music",
            MetadataEnricherOption.COMMENTS_SOUNDCLOUD to "SoundCloud",
            MetadataEnricherOption.COMMENTS_LAST_FM to "Last.fm",
        ),
    ),
)

@Composable
fun MetadataEnricherSettingsRoute(
    onNavigateUp: () -> Unit,
    modifier: Modifier = Modifier,
    settingsViewModel: SettingsViewModel = hiltViewModel(),
    downloadsViewModel: DownloadsViewModel = hiltViewModel(),
) {
    val settings by settingsViewModel.settings.collectAsStateWithLifecycle()
    var selected by remember { mutableStateOf<Set<MetadataEnricherOption>?>(null) }
    LaunchedEffect(settings.metadataEnricherOptions) {
        if (selected == null) selected = settings.metadataEnricherOptions
    }
    MetadataEnricherSettingsScreen(
        selected = selected ?: settings.metadataEnricherOptions,
        onSelectedChange = { selected = it },
        onEnableYouTubeEngine = {
            settingsViewModel.setStreamingEnabled(true)
            downloadsViewModel.updateYtDlp()
        },
        onSave = {
            settingsViewModel.setMetadataEnricherOptions(selected.orEmpty())
            onNavigateUp()
        },
        onNavigateUp = onNavigateUp,
        modifier = modifier,
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun MetadataEnricherSettingsScreen(
    selected: Set<MetadataEnricherOption>,
    onSelectedChange: (Set<MetadataEnricherOption>) -> Unit,
    onEnableYouTubeEngine: () -> Unit,
    onSave: () -> Unit,
    onNavigateUp: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var pendingYouTube by remember { mutableStateOf(false) }
    var pendingLastFmComments by remember { mutableStateOf(false) }
    var pendingEnableAll by remember { mutableStateOf(false) }
    val allOptions = remember { enricherGroups.flatMap { it.options }.map { it.first }.toSet() }
    val allEnabled = selected.containsAll(allOptions)
    val selectedProgress by animateFloatAsState(
        targetValue = selected.size.toFloat() / allOptions.size.coerceAtLeast(1),
        animationSpec = spring(),
        label = "enricher selection progress",
    )

    fun toggle(option: MetadataEnricherOption, enabled: Boolean) {
        when {
            enabled && option == MetadataEnricherOption.COMMENTS_YOUTUBE_MUSIC -> pendingYouTube = true
            enabled && option == MetadataEnricherOption.COMMENTS_LAST_FM -> pendingLastFmComments = true
            enabled -> onSelectedChange(selected + option)
            else -> onSelectedChange(selected - option)
        }
    }

    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { Text("Customize enricher") },
                navigationIcon = {
                    IconButton(onClick = onNavigateUp) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
            )
        },
        bottomBar = {
            Surface(tonalElevation = 3.dp, shadowElevation = 12.dp) {
                Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), contentAlignment = Alignment.Center) {
                    Button(
                        onClick = onSave,
                        modifier = Modifier.fillMaxWidth().widthIn(max = 720.dp).animateContentSize(),
                    ) {
                        Icon(Icons.Filled.Check, contentDescription = null)
                        AnimatedContent(
                            targetState = selected.size,
                            transitionSpec = { fadeIn() togetherWith fadeOut() },
                            label = "save selection label",
                        ) { count ->
                            Text(
                                text = if (count == 0) "  Save with everything off" else "  Save $count selections",
                            )
                        }
                    }
                }
            }
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
            LazyColumn(
                modifier = Modifier.fillMaxWidth().widthIn(max = 720.dp),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp),
            ) {
                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(MaterialTheme.shapes.extraLarge)
                            .background(MaterialTheme.colorScheme.primaryContainer)
                            .padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            Surface(
                                shape = MaterialTheme.shapes.large,
                                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.72f),
                            ) {
                                Icon(
                                    Icons.Filled.AutoFixHigh,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(12.dp),
                                )
                            }
                            Column(Modifier.weight(1f)) {
                                Text("Choose your likings", style = MaterialTheme.typography.headlineSmall)
                                Text(
                                    "Choose what's necessary. More providers in one category means less chance of failure.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                )
                                AnimatedContent(
                                    targetState = selected.size,
                                    transitionSpec = { fadeIn() togetherWith fadeOut() },
                                    label = "selection summary",
                                ) { count ->
                                    Text(
                                        when (count) {
                                            0 -> "No providers selected"
                                            allOptions.size -> "The full metadata treatment is enabled."
                                            else -> "$count of ${allOptions.size} sources selected"
                                        },
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.78f),
                                    )
                                }
                            }
                        }
                        LinearProgressIndicator(
                            progress = { selectedProgress },
                            modifier = Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small),
                            trackColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.55f),
                        )
                        FilledTonalButton(
                            onClick = {
                                if (allEnabled) onSelectedChange(emptySet()) else pendingEnableAll = true
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            AnimatedContent(
                                targetState = allEnabled,
                                transitionSpec = { fadeIn() togetherWith fadeOut() },
                                label = "toggle all label",
                            ) { enabled ->
                                Text(if (enabled) "Disable everything" else "Enable everything")
                            }
                        }
                    }
                }
                enricherGroups.forEach { group ->
                    item(key = group.title) {
                        val groupOptions = group.options.map { it.first }.toSet()
                        val enabledCount = selected.count { it in groupOptions }
                        Surface(
                            shape = MaterialTheme.shapes.large,
                            color = if (enabledCount > 0) {
                                MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f)
                            } else {
                                MaterialTheme.colorScheme.surfaceContainer
                            },
                            tonalElevation = if (enabledCount > 0) 2.dp else 0.dp,
                            modifier = Modifier.animateContentSize(),
                        ) {
                            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    Surface(
                                        shape = MaterialTheme.shapes.medium,
                                        color = if (enabledCount > 0) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.surfaceVariant,
                                    ) {
                                        Icon(
                                            group.icon,
                                            contentDescription = null,
                                            tint = if (enabledCount > 0) MaterialTheme.colorScheme.onSecondary else MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.padding(10.dp),
                                        )
                                    }
                                    Column(Modifier.weight(1f)) {
                                        Text(group.title, style = MaterialTheme.typography.titleMedium)
                                        Text(
                                            group.description,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    Surface(
                                        shape = MaterialTheme.shapes.extraLarge,
                                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.7f),
                                    ) {
                                        Text(
                                            "$enabledCount/${group.options.size}",
                                            style = MaterialTheme.typography.labelMedium,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                        )
                                    }
                                }
                                FlowRow(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    group.options.forEach { (option, label) ->
                                        FilterChip(
                                            selected = option in selected,
                                            onClick = { toggle(option, option !in selected) },
                                            label = { Text(label) },
                                            leadingIcon = if (option in selected) {
                                                { Icon(Icons.Filled.Check, contentDescription = null) }
                                            } else null,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (pendingEnableAll) {
        AlertDialog(
            onDismissRequest = { pendingEnableAll = false },
            title = { Text("Enable every provider?") },
            text = {
                Text(
                    "This includes two providers that need a little extra care:\n\n" +
                        "• YouTube Music comments will enable and update the YouTube (NewPipe) " +
                        "streaming engine. You are responsible for complying with the laws and " +
                        "service terms in your region.\n\n" +
                        "• Last.fm comments are not recommended for large libraries. Last.fm is a " +
                        "comparatively small community service, so please use it sparingly and respectfully.",
                )
            },
            dismissButton = {
                TextButton(onClick = { pendingEnableAll = false }) { Text("Cancel") }
            },
            confirmButton = {
                TextButton(onClick = {
                    pendingEnableAll = false
                    onSelectedChange(allOptions)
                    onEnableYouTubeEngine()
                }) { Text("Enable everything") }
            },
        )
    }

    if (pendingYouTube) {
        AlertDialog(
            onDismissRequest = { pendingYouTube = false },
            title = { Text("Download YouTube Music comments?") },
            text = {
                Text(
                    "YouTube Music comments use the YouTube (NewPipe) engine. Continuing will also " +
                        "enable and update the streaming engine. You are responsible for complying " +
                        "with the laws and service terms in your region.",
                )
            },
            dismissButton = { TextButton(onClick = { pendingYouTube = false }) { Text("Cancel") } },
            confirmButton = {
                TextButton(onClick = {
                    pendingYouTube = false
                    onSelectedChange(selected + MetadataEnricherOption.COMMENTS_YOUTUBE_MUSIC)
                    onEnableYouTubeEngine()
                }) { Text("Continue") }
            },
        )
    }

    if (pendingLastFmComments) {
        AlertDialog(
            onDismissRequest = { pendingLastFmComments = false },
            title = { Text("Last.fm comments are not recommended") },
            text = {
                Text(
                    "Last.fm is a comparatively small community service, and large library-wide " +
                        "requests can put unnecessary pressure on it. We advise choosing another " +
                        "comments provider—especially if you plan to enrich many songs. Please use " +
                        "Last.fm sparingly and respectfully.",
                )
            },
            dismissButton = { TextButton(onClick = { pendingLastFmComments = false }) { Text("Keep off") } },
            confirmButton = {
                TextButton(onClick = {
                    pendingLastFmComments = false
                    onSelectedChange(selected + MetadataEnricherOption.COMMENTS_LAST_FM)
                }) { Text("Enable anyway") }
            },
        )
    }
}
