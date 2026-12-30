package com.tanos.inami.feature.library.home

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import com.tanos.inami.common.LastFmLinks
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.feature.library.model.UiState
import com.tanos.inami.model.HomeRange
import com.tanos.inami.model.HomeSection
import com.tanos.inami.model.LastFmHomeFeed

/** Everything Home shows and can do, the same for every style. */
@Immutable
internal class HomeData(
    val state: HomeUiState,
    val actions: HomeDashboardActions,
    val lastFm: LastFmHomeUiState?,
    val lastFmActions: LastFmHomeActions?,
    val memories: HomeMemoriesState?,
    val highlights: HomeHighlightsState?,
    val highlightActions: HomeHighlightActions?,
    val relaxingSounds: @Composable (PaddingValues) -> Unit,
)

/** The lists Last.fm puts on Home; together they are one section. */
internal enum class LastFmPart(val key: String) {
    TRACKS("lastfm-week-tracks"),
    ARTISTS("lastfm-week-artists"),
    DISCOVER("lastfm-discover"),
    LOVED("lastfm-loved"),
}

/** One item on Home: a section, or one of the lists of Last.fm. */
@Immutable
internal data class HomePart(val section: HomeSection, val lastFm: LastFmPart? = null) {
    val key: String = lastFm?.key ?: "home-${section.name}"
}

internal fun homeParts(shown: List<HomeSection>, lastFm: LastFmHomeUiState?): List<HomePart> = shown.flatMap { section ->
    if (section == HomeSection.LAST_FM) lastFm?.feed?.parts.orEmpty().map { HomePart(section, it) } else listOf(HomePart(section))
}

private val LastFmHomeFeed.parts: List<LastFmPart>
    get() = LastFmPart.entries.filter { part ->
        when (part) {
            LastFmPart.TRACKS -> weeklyTracks
            LastFmPart.ARTISTS -> weeklyArtists
            LastFmPart.DISCOVER -> discover
            LastFmPart.LOVED -> lovedTracks
        }.isNotEmpty()
    }

/** A section with its title, as the standard style shows it and the others open it. */
@Composable
internal fun HomePartContent(part: HomePart, data: HomeData) {
    if (part.lastFm != null) {
        if (data.lastFm != null && data.lastFmActions != null) LastFmPartContent(part.lastFm, data.lastFm, data.lastFmActions)
        return
    }
    val section = part.section
    val state = data.state
    val actions = data.actions
    val modifier = Modifier.settlingFade(section in state.settlingSections)
    when (section) {
        HomeSection.MADE_FOR_YOU -> HomeSection(
            title = "Made for you",
            subtitle = "Picked from what you play",
            modifier = modifier,
        ) { SuggestionCarousel(state.suggestions, actions.onSongClick, resolvingIds = state.resolvingSongIds) }
        HomeSection.RELAXING_SOUNDS -> HomeSection(
            title = "Relaxing sounds",
            subtitle = "On their own or under your music",
            actionLabel = "More",
            onAction = actions.onOpenAmbience,
            modifier = modifier,
        ) { data.relaxingSounds(PaddingValues(horizontal = HomeEdgePadding)) }
        HomeSection.SPEED_DIAL -> HomeSection(
            title = "Speed dial",
            subtitle = "Your go-to songs",
            modifier = modifier,
        ) { SpeedDialPager(state.speedDial, actions.onSongClick, resolvingIds = state.resolvingSongIds) }
        HomeSection.QUICK_PLAYLISTS -> HomeSection(title = "Your playlists", modifier = modifier) {
            QuickPlaylistGrid(state.quickPlaylists, actions.onOpenPlaylist)
        }
        HomeSection.TOP_ARTISTS -> HomeSection(
            title = topArtistsTitle(state.sectionRanges[HomeSection.TOP_ARTISTS], state.artistsRanked),
            subtitle = null,
            modifier = modifier,
        ) { TopArtistsRow(state.topArtists, actions.onArtistClick) }
        HomeSection.YOUR_TASTE -> HomeGenreTagCloudSection(
            tags = state.genreTags,
            onGenreClick = { tag -> actions.onGenreClick(tag.genreId, tag.name) },
            onSeeAllClick = actions.onOpenGenres,
            modifier = modifier,
        )
        HomeSection.QUICK_PICKS -> HomeSection(
            title = "Quick picks",
            subtitle = "Played recently, ready to go again",
            actionLabel = "History",
            onAction = actions.onOpenRecentlyPlayed,
            modifier = modifier,
        ) { QuickPicksRow(state.quickPicks, actions.onSongClick) }
        HomeSection.RECENTLY_ADDED -> HomeSection(
            title = "Recently added",
            actionLabel = "See all",
            onAction = actions.onOpenRecentlyAdded,
            modifier = modifier,
        ) { RecentlyAddedRow(state.recentSongs, actions.onSongClick) }
        HomeSection.ON_THIS_DAY -> (data.memories?.onThisDay as? UiState.Content)?.data?.let { memory ->
            OnThisDayCard(
                memory = memory,
                onOpen = actions.onOpenOnThisDay,
                onPlay = { actions.onPlaySongs(memory.songs, null) },
                modifier = modifier,
            )
        }
        HomeSection.NEW_RELEASES -> HomeSection(
            title = "New releases",
            subtitle = "Fresh from the artists you play the most",
            trailing = { NewReleaseDismissButton(actions.onDismissReleases, Modifier.padding(start = 8.dp)) },
            modifier = modifier,
        ) {
            NewReleaseSection(
                releases = state.newReleases.releases,
                onOpenRelease = actions.onOpenRelease,
                onOpenArtist = actions.onOpenArtistByName,
                resolvingIds = state.resolvingSongIds,
            )
        }
        HomeSection.SHORTCUTS -> HomeShortcutRow(
            onOpenRecentlyPlayed = actions.onOpenRecentlyPlayed,
            onOpenRecentlyAdded = actions.onOpenRecentlyAdded,
            onOpenMostPlayed = actions.onOpenMostPlayed,
            onOpenFavourites = actions.onOpenFavourites,
            modifier = Modifier.padding(horizontal = HomeEdgePadding - 4.dp),
        )
        HomeSection.LAST_FM -> Unit
        HomeSection.YOUR_WEEK, HomeSection.LINE_FOR_TODAY,
        HomeSection.FORGOTTEN_FAVOURITES, HomeSection.ALMOST_THERE, HomeSection.MATCH_MY_PACE, HomeSection.STILL_UNHEARD,
        -> if (data.highlights != null && data.highlightActions != null) HighlightSection(section, data.highlights, data.highlightActions)
    }
}

