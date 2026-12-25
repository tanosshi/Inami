package com.tanos.inami.feature.shell.settings

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.component.InamiTooltip
import com.tanos.inami.designsystem.component.PullSearchState
import com.tanos.inami.designsystem.component.rememberPullSearchState
import com.tanos.inami.designsystem.component.scrollTopFade
import com.tanos.inami.feature.shell.R
import com.tanos.inami.feature.shell.nav.passTouchesThroughWhile
import com.tanos.inami.feature.shell.settings.directory.SettingsDirectoryViewModel
import com.tanos.inami.feature.shell.settings.explore.FeaturePlace
import com.tanos.inami.feature.shell.settings.explore.exploreFeatures
import com.tanos.inami.feature.shell.settings.explore.explorePage
import com.tanos.inami.feature.shell.settings.explore.exploreSearchKey
import com.tanos.inami.feature.streaming.download.DownloadItem
import com.tanos.inami.feature.streaming.download.DownloadsViewModel
import com.tanos.inami.model.DownloadState
import com.tanos.inami.provider.ui.LocalOpenProviderRoute
import com.tanos.inami.provider.ui.LocalProviders

val LocalSettingsSectionTelemetry = staticCompositionLocalOf<(String) -> Unit> { {} }

/** Title of the row a search result or link points at. That row scrolls into view and flashes. */
internal val LocalSettingsSearchTargetTitle = staticCompositionLocalOf<String?> { null }

/**
 * The directory, the search and the frame around a page. What a page holds comes from [page]; one with a frame of its
 * own, see [hasOwnFrame], comes from [framedPage] and gets no way back while the directory is next to it.
 */
@Composable
internal fun SettingsScreen(
    selectedCategory: SettingsCategory?,
    selectedSettingId: String?,
    searchActive: Boolean,
    onSearchActiveChange: (Boolean) -> Unit,
    onOpenCategory: (SettingsCategory, String?) -> Unit,
    onSelectCategory: (SettingsCategory, String?) -> Unit,
    onNavigateUp: () -> Unit,
    allowTwoPane: Boolean,
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
    onSearchAction: (SettingsSearchAction) -> Unit = {},
    onRunSetupAgain: () -> Unit = {},
    framedPage: @Composable (SettingsCategory, onNavigateUp: (() -> Unit)?) -> Unit = { _, _ -> },
    page: @Composable (SettingsCategory) -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    val directoryListState = rememberSaveable(saver = LazyListState.Saver) { LazyListState() }
    LaunchedEffect(searchActive) { if (!searchActive) query = "" }

    AnimatedContent(targetState = searchActive, transitionSpec = fadeThroughSpec(), label = "settingsSearch") { searching ->
        if (searching) {
            SettingsSearch(
                query = query,
                onQueryChange = { query = it },
                contentPadding = contentPadding,
                onClose = { onSearchActiveChange(false) },
                onOpenCategory = onOpenCategory,
                onAction = onSearchAction,
                modifier = modifier,
            )
            return@AnimatedContent
        }
        val directory: @Composable (Modifier) -> Unit = { paneModifier ->
            SettingsDirectoryPane(
                listState = directoryListState,
                selected = selectedCategory.takeIf { allowTwoPane },
                contentPadding = contentPadding,
                onOpenSearch = { onSearchActiveChange(true) },
                onOpenCategory = { onSelectCategory(it, null) },
                modifier = paneModifier,
            )
        }
        val pagePane: @Composable (SettingsCategory, Modifier, Boolean) -> Unit = { category, paneModifier, showBack ->
            val target = remember(selectedSettingId) { settingsSearchEntries.firstOrNull { it.key == selectedSettingId }?.target }
            // A page that is sliding away must not jump to the row the next page opens at.
            CompositionLocalProvider(LocalSettingsSearchTargetTitle provides target.takeIf { category == selectedCategory }) {
                if (category.hasOwnFrame) {
                    Box(paneModifier.padding(contentPadding).consumeWindowInsets(contentPadding)) {
                        framedPage(category, onNavigateUp.takeIf { showBack })
                    }
                } else {
                    SettingsPagePane(category, showBack, contentPadding, onNavigateUp, onOpenCategory, onRunSetupAgain, paneModifier) {
                        page(category)
                    }
                }
            }
        }
        if (allowTwoPane) {
            Row(modifier.fillMaxSize()) {
                directory(Modifier.weight(0.42f).fillMaxSize())
                VerticalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Box(Modifier.weight(0.58f).fillMaxSize()) {
                    if (selectedCategory == null) {
                        SettingsCategoryPlaceholder(Modifier.align(Alignment.Center))
                    } else {
                        pagePane(selectedCategory, Modifier.align(Alignment.TopCenter).widthIn(max = 720.dp).fillMaxSize(), false)
                    }
                }
            }
        } else {
            val motion = InamiMotion.current
            AnimatedContent(
                targetState = selectedCategory,
                transitionSpec = {
                    val deeper = targetState != null
                    val enter = slideInHorizontally(motion.spatial()) { if (deeper) it / 4 else -it / 6 } + fadeIn(motion.effects())
                    val exit = slideOutHorizontally(motion.spatial()) { if (deeper) -it / 6 else it / 4 } + fadeOut(motion.effects())
                    enter togetherWith exit
                },
                contentKey = { it?.name ?: "settings-directory" },
                label = "settingsPage",
            ) { category ->
                val paneModifier = modifier.passTouchesThroughWhile { transition.targetState == EnterExitState.PostExit }
                if (category == null) directory(paneModifier) else pagePane(category, paneModifier, true)
            }
        }
    }
}

