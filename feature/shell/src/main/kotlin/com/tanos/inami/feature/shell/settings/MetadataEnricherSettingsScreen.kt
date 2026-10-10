package com.tanos.inami.feature.shell.settings

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Lyrics
import androidx.compose.material.icons.filled.Sell
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.NetworkCheck
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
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
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.scrollTopFade
import com.tanos.inami.feature.streaming.download.DownloadsViewModel
import com.tanos.inami.model.CustomMetadataProvider
import com.tanos.inami.model.CustomProviderCategory
import com.tanos.inami.model.MetadataEnricherOption

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun SpecificEnrichmentSheet(
    enabledGroups: List<EnricherGroup>,
    selectedCategories: Set<CustomProviderCategory>,
    onSelectedCategoriesChange: (Set<CustomProviderCategory>) -> Unit,
    onDismiss: () -> Unit,
    onStart: () -> Unit,
) {
    val haptic = LocalHapticController.current
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Box(Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .widthIn(max = 720.dp)
                    .padding(horizontal = 24.dp, vertical = 12.dp)
                    .navigationBarsPadding(),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Text("Enrich specific category", style = MaterialTheme.typography.headlineSmall)
                Text(
                    "Select the enabled metadata categories to run across your library.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    enabledGroups.forEach { group ->
                        val selected = group.customProviderCategory in selectedCategories
                        FilterChip(
                            shape = RoundedCornerShape(32.dp),
                            selected = selected,
                            onClick = {
                                haptic.quickClick()
                                onSelectedCategoriesChange(
                                    if (selected) {
                                        selectedCategories - group.customProviderCategory
                                    } else {
                                        selectedCategories + group.customProviderCategory
                                    },
                                )
                            },
                            label = { Text(group.title) },
                            leadingIcon = if (selected) {
                                { Icon(Icons.Filled.Check, contentDescription = null) }
                            } else {
                                null
                            },
                        )
                    }
                }
                if (enabledGroups.isEmpty()) {
                    Text(
                        "Enable at least one category in Customize enricher first.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                Button(
                    onClick = {
                        haptic.quickClick()
                        onStart()
                    },
                    enabled = selectedCategories.isNotEmpty(),
                    modifier = Modifier.fillMaxWidth(),
                    shapes = ButtonDefaults.shapes(),
                ) {
                    Text("Start enriching")
                }
            }
        }
    }
}