/** "Top artists this week", naming the window the section is ranked from; plain while the first ranking is pending. */
internal fun topArtistsTitle(range: HomeRange?, ranked: Boolean): String = when {
    !ranked -> "From your artists"
    range == null -> "Top artists"
    else -> "Top artists ${range.sectionSuffix}"
}

@Composable
private fun LastFmPartContent(part: LastFmPart, state: LastFmHomeUiState, actions: LastFmHomeActions) {
    val feed = state.feed
    val covers = state.localCovers
    when (part) {
        LastFmPart.TRACKS -> HomeSection(
            title = "On repeat this week",
            actionLabel = LAST_FM_LINK_TEXT,
            onAction = rememberLastFmLink(LastFmLinks.userWeeklyTracks(state.username))?.onClick,
        ) {
            LastFmTopTracksRow(feed.weeklyTracks, actions, state.resolvingKeys, ranked = true, covers = covers)
        }
        LastFmPart.ARTISTS -> HomeSection(
            title = "Your week on Last.fm",
            subtitle = "Most scrobbled artists",
            titleLink = rememberLastFmLink(LastFmLinks.userWeeklyArtists(state.username)),
        ) {
            LastFmArtistsRow(feed.weeklyArtists, actions)
        }
        LastFmPart.DISCOVER -> HomeSection(
            title = "Discover via Last.fm",
            subtitle = "Similar to what you've been playing",
            titleLink = rememberLastFmLink(LastFmLinks.RECOMMENDED),
        ) {
            LastFmDiscoverRow(feed.discover, actions, state.resolvingKeys, covers)
        }
        LastFmPart.LOVED -> HomeSection(
            title = "Loved on Last.fm",
            titleLink = rememberLastFmLink(LastFmLinks.userLoved(state.username)),
        ) {
            LastFmTopTracksRow(feed.lovedTracks, actions, state.resolvingKeys, ranked = false, covers = covers)
        }
    }
}

private const val LAST_FM_LINK_TEXT = "Last.fm"

/** Opens the Last.fm page a section was built from; null leaves the title plain while the username is unknown. */
@Composable
private fun rememberLastFmLink(url: String?): TitleLink? {
    val uriHandler = LocalUriHandler.current
    val haptic = LocalHapticController.current
    if (url == null) return null
    return remember(url, uriHandler) {
        TitleLink(LAST_FM_LINK_TEXT) { haptic.quickClick(); runCatching { uriHandler.openUri(url) } }
    }
}

/** Dims a section while it still shows an earlier range, so the swap to the new one reads as a refresh. */
@Composable
internal fun Modifier.settlingFade(settling: Boolean): Modifier {
    val alpha by animateFloatAsState(if (settling) SettlingAlpha else 1f, InamiMotion.current.effects(), label = "homeSectionSettling")
    return graphicsLayer { this.alpha = alpha }
}

private const val SettlingAlpha = 0.45f
