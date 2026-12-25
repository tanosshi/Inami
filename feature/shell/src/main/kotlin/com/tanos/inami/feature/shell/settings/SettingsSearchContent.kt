package com.tanos.inami.feature.shell.settings

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.SearchOff
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.InamiEmptyState
import com.tanos.inami.designsystem.component.InamiSearchField
import com.tanos.inami.designsystem.component.scrollTopFade
import com.tanos.inami.designsystem.theme.cardShapes
import com.tanos.inami.feature.shell.R
import com.tanos.inami.provider.ui.LocalProviders
import com.tanos.inami.provider.ui.ProviderEnvironment
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun SettingsSearchActionRow(
    title: String,
    description: String,
    actionLabel: String,
    onOpen: () -> Unit,
    onAction: () -> Unit = onOpen,
) {
    val haptic = LocalHapticController.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { haptic.quickClick(); onOpen() }
            .padding(horizontal = 16.dp, vertical = 14.dp),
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
        OutlinedButton(onClick = { haptic.quickClick(); onAction() }, shapes = ButtonDefaults.shapes()) {
            Text(actionLabel)
        }
    }
}

private class SettingsSearchAnswer(val groups: Map<SettingsCategory, List<SettingsSearchEntry>>, val notAvailableYet: String?) {
    /** Two answers with the same rows are the same answer, whatever was typed to get them. */
    val key: String = notAvailableYet ?: groups.values.flatten().joinToString(":") { it.key }
}

private fun answerSettingsSearch(query: String, providers: ProviderEnvironment): SettingsSearchAnswer {
    val notAvailableYet = settingsFeatureNotAvailableYet(query)
    val results = if (notAvailableYet != null) emptyList() else searchSettings(query) { it.isAvailable(providers) }
    return SettingsSearchAnswer(results.groupBy { it.category }, notAvailableYet)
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
    // The last answer stays up while the next one is worked out, so typing never blanks the list.
    val answer by produceState<SettingsSearchAnswer?>(null, query, providers) {
        value = withContext(Dispatchers.Default) { answerSettingsSearch(query, providers) }
    }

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
                placeholder = stringResource(R.string.settings_search_settings),
                modifier = Modifier.focusRequester(focusRequester),
            )
        }

        item(key = "settings-search-results") {
            AnimatedContent(
                targetState = answer,
                transitionSpec = {
                    (fadeIn(motion.effects()) + slideInVertically(motion.spatial()) { it / 12 })
                        .togetherWith(
                            fadeOut(motion.fastEffects()) + slideOutVertically(motion.fastSpatial()) { -it / 16 },
                        )
                },
                contentKey = { it?.key },
                label = "Settings search results",
            ) { shown ->
                val notAvailableYet = shown?.notAvailableYet
                if (shown == null) {
                    Spacer(Modifier.fillMaxWidth())
                } else if (shown.groups.isEmpty()) {
                    InamiEmptyState(
                        message = notAvailableYet?.let { stringResource(R.string.settings_isnt_in_inami_yet, it) } ?: stringResource(R.string.settings_no_settings_found),
                        icon = if (notAvailableYet != null) Icons.Outlined.Schedule else Icons.Outlined.SearchOff,
                        hint = if (notAvailableYet != null) stringResource(R.string.settings_it_may_come_in_a_later_version) else stringResource(R.string.settings_try_a_different_word_or_phrase),
                        compact = true,
                        modifier = Modifier.padding(vertical = 24.dp),
                    )
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        shown.groups.forEach { (category, entries) ->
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
            shape = cardShapes.largeIncreased,
            color = MaterialTheme.colorScheme.surfaceContainer,
        ) {
            Column {
                entries.forEachIndexed { index, entry ->
                    itemContent(entry)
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