@Composable
fun MetadataEnricherSettingsRoute(
    onNavigateUp: () -> Unit,
    modifier: Modifier = Modifier,
    settingsViewModel: SettingsViewModel = hiltViewModel(),
    downloadsViewModel: DownloadsViewModel = hiltViewModel(),
    customProviderViewModel: CustomProviderViewModel = hiltViewModel(),
    providerTestViewModel: ProviderTestViewModel = hiltViewModel(),
) {
    val settings by settingsViewModel.settings.collectAsStateWithLifecycle()
    var selected by remember { mutableStateOf<Set<MetadataEnricherOption>?>(null) }
    var customProviders by remember { mutableStateOf<List<CustomMetadataProvider>?>(null) }
    var page by rememberSaveable { mutableStateOf(EnricherPage.PROVIDERS) }
    val customProviderTestState by customProviderViewModel.testState.collectAsStateWithLifecycle()
    val providerTestState by providerTestViewModel.state.collectAsStateWithLifecycle()
    val closeSubpage = {
        customProviderViewModel.resetTest()
        page = EnricherPage.PROVIDERS
    }
    BackHandler(enabled = page != EnricherPage.PROVIDERS, onBack = closeSubpage)
    LaunchedEffect(settings.metadataEnricherOptions) {
        if (selected == null) selected = settings.metadataEnricherOptions
        if (customProviders == null) customProviders = settings.customMetadataProviders
    }
    AnimatedContent(
        targetState = page,
        transitionSpec = {
            if (targetState != EnricherPage.PROVIDERS) {
                slideInHorizontally { it } + fadeIn() togetherWith slideOutHorizontally { -it / 3 } + fadeOut()
            } else {
                slideInHorizontally { -it / 3 } + fadeIn() togetherWith slideOutHorizontally { it } + fadeOut()
            }
        },
        label = "custom provider screen",
        modifier = modifier,
    ) { currentPage ->
        when (currentPage) {
            EnricherPage.CUSTOM_PROVIDER -> CustomProviderEditorScreen(
                testState = customProviderTestState,
                onTest = customProviderViewModel::test,
                onResetTest = customProviderViewModel::resetTest,
                onSave = { provider ->
                    val updated = customProviders.orEmpty() + provider
                    customProviders = updated
                    settingsViewModel.setCustomMetadataProviders(updated)
                    closeSubpage()
                },
                onNavigateUp = closeSubpage,
            )

            EnricherPage.TEST_PROVIDERS -> {
                LaunchedEffect(Unit) {
                    providerTestViewModel.open(
                        selected ?: settings.metadataEnricherOptions,
                        customProviders ?: settings.customMetadataProviders,
                    )
                }
                ProviderTestScreen(
                    state = providerTestState,
                    onRetest = providerTestViewModel::retest,
                    onNavigateUp = closeSubpage,
                )
            }

            EnricherPage.PROVIDERS -> MetadataEnricherSettingsScreen(
                selected = selected ?: settings.metadataEnricherOptions,
                customProviders = customProviders ?: settings.customMetadataProviders,
                youtubeEngineEnabled = settings.streamingEnabled,
                onSelectedChange = { selected = it },
                onCustomProvidersChange = { customProviders = it },
                onAddCustomProvider = { page = EnricherPage.CUSTOM_PROVIDER },
                onTestProviders = { page = EnricherPage.TEST_PROVIDERS },
                onEnableYouTubeEngine = {
                    settingsViewModel.setStreamingEnabled(true)
                    downloadsViewModel.updateYtDlp()
                },
                onSave = {
                    settingsViewModel.setMetadataEnricherOptions(selected.orEmpty())
                    settingsViewModel.setCustomMetadataProviders(customProviders.orEmpty())
                    onNavigateUp()
                },
                onNavigateUp = onNavigateUp,
            )
        }
    }
}