@Composable
private fun SettingsSearch(
    query: String,
    onQueryChange: (String) -> Unit,
    contentPadding: PaddingValues,
    onClose: () -> Unit,
    onOpenCategory: (SettingsCategory, String?) -> Unit,
    onAction: (SettingsSearchAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    val openRoute = LocalOpenProviderRoute.current
    SettingsSearchContent(query, onQueryChange, contentPadding, modifier) { entry ->
        val open = {
            onClose()
            when (val place = exploreFeatures.firstOrNull { exploreSearchKey(it) == entry.key }?.place) {
                is FeaturePlace.Page -> openRoute(place.route)
                is FeaturePlace.Setting -> onOpenCategory(place.page, place.key)
                FeaturePlace.SleepSheet, null -> onOpenCategory(entry.category, entry.key)
            }
        }
        val action = entry.action
        SettingsSearchActionRow(
            title = entry.title,
            description = entry.description,
            actionLabel = action?.label ?: stringResource(R.string.settings_open_2),
            onOpen = open,
            onAction = {
                action?.let(onAction)
                open()
            },
        )
    }
}

@Composable
private fun SettingsDirectoryPane(
    listState: LazyListState,
    selected: SettingsCategory?,
    contentPadding: PaddingValues,
    onOpenSearch: () -> Unit,
    onOpenCategory: (SettingsCategory) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: SettingsDirectoryViewModel = hiltViewModel(),
    downloads: DownloadsViewModel = hiltViewModel(),
) {
    val providers = LocalProviders.current
    val lines = viewModel.lines.collectAsStateWithLifecycle()
    val budsSeen by viewModel.galaxyBudsSeen.collectAsStateWithLifecycle()
    val rows = remember(providers, budsSeen) { settingsDirectoryRows(providers, budsSeen) }
    val downloadState by downloads.uiState.collectAsStateWithLifecycle()
    val active = remember(downloadState.items) { downloadState.items.activeDownloads() }
    val pullSearch = rememberPullSearchState(gate = { !listState.canScrollBackward }) { onOpenSearch() }
    val onSectionOpened = LocalSettingsSectionTelemetry.current
    val links = LocalSettingsLinks.current
    Box(modifier) {
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxWidth()
                .nestedScroll(pullSearch)
                .padding(contentPadding)
                .padding(horizontal = 16.dp),
            contentPadding = PaddingValues(top = 6.dp, bottom = 24.dp),
        ) {
            if (active.isNotEmpty()) {
                item(key = "downloads") {
                    val progress = active.averageProgress()
                    InamiSettingsIntroCard(
                        modifier = Modifier.padding(top = 8.dp).animateItem(),
                        title = stringResource(R.string.settings_downloads_are_in_progress),
                        subtitle = stringResource(R.string.settings_active_overall, active.size, (progress * 100).toInt()),
                        onClick = links.downloads,
                        progress = progress,
                    )
                }
            }
            item(key = "adaptive") {
                AdaptiveDirectoryItems(
                    showPendingCard = active.isEmpty(),
                    onOpenAdaptive = { onOpenCategory(SettingsCategory.ADAPTIVE) },
                    onOpenCategory = { category ->
                        onSectionOpened(category.title)
                        onOpenCategory(category)
                    },
                )
            }
            settingsDirectory(rows = rows, lines = lines, selected = selected, onOpenCategory = onOpenCategory)
        }
        PullSearchHint(pullSearch, Modifier.align(Alignment.TopCenter).padding(top = 10.dp))
    }
}

