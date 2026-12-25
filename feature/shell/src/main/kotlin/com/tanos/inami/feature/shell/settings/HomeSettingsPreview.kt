package com.tanos.inami.feature.shell.settings

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.SmartDisplay
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.tanos.inami.data.LastFmHistoryImportState
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.theme.cardShapes
import com.tanos.inami.feature.library.home.HomeSectionAvailability
import com.tanos.inami.feature.shell.R
import com.tanos.inami.model.HomeDataSource
import com.tanos.inami.model.HomeLayout
import com.tanos.inami.model.HomeSection
import com.tanos.inami.model.HomeSectionSetting
import java.text.NumberFormat

/** A glance at Home: how many sections show, and which ones, as a row of pills that never wraps into a wall. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun HomePreviewCard(
    sections: List<HomeSectionSetting>,
    availability: Map<HomeSection, HomeSectionAvailability>,
    loaded: Boolean,
) {
    val visible = sections.filter { it.visible }
    val ready = visible.count { availability[it.section]?.ready == true }
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = cardShapes.extraLarge,
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
    ) {
        Column(Modifier.padding(vertical = 18.dp).animateContentSize(InamiMotion.current.spatial()), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(
                modifier = Modifier.padding(horizontal = 20.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Box(
                    modifier = Modifier.size(48.dp).background(MaterialTheme.colorScheme.primary, MaterialShapes.SoftBurst.toShape()),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("$ready", style = MaterialTheme.typography.titleMediumEmphasized, color = MaterialTheme.colorScheme.onPrimary)
                }
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.settings_your_home), style = MaterialTheme.typography.titleMediumEmphasized)
                    Text(
                        text = when {
                            !loaded -> stringResource(R.string.settings_checking_your_sections)
                            visible.isEmpty() -> stringResource(R.string.settings_every_section_is_hidden)
                            ready == visible.size -> stringResource(R.string.settings_all_sections_showing, visible.size)
                            else -> stringResource(R.string.settings_of_sections_showing, ready, visible.size)
                        },
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
            if (visible.isNotEmpty()) {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    items(visible, key = { it.section.name }) { setting ->
                        SectionPill(section = setting.section, ready = loaded && availability[setting.section]?.ready == true)
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionPill(section: HomeSection, ready: Boolean) {
    Surface(
        shape = cardShapes.extraLargeIncreased,
        color = if (ready) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.surface.copy(alpha = 0.45f),
        contentColor = if (ready) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
    ) {
        Row(
            modifier = Modifier.padding(start = 10.dp, end = 14.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                sectionIcon(section),
                contentDescription = null,
                modifier = Modifier.size(18.dp),
                tint = if (ready) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(section.label, style = MaterialTheme.typography.labelLarge, maxLines = 1)
        }
    }
}

internal enum class HomeTipAction { ENABLE_HOME_TAB, OPEN_LAST_FM, OPEN_YOUTUBE_MUSIC, RESET_LAYOUT, NONE }

@Immutable
internal data class HomeTip(
    val key: String,
    val icon: ImageVector,
    val title: String,
    val body: String,
    val actionLabel: String? = null,
    val action: HomeTipAction = HomeTipAction.NONE,
    val progress: Float? = null,
)

internal fun homeSettingsTips(
    layout: HomeLayout,
    context: HomeSettingsContext,
    lastFmConnected: Boolean,
    availability: Map<HomeSection, HomeSectionAvailability>,
    loaded: Boolean,
    youtubeAvailable: Boolean = true,
): List<HomeTip> = buildList {
    if (context.loaded && !context.homeTabEnabled) {
        add(
            HomeTip(
                key = "home-tab",
                icon = Icons.Rounded.Home,
                title = "Home isn't in your tabs",
                body = "Add Home to your tabs to see this",
                actionLabel = "Show Home tab",
                action = HomeTipAction.ENABLE_HOME_TAB,
            ),
        )
    }
    val visible = layout.ordered.filter { it.visible }
    if (visible.isEmpty()) {
        add(
            HomeTip(
                key = "all-hidden",
                icon = Icons.Rounded.VisibilityOff,
                title = "Every section is hidden",
                body = "Bring back the default sections and adjust from there.",
                actionLabel = "Restore sections",
                action = HomeTipAction.RESET_LAYOUT,
            ),
        )
    }
    if (HomeDataSource.LAST_FM in layout.dataSources && !lastFmConnected) {
        add(
            HomeTip(
                key = "connect-last-fm",
                icon = Icons.Rounded.GraphicEq,
                title = "Connect Last.fm",
                body = "Your scrobbles fill more sections",
                actionLabel = "Connect",
                action = HomeTipAction.OPEN_LAST_FM,
            ),
        )
    }
    if (lastFmConnected) lastFmHistoryTip(context.lastFmHistory)?.let(::add)
    if (youtubeAvailable && HomeDataSource.YOUTUBE_MUSIC in layout.dataSources && context.loaded && !context.youTubeConnected) {
        add(
            HomeTip(
                key = "connect-youtube-music",
                icon = Icons.Rounded.SmartDisplay,
                title = "Connect YouTube Music",
                body = "Your history and liked songs join Home's picks, ready to stream.",
                actionLabel = "Connect",
                action = HomeTipAction.OPEN_YOUTUBE_MUSIC,
            ),
        )
    }
    val listeningSections = listOf(HomeSection.SPEED_DIAL, HomeSection.MADE_FOR_YOU, HomeSection.TOP_ARTISTS)
    val waiting = visible.count { it.section in listeningSections && availability[it.section]?.ready == false }
    if (loaded && waiting > 0) {
        add(
            HomeTip(
                key = "play-more",
                icon = Icons.Rounded.MusicNote,
                title = "Home learns from what you play",
                body = "Play a handful of songs and $waiting more ${if (waiting == 1) "section fills" else "sections fill"} in on its own.",
            ),
        )
    }
}

private fun lastFmHistoryTip(state: LastFmHistoryImportState): HomeTip? {
    val format = NumberFormat.getIntegerInstance()
    return when (state) {
        LastFmHistoryImportState.NotDownloaded -> HomeTip(
            key = "last-fm-history",
            icon = Icons.Rounded.CloudDownload,
            title = "Download your full Last.fm history",
            body = "On this day and listening habits get years of plays to work with.",
            actionLabel = "Open Last.fm",
            action = HomeTipAction.OPEN_LAST_FM,
        )
        is LastFmHistoryImportState.Downloading -> HomeTip(
            key = "last-fm-history",
            icon = Icons.Rounded.CloudDownload,
            title = "Downloading your Last.fm history",
            body = state.expectedTotal?.let { "${format.format(state.downloaded)} of ${format.format(it)} scrobbles saved" }
                ?: "${format.format(state.downloaded)} scrobbles saved",
            progress = state.expectedTotal?.takeIf { it > 0L }?.let { (state.downloaded.toFloat() / it).coerceIn(0f, 1f) },
        )
        is LastFmHistoryImportState.Paused, is LastFmHistoryImportState.Partial, is LastFmHistoryImportState.Failed -> HomeTip(
            key = "last-fm-history",
            icon = Icons.Rounded.CloudDownload,
            title = "Finish your Last.fm download",
            body = "Part of your history is saved. Resume it so Home sees every play.",
            actionLabel = "Open Last.fm",
            action = HomeTipAction.OPEN_LAST_FM,
        )
        else -> null
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun HomeTipList(tips: List<HomeTip>, onAction: (HomeTipAction) -> Unit) {
    val haptic = LocalHapticController.current
    Column(Modifier.fillMaxWidth().animateContentSize(InamiMotion.current.spatial()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        tips.forEach { tip ->
            Surface(
                shape = cardShapes.extraLarge,
                color = MaterialTheme.colorScheme.secondaryContainer,
                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .background(MaterialTheme.colorScheme.secondary, MaterialShapes.Cookie6Sided.toShape()),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(tip.icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSecondary, modifier = Modifier.size(22.dp))
                        }
                        Column(Modifier.weight(1f)) {
                            Text(tip.title, style = MaterialTheme.typography.titleMediumEmphasized)
                            Text(tip.body, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                    tip.progress?.let { progress ->
                        LinearWavyProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
                    }
                    if (tip.actionLabel != null) {
                        Row(Modifier.fillMaxWidth()) {
                            Spacer(Modifier.weight(1f))
                            FilledTonalButton(
                                onClick = {
                                    haptic.quickClick()
                                    onAction(tip.action)
                                },
                                shapes = ButtonDefaults.shapes(),
                            ) {
                                Text(tip.actionLabel)
                            }
                        }
                    }
                }
            }
        }
    }
}
