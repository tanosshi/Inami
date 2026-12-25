package com.tanos.inami.feature.shell.setup

import androidx.compose.material.icons.rounded.Explore
import androidx.compose.ui.res.stringResource
import com.tanos.inami.designsystem.health.OpenNeeds
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.unit.dp
import com.tanos.inami.feature.shell.R
import com.tanos.inami.model.ColorSource
import com.tanos.inami.model.SongTransition
import com.tanos.inami.model.colorSource
import com.tanos.inami.model.songTransition
import com.tanos.inami.provider.ui.LocalProviders
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Celebration
import androidx.compose.material.icons.rounded.Done
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.SegmentedListItem
import com.tanos.inami.designsystem.isDynamicColorSupported
import com.tanos.inami.feature.shell.settings.enricherGroups
import com.tanos.inami.model.AnimationSpeed
import com.tanos.inami.model.AppSettings
import com.tanos.inami.feature.shell.settings.activeLook
import com.tanos.inami.feature.shell.settings.name
import com.tanos.inami.model.NavMode
import com.tanos.inami.model.ProfileUiState
import com.tanos.inami.model.ThemeMode
import java.text.NumberFormat

private val roundupSatellites = listOf(
    OrbitSatellite(Icons.Rounded.MusicNote, MaterialShapes.Cookie6Sided),
    OrbitSatellite(Icons.Rounded.Favorite, MaterialShapes.Heart),
    OrbitSatellite(Icons.Rounded.Celebration, MaterialShapes.Clover4Leaf),
)