@Composable
private fun SettingsPagePane(
    category: SettingsCategory,
    showBack: Boolean,
    contentPadding: PaddingValues,
    onNavigateUp: () -> Unit,
    onOpenCategory: (SettingsCategory, String?) -> Unit,
    onRunSetupAgain: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val providers = LocalProviders.current
    val listState = rememberLazyListState()
    Box(modifier) {
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxWidth()
                .padding(contentPadding)
                .padding(horizontal = 16.dp)
                .scrollTopFade(listState),
            contentPadding = PaddingValues(top = 6.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item(key = "category-header-${category.name}") { SettingsCategoryHeader(category, showBack, onNavigateUp) }
            when {
                category == SettingsCategory.EXPLORE -> explorePage(providers, onOpenCategory, onRunSetupAgain)
                category.isAvailable(providers) -> item(key = "content-${category.name}") {
                    CompositionLocalProvider(LocalSettingsGroupTint provides category.groupTint()) {
                        SettingsGroupedColumn {
                            if (category in OnlinePages) OfflineNotice()
                            content()
                        }
                    }
                }
            }
        }
    }
}

private fun List<DownloadItem>.activeDownloads(): List<DownloadItem> = filter {
    it.state is DownloadState.Queued || it.state is DownloadState.Running
}

private fun List<DownloadItem>.averageProgress(): Float = if (isEmpty()) {
    0f
} else {
    sumOf { ((it.state as? DownloadState.Running)?.progress?.coerceIn(0f, 1f) ?: 0f).toDouble() }.toFloat() / size
}

@Composable
private fun PullSearchHint(state: PullSearchState, modifier: Modifier = Modifier) {
    val progress = state.progress
    val alpha = ((progress - 0.25f) / 0.65f).coerceIn(0f, 1f)
    if (alpha <= 0f) return
    val motion = InamiMotion.current
    val colors = MaterialTheme.colorScheme
    val container by animateColorAsState(
        targetValue = if (state.armed) colors.primary else colors.surfaceContainerHigh,
        animationSpec = motion.effects(),
        label = "pullSearchContainer",
    )
    val content by animateColorAsState(
        targetValue = if (state.armed) colors.onPrimary else colors.onSurfaceVariant,
        animationSpec = motion.effects(),
        label = "pullSearchContent",
    )
    Row(
        modifier = modifier
            .graphicsLayer {
                this.alpha = alpha
                val scale = 0.85f + 0.15f * progress
                scaleX = scale
                scaleY = scale
            }
            .clip(CircleShape)
            .background(container)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(imageVector = Icons.Filled.Search, contentDescription = null, tint = content, modifier = Modifier.size(18.dp))
        Text(stringResource(R.string.settings_search_settings), color = content, style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
private fun SettingsCategoryHeader(category: SettingsCategory, showBack: Boolean, onNavigateUp: () -> Unit) {
    val target = LocalSettingsSearchTargetTitle.current
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (showBack) {
            InamiTooltip(stringResource(R.string.settings_back_to_settings)) {
                IconButton(onClick = onNavigateUp, shapes = IconButtonDefaults.shapes()) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.settings_back_to_settings))
                }
            }
        }
        val (tileContainer, tileTint) = settingsToneColors(category.groupTint())
        SettingsIconTile(settingsCategoryIcon(category), tileContainer, tileTint)
        Column(Modifier.weight(1f)) {
            Text(text = category.title, style = MaterialTheme.typography.headlineSmallEmphasized)
            Text(
                text = category.description,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (target != null) {
                Text(
                    text = stringResource(R.string.settings_opened_at, target),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
    }
}

@Composable
private fun SettingsCategoryPlaceholder(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.padding(32.dp).widthIn(max = 420.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SettingsIconTile(
            Icons.Filled.Settings,
            MaterialTheme.colorScheme.secondaryContainer,
            MaterialTheme.colorScheme.onSecondaryContainer,
        )
        Text(text = stringResource(R.string.settings_pick_a_page), style = MaterialTheme.typography.titleLargeEmphasized, textAlign = TextAlign.Center)
        Text(
            text = stringResource(R.string.settings_it_opens_here_next_to_the_list),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}
