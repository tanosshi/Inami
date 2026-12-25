package com.tanos.inami.feature.shell.settings.explore

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.feature.player.ambience.SleepSheet
import com.tanos.inami.feature.shell.R
import com.tanos.inami.feature.shell.settings.LocalSettingsGroupTint
import com.tanos.inami.feature.shell.settings.SettingsCategory
import com.tanos.inami.feature.shell.settings.SettingsGroupedColumn
import com.tanos.inami.feature.shell.settings.SettingsNavigationRow
import com.tanos.inami.feature.shell.settings.SettingsSubheader
import com.tanos.inami.feature.shell.settings.songinfo.BigNumber
import com.tanos.inami.provider.ui.LocalOpenProviderRoute
import com.tanos.inami.provider.ui.LocalProviders
import com.tanos.inami.provider.ui.ProviderEnvironment

/** One lazy item per group, so opening the page doesn't build forty rows at once. */
internal fun LazyListScope.explorePage(
    providers: ProviderEnvironment,
    onOpenSetting: (SettingsCategory, String?) -> Unit,
    onRunSetupAgain: () -> Unit,
) {
    item(key = "explore-count") { ExploreCount() }
    item(key = "explore-setup") {
        SettingsGroupedColumn {
            SettingsNavigationRow(
                icon = Icons.Rounded.RestartAlt,
                title = "Setup guide",
                subtitle = "Pick again what you want to do with Inami",
                onClick = onRunSetupAgain,
            )
        }
    }
    ExploreGroup.entries.forEach { group ->
        val features = exploreFeatures.filter { it.group == group && it.requires(providers) }
        if (features.isNotEmpty()) {
            item(key = "explore-${group.name}", contentType = "explore-group") {
                CompositionLocalProvider(LocalSettingsGroupTint provides group.tint) {
                    ExploreRows(group, features, onOpenSetting)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ExploreCount(viewModel: ExploreViewModel = hiltViewModel()) {
    val facts by viewModel.facts.collectAsStateWithLifecycle()
    val providers = LocalProviders.current
    val states = remember(facts, providers) { facts?.let { now -> exploreFeatures.filter { it.requires(providers) }.map { it.state(now) } } }
    Box(Modifier.fillMaxWidth().padding(horizontal = 8.dp), contentAlignment = Alignment.CenterStart) {
        if (states == null) {
            LoadingIndicator()
        } else {
            val on = states.count { it == FeatureState.On }
            val toTry = states.count { it == FeatureState.SetUp || it == FeatureState.Ready }
            BigNumber(on, if (toTry == 0) stringResource(R.string.settings_features_on_thats_all_of_them) else stringResource(R.string.settings_features_on_more_to_try, toTry))
        }
    }
}

@Composable
private fun ExploreRows(
    group: ExploreGroup,
    features: List<FeatureEntry>,
    onOpenSetting: (SettingsCategory, String?) -> Unit,
    viewModel: ExploreViewModel = hiltViewModel(),
) {
    val facts by viewModel.facts.collectAsStateWithLifecycle()
    val openPage = LocalOpenProviderRoute.current
    var sleeping by rememberSaveable { mutableStateOf(false) }
    SettingsGroupedColumn {
        SettingsSubheader(group.title)
        features.forEach { feature ->
            val state = remember(facts, feature) { facts?.let(feature.state) }
            SettingsNavigationRow(
                icon = feature.icon,
                title = feature.title,
                subtitle = (state as? FeatureState.NotHere)?.reason ?: feature.sentence,
                enabled = state !is FeatureState.NotHere,
                onClick = {
                    when (val place = feature.place) {
                        is FeaturePlace.Setting -> onOpenSetting(place.page, place.key)
                        is FeaturePlace.Page -> openPage(place.route)
                        FeaturePlace.SleepSheet -> sleeping = true
                    }
                },
                trailing = { FeatureStateLabel(state) },
            )
        }
    }
    if (sleeping) SleepSheet(onDismiss = { sleeping = false })
}

@Composable
private fun FeatureStateLabel(state: FeatureState?) {
    when (state) {
        FeatureState.On -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Icon(Icons.Rounded.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
            Text(stringResource(R.string.settings_on_2), style = MaterialTheme.typography.labelLargeEmphasized, color = MaterialTheme.colorScheme.primary)
        }
        FeatureState.SetUp -> Text(
            stringResource(R.string.shell_set_up),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        FeatureState.Ready -> Icon(
            Icons.Rounded.ChevronRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        is FeatureState.NotHere, null -> Unit
    }
}
