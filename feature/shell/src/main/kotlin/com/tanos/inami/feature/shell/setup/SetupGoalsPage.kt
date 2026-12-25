package com.tanos.inami.feature.shell.setup

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.HighQuality
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.Insights
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.TravelExplore
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import com.tanos.inami.designsystem.component.SegmentedListDefaults
import com.tanos.inami.feature.shell.R
import com.tanos.inami.model.UserGoal
import com.tanos.inami.provider.ProviderCapability
import com.tanos.inami.provider.ProviderIds
import com.tanos.inami.provider.ui.LocalProviders
import com.tanos.inami.provider.ui.ProviderEnvironment

internal class GoalText(val icon: ImageVector, val title: String, val detail: String)

internal fun UserGoal.text(online: Boolean): GoalText = when (this) {
    UserGoal.MY_MUSIC -> GoalText(Icons.Rounded.LibraryMusic, "Play my music", "The songs already on this phone")
    UserGoal.FIND_ONLINE -> GoalText(Icons.Rounded.TravelExplore, "Find music online", "Search and stream songs you don't have")
    UserGoal.MOVE_IN -> GoalText(
        Icons.Rounded.SwapHoriz,
        "Move from another app",
        if (online) "Bring playlists from Spotify, YouTube Music, Apple Music and more" else "Bring playlists, sound settings and stats",
    )
    UserGoal.SOULSEEK -> GoalText(Icons.Rounded.Hub, "Soulseek", "Rare and lossless files from other people's collections")
    UserGoal.BEST_SOUND -> GoalText(Icons.Rounded.HighQuality, "Best possible sound", "FLAC, hi-res and USB DACs")
    UserGoal.RELAX -> GoalText(Icons.Rounded.Bedtime, "Relax, sleep or focus", "Rain, ocean, streams and noise, with or without music")
    UserGoal.SING_ALONG -> GoalText(Icons.Rounded.Mic, "Sing along", "Synced lyrics and translations")
    UserGoal.STATS -> GoalText(Icons.Rounded.Insights, "See my listening", "Last.fm, stats and recaps")
}

/** The answers this build can do something with. */
internal fun availableGoals(providers: ProviderEnvironment): List<UserGoal> = UserGoal.entries.filter { goal ->
    when (goal) {
        UserGoal.FIND_ONLINE -> providers.supports(ProviderCapability.SEARCH)
        UserGoal.SOULSEEK -> providers.has(ProviderIds.SOULSEEK)
        else -> true
    }
}

@Composable
internal fun SetupGoalsPage(goals: Set<UserGoal>, onToggle: (UserGoal) -> Unit, modifier: Modifier = Modifier) {
    val providers = LocalProviders.current
    val rows = remember(providers) { availableGoals(providers).chunked(COLUMNS) }
    SetupPageLayout(
        page = SetupPage.GOALS,
        title = stringResource(R.string.setup_what_do_you_want_inami_for),
        subtitle = stringResource(R.string.setup_pick_as_many_as_you_like_this),
        hero = null,
        modifier = modifier,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(SegmentedListDefaults.Gap)) {
            rows.forEachIndexed { row, pair ->
                Row(
                    horizontalArrangement = Arrangement.spacedBy(SegmentedListDefaults.Gap),
                    modifier = Modifier.height(IntrinsicSize.Min),
                ) {
                    pair.forEachIndexed { column, goal ->
                        val text = remember(goal, providers) { goal.text(online = providers.hasProviders) }
                        SetupOptionTile(
                            corners = OuterCorners.grid(row, column, rows.size, pair.size),
                            selected = goal in goals,
                            multiple = true,
                            icon = text.icon,
                            title = text.title,
                            description = text.detail,
                            onClick = { onToggle(goal) },
                            modifier = Modifier.weight(1f).fillMaxHeight(),
                        )
                    }
                }
            }
        }
    }
}

private const val COLUMNS = 2
