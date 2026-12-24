package com.tanos.inami.feature.shell.settings

import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.SearchOff
import com.tanos.inami.designsystem.component.InamiEmptyState
import com.tanos.inami.designsystem.component.InamiSearchField
import com.tanos.inami.provider.ui.LocalProviders
import androidx.compose.foundation.lazy.rememberLazyListState
import com.tanos.inami.designsystem.InamiMotion
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.component.scrollTopFade
import com.tanos.inami.designsystem.LocalHapticController

@Composable
internal fun SettingsSearchActionRow(
    title: String,
    description: String,
    actionLabel: String,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val haptic = LocalHapticController.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        OutlinedButton(onClick = { haptic.quickClick(); onClick() }, enabled = enabled, shapes = ButtonDefaults.shapes()) {
            Text(actionLabel)
        }
    }
}

@Composable
internal fun SettingsSearchContent(
    query: String,
    onQueryChange: (String) -> Unit,
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
    itemContent: @Composable (SettingsSearchEntry) -> Unit,
) {
    val haptic = LocalHapticController.current
    val motion = InamiMotion.current
    val focusRequester = remember { FocusRequester() }
    val providers = LocalProviders.current
    val notAvailableYet = remember(query) { settingsFeatureNotAvailableYet(query) }
    val results = remember(query, notAvailableYet, providers) {
        if (notAvailableYet != null) emptyList() else searchSettings(query) { it.isAvailable(providers) }
    }
    val groupedResults = remember(results) { results.groupBy { it.category } }

    LaunchedEffect(Unit) {
        focusRequester.requestFocus()
    }

    val listState = rememberLazyListState()
    LazyColumn(
        modifier = modifier
            .fillMaxWidth()
            .padding(contentPadding)
            .padding(horizontal = 16.dp)
            .scrollTopFade(listState),
        state = listState,
        contentPadding = PaddingValues(top = 6.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item(key = "settings-search-field") {
            InamiSearchField(
                query = query,
                onQueryChange = onQueryChange,
                placeholder = "Search settings",
                modifier = Modifier.focusRequester(focusRequester),
            )
        }

        item(key = "settings-search-results") {
            AnimatedContent(
                targetState = groupedResults,
                transitionSpec = {
                    (fadeIn(motion.effects()) + slideInVertically(motion.spatial()) { it / 12 })
                        .togetherWith(
                            fadeOut(motion.fastEffects()) + slideOutVertically(motion.fastSpatial()) { -it / 16 },
                        )
                },
                contentKey = { groups ->
                    groups.values.flatten().joinToString(separator = ":") { it.key }
                },
                label = "Settings search results",
            ) { groups ->
                if (groups.isEmpty()) {
                    InamiEmptyState(
                        message = notAvailableYet?.let { "$it isn't in Inami yet" } ?: "No settings found",
                        icon = if (notAvailableYet != null) Icons.Outlined.Schedule else Icons.Outlined.SearchOff,
                        hint = if (notAvailableYet != null) "It may come in a later version." else "Try a different word or phrase.",
                        compact = true,
                        modifier = Modifier.padding(vertical = 24.dp),
                    )
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        groups.forEach { (category, entries) ->
                            SettingsSearchSection(
                                title = category.title,
                                entries = entries,
                                itemContent = itemContent,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsSearchSection(
    title: String,
    entries: List<SettingsSearchEntry>,
    itemContent: @Composable (SettingsSearchEntry) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp)
                .semantics { heading() },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = title,
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.titleMedium,
            )
            Text(
                text = entries.size.toString(),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.largeIncreased,
            color = MaterialTheme.colorScheme.surfaceContainer,
        ) {
            Column {
                entries.forEachIndexed { index, entry ->
                    Column(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                    ) {
                        itemContent(entry)
                    }
                    if (index != entries.lastIndex) {
                        HorizontalDivider(
                            modifier = Modifier.padding(horizontal = 16.dp),
                            color = MaterialTheme.colorScheme.outlineVariant,
                        )
                    }
                }
            }
        }
    }
}