private enum class EnricherPage { PROVIDERS, CUSTOM_PROVIDER, TEST_PROVIDERS }

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun MetadataEnricherSettingsScreen(
    selected: Set<MetadataEnricherOption>,
    customProviders: List<CustomMetadataProvider>,
    youtubeEngineEnabled: Boolean,
    onSelectedChange: (Set<MetadataEnricherOption>) -> Unit,
    onCustomProvidersChange: (List<CustomMetadataProvider>) -> Unit,
    onAddCustomProvider: () -> Unit,
    onEnableYouTubeEngine: () -> Unit,
    onSave: () -> Unit,
    onNavigateUp: () -> Unit,
    modifier: Modifier = Modifier,
    onTestProviders: () -> Unit = {},
) {
    val haptic = LocalHapticController.current
    var pendingYouTubeEngineOption by remember { mutableStateOf<MetadataEnricherOption?>(null) }
    var pendingLastFmComments by remember { mutableStateOf(false) }
    var pendingEnableAll by remember { mutableStateOf(false) }
    var showAdvancedDisclaimer by remember { mutableStateOf(false) }
    val allOptions = remember { enricherGroups.flatMap { it.options }.map { it.first }.toSet() }
    val enabledCustomCount = customProviders.count { it.enabled }
    val selectedCount = selected.size + enabledCustomCount
    val providerCount = allOptions.size + customProviders.size
    val allEnabled = selected.containsAll(allOptions) && customProviders.all { it.enabled }
    val youtubeEngineAgreed = youtubeEngineEnabled ||
        MetadataEnricherOption.COMMENTS_YOUTUBE_MUSIC in selected ||
        MetadataEnricherOption.COMMENTS_SOUNDCLOUD in selected
    val selectedProgress by animateFloatAsState(
        targetValue = selectedCount.toFloat() / providerCount.coerceAtLeast(1),
        animationSpec = spring(),
        label = "enricher selection progress",
    )

    fun toggle(option: MetadataEnricherOption, enabled: Boolean) {
        when {
            enabled && option in youtubeEngineCommentOptions && !youtubeEngineAgreed -> {
                pendingYouTubeEngineOption = option
            }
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
                    IconButton(onClick = onNavigateUp, shapes = IconButtonDefaults.shapes()) {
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
                        shapes = ButtonDefaults.shapes(),
                    ) {
                        Icon(Icons.Filled.Check, contentDescription = null)
                        AnimatedContent(
                            targetState = selectedCount,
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
            val listState = rememberLazyListState()
            LazyColumn(
                modifier = Modifier.fillMaxWidth().widthIn(max = 720.dp).scrollTopFade(listState),
                state = listState,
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
                                    targetState = selectedCount,
                                    transitionSpec = { fadeIn() togetherWith fadeOut() },
                                    label = "selection summary",
                                ) { count ->
                                    Text(
                                        when (count) {
                                            0 -> "No providers selected"
                                            providerCount -> "The full metadata treatment is enabled."
                                            else -> "$count of $providerCount sources selected"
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
                                if (allEnabled) {
                                    onSelectedChange(emptySet())
                                    onCustomProvidersChange(customProviders.map { it.copy(enabled = false) })
                                } else {
                                    pendingEnableAll = true
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                            shapes = ButtonDefaults.shapes(),
                        ) {
                            AnimatedContent(
                                targetState = allEnabled,
                                transitionSpec = { fadeIn() togetherWith fadeOut() },
                                label = "toggle all label",
                            ) { enabled ->
                                Text(if (enabled) "Disable everything" else "Enable everything")
                            }
                        }
                        OutlinedButton(
                            onClick = {
                                haptic.quickClick()
                                onTestProviders()
                            },
                            enabled = selectedCount > 0,
                            modifier = Modifier.fillMaxWidth(),
                            shapes = ButtonDefaults.shapes(),
                        ) {
                            Icon(Icons.Filled.NetworkCheck, contentDescription = null)
                            Text("  Test providers")
                        }
                    }
                }
                enricherGroups.forEach { group ->
                    item(key = group.title) {
                        val groupOptions = group.options.map { it.first }.toSet()
                        val groupCustomProviders = customProviders.filter {
                            it.category == group.customProviderCategory
                        }
                        val enabledCount = selected.count { it in groupOptions } +
                            groupCustomProviders.count { it.enabled }
                        val groupProviderCount = group.options.size + groupCustomProviders.size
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
                                            "$enabledCount/$groupProviderCount",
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
                                            shape = RoundedCornerShape(32.dp),
                                            selected = option in selected,
                                            onClick = { toggle(option, option !in selected) },
                                            label = { Text(label) },
                                            leadingIcon = if (option in selected) {
                                                { Icon(Icons.Filled.Check, contentDescription = null) }
                                            } else null,
                                        )
                                    }
                                    groupCustomProviders.forEach { provider ->
                                        FilterChip(
                                            shape = RoundedCornerShape(32.dp),
                                            selected = provider.enabled,
                                            onClick = {
                                                onCustomProvidersChange(
                                                    customProviders.map {
                                                        if (it.id == provider.id) it.copy(enabled = !it.enabled) else it
                                                    },
                                                )
                                            },
                                            label = {
                                                Text(provider.name)
                                            },
                                            leadingIcon = if (provider.enabled) {
                                                { Icon(Icons.Filled.Check, contentDescription = null) }
                                            } else null,
                                            trailingIcon = {
                                                Icon(
                                                    Icons.Filled.Delete,
                                                    contentDescription = "Delete ${provider.name}",
                                                    modifier = Modifier.clickable {
                                                        onCustomProvidersChange(
                                                            customProviders.filterNot { it.id == provider.id },
                                                        )
                                                    },
                                                )
                                            },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                item(key = "add-custom-provider") {
                    Surface(
                        shape = MaterialTheme.shapes.large,
                        color = if (showAdvancedDisclaimer) {
                            MaterialTheme.colorScheme.errorContainer
                        } else {
                            MaterialTheme.colorScheme.surfaceContainer
                        },
                        modifier = Modifier.fillMaxWidth().animateContentSize(),
                    ) {
                        AnimatedContent(
                            targetState = showAdvancedDisclaimer,
                            transitionSpec = { fadeIn() togetherWith fadeOut() },
                            label = "advanced provider disclaimer",
                        ) { showDisclaimer ->
                            if (showDisclaimer) {
                                Column(
                                    modifier = Modifier.padding(20.dp),
                                    verticalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    Icon(Icons.Filled.Warning, contentDescription = null)
                                    Text("Advanced users only", style = MaterialTheme.typography.titleLarge)
                                    Text(
                                        "Custom providers can send song and artist names to third-party endpoints. " +
                                            "Incorrect paths may import bad metadata, and API keys entered as headers " +
                                            "are stored on this device. Only continue if you understand the endpoint, " +
                                            "its response format, and its terms.",
                                        style = MaterialTheme.typography.bodyMedium,
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        TextButton(onClick = { showAdvancedDisclaimer = false }, shapes = ButtonDefaults.shapes()) { Text("Cancel") }
                                        Button(onClick = {
                                            showAdvancedDisclaimer = false
                                            onAddCustomProvider()
                                        },
                                            shapes = ButtonDefaults.shapes(),) { Text("I understand") }
                                    }
                                }
                            } else {
                                Row(
                                    modifier = Modifier.padding(16.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    Icon(Icons.Filled.Add, contentDescription = null)
                                    Column(Modifier.weight(1f)) {
                                        Text("Add custom provider", style = MaterialTheme.typography.titleMedium)
                                        Text(
                                            "Connect an advanced JSON metadata source.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    OutlinedButton(onClick = { showAdvancedDisclaimer = true }, shapes = ButtonDefaults.shapes()) { Text("Add") }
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
                TextButton(onClick = { pendingEnableAll = false }, shapes = ButtonDefaults.shapes()) { Text("Cancel") }
            },
            confirmButton = {
                TextButton(onClick = {
                    pendingEnableAll = false
                    onSelectedChange(allOptions)
                    onCustomProvidersChange(customProviders.map { it.copy(enabled = true) })
                    onEnableYouTubeEngine()
                },
                    shapes = ButtonDefaults.shapes(),) { Text("Enable everything") }
            },
        )
    }

    pendingYouTubeEngineOption?.let { pendingOption ->
        val sourceName = if (pendingOption == MetadataEnricherOption.COMMENTS_SOUNDCLOUD) {
            "SoundCloud"
        } else {
            "YouTube Music"
        }
        AlertDialog(
            onDismissRequest = { pendingYouTubeEngineOption = null },
            title = { Text("Download $sourceName comments?") },
            text = {
                Text(
                    "$sourceName comments use the YouTube (NewPipe) engine. Continuing will also " +
                        "enable and update the streaming engine. You are responsible for complying " +
                        "with the laws and service terms in your region.",
                )
            },
            dismissButton = {
                TextButton(onClick = { pendingYouTubeEngineOption = null }, shapes = ButtonDefaults.shapes()) { Text("Cancel") }
            },
            confirmButton = {
                TextButton(onClick = {
                    pendingYouTubeEngineOption = null
                    onSelectedChange(selected + pendingOption)
                    onEnableYouTubeEngine()
                },
                    shapes = ButtonDefaults.shapes(),) { Text("Continue") }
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
            dismissButton = { TextButton(onClick = { pendingLastFmComments = false }, shapes = ButtonDefaults.shapes()) { Text("Keep off") } },
            confirmButton = {
                TextButton(onClick = {
                    pendingLastFmComments = false
                    onSelectedChange(selected + MetadataEnricherOption.COMMENTS_LAST_FM)
                },
                    shapes = ButtonDefaults.shapes(),) { Text("Enable anyway") }
            },
        )
    }
}

private val youtubeEngineCommentOptions = setOf(
    MetadataEnricherOption.COMMENTS_YOUTUBE_MUSIC,
    MetadataEnricherOption.COMMENTS_SOUNDCLOUD,
)