@Composable
internal fun SetupRoundupPage(
    settings: AppSettings,
    viewModel: SetupViewModel,
    importState: ImportUiState,
    lastFmProfile: ProfileUiState,
    onExplore: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptic = LocalHapticController.current
    val songCount by viewModel.songCount.collectAsStateWithLifecycle()
    val folders by viewModel.folders.collectAsStateWithLifecycle()
    val pendingAutoEnrich by viewModel.autoEnrich.collectAsStateWithLifecycle()
    val currentPage by viewModel.page.collectAsStateWithLifecycle()
    val formatter = remember { NumberFormat.getIntegerInstance() }
    val pages by viewModel.pages.collectAsStateWithLifecycle()
    val goals by viewModel.goals.collectAsStateWithLifecycle()
    val providers = LocalProviders.current
    val rows = remember(pages) { pages - setOf(SetupPage.WELCOME, SetupPage.ROUNDUP) }
    val summary: (SetupPage) -> String = { page ->
        when (page) {
            SetupPage.LIBRARY -> listOfNotNull(
                if (songCount > 0) "${formatter.format(songCount)} songs" else "No songs yet",
                plural(folders.size, "folder").takeIf { folders.isNotEmpty() },
            ).joinToString(" · ")
            SetupPage.IMPORT -> importState.receipts.joinToString(" · ") { it.title }.ifEmpty { "Nothing imported" }
            SetupPage.GOALS -> goals.joinToString(" · ") { it.text(providers.hasProviders).title }.ifEmpty { "Play my music" }
            SetupPage.SOULSEEK -> if (settings.soulseekEnabled) "On" else "Not set up"
            SetupPage.SOUND -> "Full quality"
            SetupPage.RELAX -> if (settings.ambience.keepPlayingWithMedia) "On their own or under your music" else "Pause while music plays"
            SetupPage.LYRICS -> listOfNotNull(
                lyricsSourceLabel(settings.lyricsSource),
                "word by word".takeIf { settings.wordSyncedLyrics },
                "translated".takeIf { settings.autoTranslateLyrics },
            ).joinToString(" · ")
            SetupPage.SOURCES -> listOfNotNull(
                "YouTube Music".takeIf { settings.streamingEnabled },
                "SoundCloud".takeIf { settings.soundCloudSearchEnabled },
                "Soulseek".takeIf { settings.soulseekEnabled },
            ).joinToString(", ").ifEmpty { "Local library only" }
            SetupPage.LAST_FM -> if (lastFmProfile.isLoggedIn) {
                "Logged in as ${lastFmProfile.username}" + if (settings.scrobblingEnabled) " · scrobbling" else ""
            } else {
                "Not logged in"
            }
            SetupPage.PERSONALIZE -> listOfNotNull(
                when (settings.themeMode) {
                    ThemeMode.SYSTEM -> "Device theme"
                    ThemeMode.LIGHT -> "Light"
                    ThemeMode.DARK -> "Dark"
                },
                "AMOLED".takeIf { settings.amoledDark && settings.themeMode != ThemeMode.LIGHT },
                when (settings.colorSource(isDynamicColorSupported)) {
                    ColorSource.ALBUM_COVER -> "album colours"
                    ColorSource.WALLPAPER -> "wallpaper colours"
                    ColorSource.MY_COLOR -> null
                },
                "vibrations".takeIf { settings.expressiveVibrationsEnabled },
                "smart shuffle".takeIf { settings.smartShuffleEnabled },
                when (settings.songTransition) {
                    SongTransition.NONE -> null
                    SongTransition.GAPLESS -> "gapless"
                    SongTransition.CROSSFADE -> "crossfade"
                },
                "normalizing".takeIf { settings.volumeNormalizationEnabled },
            ).joinToString(" · ")
            SetupPage.LAYOUT -> listOf(
                if (settings.navMode == NavMode.BOTTOM) "Bottom bar" else "Top tabs",
                "${settings.activeLook().name()} player",
                when (settings.animationSpeed) {
                    AnimationSpeed.FAST -> "lively motion"
                    AnimationSpeed.SLOW -> "calm motion"
                    AnimationSpeed.NONE -> "no motion"
                },
            ).joinToString(" · ")
            SetupPage.ENRICHER -> listOfNotNull(
                enricherGroups(providers.metadataLabels).filter { it.isOn(settings.metadataEnricherOptions) }
                    .joinToString(", ") { it.title }
                    .ifEmpty { "Nothing chosen" },
                if (pendingAutoEnrich ?: settings.autoEnrichEnabled) "automatic" else null,
                "lyrics: ${lyricsSourceLabel(settings.lyricsSource).lowercase()}",
            ).joinToString(" · ")
            SetupPage.WELCOME, SetupPage.ROUNDUP -> ""
        }
    }

    Box(modifier.fillMaxSize()) {
        // The pager composes this page while it is still being swiped to; celebrate only once it is shown.
        if (currentPage == SetupPage.ROUNDUP) ConfettiRain()
        SetupPageLayout(
            page = SetupPage.ROUNDUP,
            title = stringResource(R.string.setup_youre_all_set),
            subtitle = stringResource(R.string.setup_heres_what_you_picked_tap_a_step),
            hero = { compact ->
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    val size = if (compact) HeroMainSizeCompact * 0.8f else HeroMainSize * 0.8f
                    SetupOrbitHero(
                        mainShape = MaterialShapes.VerySunny,
                        mainSize = size,
                        satellites = roundupSatellites,
                    ) {
                        Icon(
                            Icons.Rounded.Done,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(size * 0.42f),
                        )
                    }
                }
            },
        ) {
            if (currentPage == SetupPage.ROUNDUP) OpenNeeds(Modifier.fillMaxWidth().padding(bottom = 24.dp))
            SetupSegmentedColumn {
                rows.forEachIndexed { index, page ->
                    SegmentedListItem(
                        index = index,
                        count = rows.size,
                        onClick = {
                            haptic.quickClick()
                            viewModel.goTo(page)
                        },
                        onClickLabel = stringResource(R.string.setup_change, page.shortTitle),
                        contentPadding = SetupRowPadding,
                    ) {
                        SetupIconBadge(page.icon)
                        Column(Modifier.weight(1f)) {
                            Text(page.shortTitle, style = MaterialTheme.typography.titleSmall)
                            Text(
                                summary(page),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Icon(
                            Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            SetupGroupTitle(stringResource(R.string.setup_theres_more))
            SegmentedListItem(
                index = 0,
                count = 1,
                onClick = {
                    haptic.quickClick()
                    onExplore()
                },
                onClickLabel = stringResource(R.string.setup_finish_setup_and_open_explore_inami),
                contentPadding = SetupRowPadding,
            ) {
                SetupIconBadge(Icons.Rounded.Explore)
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.setup_see_everything_inami_can_do), style = MaterialTheme.typography.titleSmall)
                    Text(
                        stringResource(R.string.setup_always_there_as_the_first_row_in),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Icon(
                    Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
