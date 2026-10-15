package com.tanos.inami.feature.shell.settings

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.tanos.inami.data.LastFmHistoryImportState
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.ArtworkImage
import com.tanos.inami.feature.library.home.HomeSectionAvailability
import com.tanos.inami.feature.library.home.HomeUiState
import com.tanos.inami.model.HomeDataSource
import com.tanos.inami.model.HomeLayout
import com.tanos.inami.model.HomeSection
import com.tanos.inami.model.HomeSectionSetting
import java.text.NumberFormat

private const val PREVIEW_SECTION_LIMIT = 6
private const val PREVIEW_ART_PX = 96

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun HomePreviewCard(
    sections: List<HomeSectionSetting>,
    availability: Map<HomeSection, HomeSectionAvailability>,
    state: HomeUiState,
    loaded: Boolean,
    showPlaceholders: Boolean,
) {
    val visible = sections.filter { it.visible }
    val ready = visible.count { availability[it.section]?.ready == true }
    val previewed = visible
        .filter { showPlaceholders || availability[it.section]?.ready == true }
        .take(PREVIEW_SECTION_LIMIT)
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
    ) {
        Column(Modifier.padding(20.dp).animateContentSize(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Box(
                    modifier = Modifier.size(56.dp).background(MaterialTheme.colorScheme.primary, MaterialShapes.SoftBurst.toShape()),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("$ready", style = MaterialTheme.typography.titleLargeEmphasized, color = MaterialTheme.colorScheme.onPrimary)
                }
                Column(Modifier.weight(1f)) {
                    Text("Your Home right now", style = MaterialTheme.typography.titleLargeEmphasized)
                    Text(
                        text = when {
                            !loaded -> "Checking what your listening can fill…"
                            visible.isEmpty() -> "Every section is hidden. Home only shows the greeting."
                            ready == visible.size -> "All ${visible.size} sections you picked have something to show."
                            showPlaceholders -> "$ready of ${visible.size} sections are filled; the rest show a hint until there's data."
                            else -> "$ready of ${visible.size} sections are filled; empty ones stay hidden."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
            if (previewed.isNotEmpty()) {
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = MaterialTheme.colorScheme.surface,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        previewed.forEach { setting ->
                            MiniSection(
                                section = setting.section,
                                ready = availability[setting.section]?.ready == true,
                                state = state,
                            )
                        }
                        val more = visible.size - previewed.size
                        if (more > 0) {
                            Text(
                                text = "+ $more more below",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MiniSection(section: HomeSection, ready: Boolean, state: HomeUiState) {
    Column(Modifier.alpha(if (ready) 1f else 0.45f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = if (ready) section.label else "${section.label} · not ready yet",
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (!ready) {
            MiniBar(height = 28.dp)
            return@Column
        }
        when (section) {
            HomeSection.SHORTCUTS -> Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                repeat(4) { Box(Modifier.weight(1f)) { MiniBar(height = 24.dp, shape = CircleShape) } }
            }
            HomeSection.SPEED_DIAL -> MiniArtRow(state.speedDial.map { it.artworkUri }, count = 6, size = 30.dp)
            HomeSection.RECENTLY_ADDED -> MiniArtRow(state.recentSongs.map { it.artworkUri }, count = 6, size = 30.dp)
            HomeSection.QUICK_PICKS -> MiniArtRow(state.quickPicks.map { it.artworkUri }, count = 6, size = 30.dp)
            HomeSection.MADE_FOR_YOU -> Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                val art = state.suggestions.map { it.artworkUri }
                MiniArt(art.getOrNull(0), Modifier.width(96.dp).height(52.dp), RoundedCornerShape(14.dp))
                MiniArt(art.getOrNull(1), Modifier.width(40.dp).height(52.dp), RoundedCornerShape(12.dp))
                MiniArt(art.getOrNull(2), Modifier.width(22.dp).height(52.dp), RoundedCornerShape(10.dp))
            }
            HomeSection.TOP_ARTISTS -> MiniArtRow(state.topArtists.map { it.artworkUri }, count = 6, size = 30.dp, shape = CircleShape)
            HomeSection.YOUR_TASTE -> FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                state.genreTags.take(7).forEach { tag ->
                    Text(
                        text = tag.name,
                        style = if (tag.visualScore > 0.6f) MaterialTheme.typography.titleSmall else MaterialTheme.typography.labelSmall,
                        color = if (tag.visualScore > 0.6f) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
            }
            HomeSection.QUICK_PLAYLISTS -> Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                state.quickPlaylists.take(2).forEach { playlist ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(
                            playlist.name,
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        )
                    }
                }
            }
            HomeSection.NEW_RELEASES -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                val release = state.newReleases.releases.firstOrNull()
                MiniArt(release?.coverUrl, Modifier.size(40.dp), RoundedCornerShape(10.dp))
                Text(
                    release?.let { "${it.artistName} · ${it.title}" }.orEmpty(),
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            HomeSection.ON_THIS_DAY, HomeSection.REDISCOVER, HomeSection.LAST_FM -> MiniBar(height = 40.dp)
        }
    }
}

@Composable
private fun MiniArtRow(art: List<String?>, count: Int, size: Dp, shape: Shape = RoundedCornerShape(8.dp)) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        repeat(count) { index -> MiniArt(art.getOrNull(index), Modifier.size(size), shape) }
    }
}

@Composable
private fun MiniArt(model: String?, modifier: Modifier, shape: Shape) {
    ArtworkImage(
        model = model,
        contentDescription = null,
        modifier = modifier,
        shape = shape,
        crossfade = false,
        requestSizePx = PREVIEW_ART_PX,
        fallbackIcon = {},
    )
}

@Composable
private fun MiniBar(height: Dp, shape: Shape = RoundedCornerShape(12.dp)) {
    Box(
        Modifier
            .fillMaxWidth()
            .height(height)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh, shape),
    )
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
): List<HomeTip> = buildList {
    if (context.loaded && !context.homeTabEnabled) {
        add(
            HomeTip(
                key = "home-tab",
                icon = Icons.Rounded.Home,
                title = "Home isn't in your tabs",
                body = "Everything on this page only shows once Home is one of your tabs.",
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
                body = "Your scrobbles fill Speed dial, Made for you and Your taste, even with a small library.",
                actionLabel = "Connect",
                action = HomeTipAction.OPEN_LAST_FM,
            ),
        )
    }
    if (lastFmConnected) lastFmHistoryTip(context.lastFmHistory)?.let(::add)
    if (HomeDataSource.YOUTUBE_MUSIC in layout.dataSources && context.loaded && !context.youTubeConnected) {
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
            body = "On this day, Rediscover and listening habits get years of plays to work with.",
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
    Column(Modifier.fillMaxWidth().animateContentSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        tips.forEach { tip ->
            Surface(
                shape = RoundedCornerShape(24.dp),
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
