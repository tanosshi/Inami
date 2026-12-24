package com.tanos.inami.feature.shell.settings

import com.tanos.inami.designsystem.health.FeatureLineContent
import com.tanos.inami.designsystem.health.FeatureLineText
import com.tanos.inami.model.LyricsSource
import androidx.compose.animation.AnimatedVisibility
import com.tanos.inami.designsystem.component.InamiTopBar
import androidx.compose.material3.LinearProgressIndicator
import com.tanos.inami.provider.DistributionChannel
import com.tanos.inami.provider.ui.LocalProviders
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.toShape
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import com.tanos.inami.designsystem.InamiMotion
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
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
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Warning
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.scrollTopFade
import com.tanos.inami.model.CustomMetadataProvider
import com.tanos.inami.model.CustomProviderCategory
import com.tanos.inami.model.MetadataEnricherOption

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun SpecificEnrichmentSheet(
    enabledGroups: List<EnricherGroup>,
    selectedCategories: Set<CustomProviderCategory>,
    onSelectedCategoriesChange: (Set<CustomProviderCategory>) -> Unit,
    onDismiss: () -> Unit,
    onStart: () -> Unit,
    sourceNames: Map<CustomProviderCategory, List<String>> = emptyMap(),
) {
    val haptic = LocalHapticController.current
    val allCategories = remember(enabledGroups) { enabledGroups.mapTo(LinkedHashSet()) { it.customProviderCategory } }
    val chosenCount = selectedCategories.count { it in allCategories }
    val allSelected = allCategories.isNotEmpty() && chosenCount == allCategories.size
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Box(Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .widthIn(max = 720.dp)
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 12.dp)
                    .navigationBarsPadding(),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Box(
                        modifier = Modifier
                            .size(52.dp)
                            .background(MaterialTheme.colorScheme.tertiaryContainer, MaterialShapes.Cookie9Sided.toShape()),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            Icons.Filled.AutoFixHigh,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onTertiaryContainer,
                        )
                    }
                    Column(Modifier.weight(1f)) {
                        Text("Enrich specific categories", style = MaterialTheme.typography.headlineSmallEmphasized)
                        Text(
                            "Only the categories you pick run. Others stay as they are.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                if (enabledGroups.isEmpty()) {
                    Surface(
                        shape = MaterialTheme.shapes.largeIncreased,
                        color = MaterialTheme.colorScheme.errorContainer,
                        contentColor = MaterialTheme.colorScheme.onErrorContainer,
                    ) {
                        Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Icon(Icons.Filled.Warning, contentDescription = null)
                            Text(
                                "No categories have a source yet. Pick sources in Info sources first.",
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        }
                    }
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "$chosenCount of ${allCategories.size} selected",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(
                            onClick = {
                                haptic.quickClick()
                                onSelectedCategoriesChange(if (allSelected) emptySet() else allCategories)
                            },
                            shapes = ButtonDefaults.shapes(),
                        ) {
                            Text(if (allSelected) "Clear all" else "Select all")
                        }
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        enabledGroups.forEachIndexed { index, group ->
                            val category = group.customProviderCategory
                            val selected = category in selectedCategories
                            CategoryChoiceRow(
                                group = group,
                                sources = sourceNames[category].orEmpty(),
                                selected = selected,
                                first = index == 0,
                                last = index == enabledGroups.lastIndex,
                                onToggle = {
                                    haptic.quickClick()
                                    onSelectedCategoriesChange(
                                        if (selected) selectedCategories - category else selectedCategories + category,
                                    )
                                },
                            )
                        }
                    }
                }
                Button(
                    onClick = {
                        haptic.quickClick()
                        onStart()
                    },
                    enabled = chosenCount > 0,
                    modifier = Modifier.fillMaxWidth().height(56.dp),
                    shapes = ButtonDefaults.shapes(),
                ) {
                    Icon(Icons.Filled.AutoFixHigh, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                    Text(
                        text = when (chosenCount) {
                            0 -> "  Pick a category"
                            1 -> "  Enrich 1 category"
                            else -> "  Enrich $chosenCount categories"
                        },
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun CategoryChoiceRow(
    group: EnricherGroup,
    sources: List<String>,
    selected: Boolean,
    first: Boolean,
    last: Boolean,
    onToggle: () -> Unit,
) {
    val container by animateColorAsState(
        if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
        InamiMotion.current.effects(),
        label = "categoryChoiceContainer",
    )
    val top = if (first) CategoryOuterCorner else CategoryInnerCorner
    val bottom = if (last) CategoryOuterCorner else CategoryInnerCorner
    Surface(
        onClick = onToggle,
        shape = RoundedCornerShape(topStart = top, topEnd = top, bottomStart = bottom, bottomEnd = bottom),
        color = container,
        modifier = Modifier.fillMaxWidth().semantics { this.selected = selected },
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .background(
                        if (selected) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.surfaceVariant,
                        CircleShape,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    group.icon,
                    contentDescription = null,
                    tint = if (selected) MaterialTheme.colorScheme.onSecondary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(22.dp),
                )
            }
            Column(Modifier.weight(1f)) {
                Text(
                    group.title,
                    style = if (selected) MaterialTheme.typography.titleMediumEmphasized else MaterialTheme.typography.titleMedium,
                )
                Text(
                    text = sources.takeIf { it.isNotEmpty() }?.joinToString(" · ") ?: group.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Checkbox(checked = selected, onCheckedChange = { onToggle() })
        }
    }
}

private val CategoryOuterCorner = 24.dp
private val CategoryInnerCorner = 6.dp

@Composable
internal fun EnricherTestDialog(
    onDismiss: () -> Unit,
    settingsViewModel: SettingsViewModel = hiltViewModel(),
    providerTestViewModel: ProviderTestViewModel = hiltViewModel(),
) {
    val settings by settingsViewModel.settings.collectAsStateWithLifecycle()
    val state by providerTestViewModel.state.collectAsStateWithLifecycle()
    LaunchedEffect(settings.metadataEnricherOptions, settings.customMetadataProviders) {
        providerTestViewModel.open(settings.metadataEnricherOptions, settings.customMetadataProviders)
    }
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        ProviderTestScreen(
            state = state,
            onRetest = providerTestViewModel::retest,
            onNavigateUp = onDismiss,
            modifier = Modifier.fillMaxSize(),
        )
    }
}

@Composable
fun MetadataEnricherSettingsRoute(
    onNavigateUp: () -> Unit,
    modifier: Modifier = Modifier,
    settingsViewModel: SettingsViewModel = hiltViewModel(),
    customProviderViewModel: CustomProviderViewModel = hiltViewModel(),
) {
    val settings by settingsViewModel.settings.collectAsStateWithLifecycle()
    var selected by remember { mutableStateOf<Set<MetadataEnricherOption>?>(null) }
    var customProviders by remember { mutableStateOf<List<CustomMetadataProvider>?>(null) }
    var page by rememberSaveable { mutableStateOf(EnricherPage.PROVIDERS) }
    val customProviderTestState by customProviderViewModel.testState.collectAsStateWithLifecycle()
    val closeSubpage = {
        customProviderViewModel.resetTest()
        page = EnricherPage.PROVIDERS
    }
    BackHandler(enabled = page != EnricherPage.PROVIDERS, onBack = closeSubpage)
    LaunchedEffect(settings.metadataEnricherOptions) {
        if (selected == null) selected = settings.metadataEnricherOptions
        if (customProviders == null) customProviders = settings.customMetadataProviders
    }
    val motion = InamiMotion.current
    AnimatedContent(
        targetState = page,
        transitionSpec = {
            if (targetState != EnricherPage.PROVIDERS) {
                slideInHorizontally(motion.spatial()) { it } + fadeIn(motion.effects()) togetherWith slideOutHorizontally(motion.spatial()) { -it / 3 } + fadeOut(motion.effects())
            } else {
                slideInHorizontally(motion.spatial()) { -it / 3 } + fadeIn(motion.effects()) togetherWith slideOutHorizontally(motion.spatial()) { it } + fadeOut(motion.effects())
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

            EnricherPage.PROVIDERS -> MetadataEnricherSettingsScreen(
                selected = selected ?: settings.metadataEnricherOptions,
                customProviders = customProviders ?: settings.customMetadataProviders,
                youtubeEngineEnabled = settings.streamingEnabled,
                onSelectedChange = { selected = it },
                onCustomProvidersChange = { customProviders = it },
                onAddCustomProvider = { page = EnricherPage.CUSTOM_PROVIDER },
                onEnableYouTubeEngine = { settingsViewModel.setStreamingEnabled(true) },
                onUseOnlineLyrics = if (settings.lyricsSource == LyricsSource.LOCAL_ONLY || settings.lyricsSource == LyricsSource.NONE) {
                    { settingsViewModel.setLyricsSource(LyricsSource.PREFER_LOCAL) }
                } else {
                    null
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

private enum class EnricherPage { PROVIDERS, CUSTOM_PROVIDER }

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun MetadataEnricherSettingsScreen(
    selected: Set<MetadataEnricherOption>,
    customProviders: List<CustomMetadataProvider>,
    youtubeEngineEnabled: Boolean,
    /** Null while found lyrics are shown; otherwise picked lyrics sources would do nothing. */
    onUseOnlineLyrics: (() -> Unit)?,
    onSelectedChange: (Set<MetadataEnricherOption>) -> Unit,
    onCustomProvidersChange: (List<CustomMetadataProvider>) -> Unit,
    onAddCustomProvider: () -> Unit,
    onEnableYouTubeEngine: () -> Unit,
    onSave: () -> Unit,
    onNavigateUp: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptic = LocalHapticController.current
    var pendingYouTubeEngineOption by remember { mutableStateOf<MetadataEnricherOption?>(null) }
    var pendingLastFmComments by remember { mutableStateOf(false) }
    var pendingEnableAll by remember { mutableStateOf(false) }
    var showAdvancedDisclaimer by remember { mutableStateOf(false) }
    val metadataLabels = LocalProviders.current.metadataLabels
    // Hand-made sources (including HTML scraping) are a GitHub-build feature; Play only installs vetted plugins.
    val customProvidersAllowed = LocalProviders.current.channel == DistributionChannel.FULL
    val groups = remember(metadataLabels) { enricherGroups(metadataLabels) }
    val allOptions = remember(groups) { groups.flatMap { it.options }.map { it.first }.toSet() }
    val needsCare = remember(allOptions) {
        allOptions intersect setOf(MetadataEnricherOption.COMMENTS_YOUTUBE_MUSIC, MetadataEnricherOption.COMMENTS_LAST_FM)
    }
    val enabledCustomCount = customProviders.count { it.enabled }
    // Persisted selections can include options the current groups no longer offer; count only the offered ones
    // so the summary can never exceed providerCount ("25 of 24 sources selected").
    val selectedCount = (selected intersect allOptions).size + enabledCustomCount
    val providerCount = allOptions.size + customProviders.size
    val allEnabled = selected.containsAll(allOptions) && customProviders.all { it.enabled }
    val youtubeEngineAgreed = youtubeEngineEnabled ||
        MetadataEnricherOption.COMMENTS_YOUTUBE_MUSIC in selected ||
        MetadataEnricherOption.COMMENTS_SOUNDCLOUD in selected
    val selectedProgress by animateFloatAsState(
        targetValue = selectedCount.toFloat() / providerCount.coerceAtLeast(1),
        animationSpec = InamiMotion.current.spatial(),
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
            InamiTopBar(
                title = "Info sources",
                onNavigateUp = onNavigateUp,
                navigationLabel = "Back",
            )
        },
        bottomBar = {
            Surface(tonalElevation = 3.dp, shadowElevation = 12.dp) {
                Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), contentAlignment = Alignment.Center) {
                    Button(
                        onClick = onSave,
                        modifier = Modifier.fillMaxWidth().widthIn(max = 720.dp).animateContentSize(InamiMotion.current.spatial()),
                        shapes = ButtonDefaults.shapes(),
                    ) {
                        Icon(Icons.Filled.Check, contentDescription = null)
                        AnimatedContent(
                            targetState = selectedCount,
                            transitionSpec = InamiMotion.current.crossfade(),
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
                                    "More sources per category means fewer misses",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                )
                                AnimatedContent(
                                    targetState = selectedCount,
                                    transitionSpec = InamiMotion.current.crossfade(),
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
                                } else if (needsCare.isEmpty()) {
                                    onSelectedChange(allOptions)
                                    onCustomProvidersChange(customProviders.map { it.copy(enabled = true) })
                                } else {
                                    pendingEnableAll = true
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                            shapes = ButtonDefaults.shapes(),
                        ) {
                            AnimatedContent(
                                targetState = allEnabled,
                                transitionSpec = InamiMotion.current.crossfade(),
                                label = "toggle all label",
                            ) { enabled ->
                                Text(if (enabled) "Disable everything" else "Enable everything")
                            }
                        }
                    }
                }
                if (allOptions.isEmpty()) {
                    item(key = "no-sources") {
                        SettingsNote("No sources installed yet. Pick the lyrics, artwork and tag sources you want in Settings › Metadata › Plugins; they show up here.")
                    }
                }
                groups.forEach { group ->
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
                            modifier = Modifier.animateContentSize(InamiMotion.current.spatial()),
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
                                            shape = MaterialTheme.shapes.extraLargeIncreased,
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
                                            shape = MaterialTheme.shapes.extraLargeIncreased,
                                            selected = provider.enabled,
                                            onClick = {
                                                onCustomProvidersChange(
                                                    customProviders.map {
                                                        if (it.id == provider.id) it.copy(enabled = !it.enabled) else it
                                                    },
                                                )
                                            },
                                            label = {
                                                // Plugins carry a "plugin:" id; everything else was typed by the user.
                                                Text(if (provider.id.startsWith("plugin:")) provider.name else "${provider.name} · added by you")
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
                                if (group.customProviderCategory == CustomProviderCategory.LYRICS) {
                                    AnimatedVisibility(visible = enabledCount > 0 && onUseOnlineLyrics != null) {
                                        FeatureLineContent(
                                            text = FeatureLineText("Lyrics come from your own files only, so these aren't used yet", "Use them"),
                                            modifier = Modifier.background(
                                                MaterialTheme.colorScheme.surfaceContainerHigh,
                                                MaterialTheme.shapes.small,
                                            ),
                                        ) {
                                            haptic.quickClick()
                                            onUseOnlineLyrics?.invoke()
                                        }
                                    }
                                }
                                if (group.customProviderCategory == CustomProviderCategory.ARTIST_COVERS &&
                                    MetadataEnricherOption.ARTIST_IMAGES_WIKIMEDIA in selected
                                ) {
                                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                                        WikimediaCreditsButton()
                                    }
                                }
                            }
                        }
                    }
                }
                if (customProvidersAllowed) item(key = "add-custom-provider") {
                    Surface(
                        shape = MaterialTheme.shapes.large,
                        color = if (showAdvancedDisclaimer) {
                            MaterialTheme.colorScheme.errorContainer
                        } else {
                            MaterialTheme.colorScheme.surfaceContainer
                        },
                        modifier = Modifier.fillMaxWidth().animateContentSize(InamiMotion.current.spatial()),
                    ) {
                        AnimatedContent(
                            targetState = showAdvancedDisclaimer,
                            transitionSpec = InamiMotion.current.crossfade(),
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
                                            "Connect a JSON, HTML or plain-text source.",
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
                    buildString {
                        append(if (needsCare.size == 1) "This includes a provider" else "This includes providers")
                        append(" that need a little extra care:")
                        if (MetadataEnricherOption.COMMENTS_YOUTUBE_MUSIC in needsCare) {
                            append("\n\n• YouTube Music comments will turn on YouTube and update yt-dlp. ")
                            append("You are responsible for complying with the laws and service terms in your region.")
                        }
                        if (MetadataEnricherOption.COMMENTS_LAST_FM in needsCare) {
                            append("\n\n• Last.fm comments are not recommended for large libraries. Last.fm is a ")
                            append("comparatively small community service, so please use it sparingly and respectfully.")
                        }
                    },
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
                    if (MetadataEnricherOption.COMMENTS_YOUTUBE_MUSIC in needsCare) onEnableYouTubeEngine()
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
                    "$sourceName comments come from YouTube. Continuing will also " +
                        "turn on YouTube and update yt-dlp. You are responsible for complying " +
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
                    "Last.fm is a small service. Use it sparingly, or pick another comments provider.",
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
