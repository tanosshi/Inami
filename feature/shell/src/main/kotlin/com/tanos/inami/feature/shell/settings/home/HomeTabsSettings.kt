package com.tanos.inami.feature.shell.settings.home

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Tab
import androidx.compose.material.icons.rounded.ViewAgenda
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import com.tanos.inami.designsystem.component.InamiConnectedChoiceGroup
import com.tanos.inami.feature.shell.R
import com.tanos.inami.feature.shell.settings.HomeSettingsContent
import com.tanos.inami.feature.shell.settings.LibraryLayoutSettings
import com.tanos.inami.feature.shell.settings.LocalSettingsSearchTargetTitle
import com.tanos.inami.feature.shell.settings.PlaylistDisplaySettings
import com.tanos.inami.feature.shell.settings.SettingsCategory
import com.tanos.inami.feature.shell.settings.SettingsGroupedColumn
import com.tanos.inami.feature.shell.settings.SettingsPlainItem
import com.tanos.inami.feature.shell.settings.SettingsSubheader
import com.tanos.inami.feature.shell.settings.SettingsViewModel
import com.tanos.inami.feature.shell.settings.TabsSettingsContent
import com.tanos.inami.feature.shell.settings.fadeThroughSpec
import com.tanos.inami.model.AppSettings

/** The three things "Home & tabs" is about. [searchTitles] are the search results that lead into each. */
internal enum class HomePart(val label: String, val icon: ImageVector, val searchTitles: Set<String>) {
    HOME(
        "Home",
        Icons.Rounded.Home,
        setOf(
            "Home style", "Grow Home with me", "New releases", "Your week", "A line for today", "Forgotten favourites", "Almost there",
            "Match my pace", "Still unheard",
        ),
    ),
    TABS(
        "Tabs",
        Icons.Rounded.Tab,
        setOf("Manage tabs", "Show tab labels", "Tab indicator", "Navigation layout", "Bottom bar style", "Side bar style"),
    ),
    LISTS(
        "Lists",
        Icons.Rounded.ViewAgenda,
        setOf("Albums tab", "Artists tab", "Artist photo shape", "Playlist page", "Show album covers"),
    ),
    ;

    companion object {
        fun holding(searchTitle: String?): HomePart? = entries.firstOrNull { searchTitle in it.searchTitles }
    }
}

@Composable
internal fun HomeTabsSettings(
    settings: AppSettings,
    onOpenCategory: (SettingsCategory, String?) -> Unit,
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val target = HomePart.holding(LocalSettingsSearchTargetTitle.current)
    var part by rememberSaveable { mutableStateOf(target ?: HomePart.HOME) }
    LaunchedEffect(target) { if (target != null) part = target }
    SettingsPlainItem {
        InamiConnectedChoiceGroup(
            options = HomePart.entries,
            selected = part,
            onSelect = { part = it },
            label = HomePart::label,
            icon = HomePart::icon,
            modifier = Modifier.fillMaxWidth(),
        )
    }
    SettingsPlainItem {
        AnimatedContent(targetState = part, transitionSpec = fadeThroughSpec(), label = "homePart") { shown ->
            SettingsGroupedColumn {
                when (shown) {
                    HomePart.HOME -> HomeSettingsContent(onOpenCategory = onOpenCategory)
                    HomePart.TABS -> TabsSettingsContent(settings, viewModel)
                    HomePart.LISTS -> {
                        SettingsSubheader(stringResource(R.string.settings_library_tabs))
                        LibraryLayoutSettings()
                        SettingsSubheader(stringResource(R.string.settings_opened_playlists_and_albums))
                        PlaylistDisplaySettings(
                            showCovers = settings.playlistShowCovers,
                            onShowCoversChange = viewModel::setPlaylistShowCovers,
                        )
                    }
                }
            }
        }
    }
}
