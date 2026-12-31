package com.tanos.inami.feature.library.home.styles

import android.content.res.Resources
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.TrendingUp
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Done
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.coerceAtLeast
import com.tanos.inami.common.countOf
import com.tanos.inami.feature.library.R
import com.tanos.inami.feature.library.home.HomeDashboardActions
import com.tanos.inami.feature.library.home.HomeData
import com.tanos.inami.feature.library.home.HomePart
import com.tanos.inami.feature.library.home.HomeUiState
import com.tanos.inami.feature.library.home.LastFmPart
import com.tanos.inami.feature.library.home.LineUi
import com.tanos.inami.feature.library.home.OnThisDayUi
import com.tanos.inami.feature.library.home.WeekDayUi
import com.tanos.inami.feature.library.home.WeekUi
import com.tanos.inami.feature.library.home.forgottenLine
import com.tanos.inami.feature.library.home.icon
import com.tanos.inami.feature.library.home.lastFmSong
import com.tanos.inami.feature.library.home.milestoneLine
import com.tanos.inami.feature.library.home.onThisDaySummary
import com.tanos.inami.feature.library.home.resolvingKey
import com.tanos.inami.feature.library.home.topArtistsTitle
import com.tanos.inami.feature.library.home.weekComparison
import com.tanos.inami.feature.library.insight.InsightFormat
import com.tanos.inami.feature.library.insight.durationFigure
import com.tanos.inami.feature.library.lastfm.LastFmLibraryBridge
import com.tanos.inami.feature.library.model.UiState
import com.tanos.inami.model.HomeSection
import com.tanos.inami.model.Playlist
import com.tanos.inami.model.Song
import com.tanos.inami.model.SongSource
import java.time.LocalDate

/** A cover on Home: a song, an artist, a playlist or a release. */
@Immutable
internal class BlockCover(
    val key: String,
    val title: String,
    val subtitle: String,
    val artwork: String?,
    val onClick: () -> Unit,
    val fallback: String? = null,
    val round: Boolean = false,
    /** Set when holding the cover opens the song menu. */
    val song: Song? = null,
    val resolving: Boolean = false,
)

@Immutable
internal class BlockAction(val label: String, val icon: ImageVector, val busy: Boolean = false, val onClick: () -> Unit)

/** A day of the week chart; [fraction] is measured against the longest day. */
@Immutable
internal class BlockBar(val fraction: Float, val today: Boolean, val longest: Boolean)

@Immutable
internal class BlockWord(val key: String, val text: String, val line: String, val onClick: () -> Unit)

/**
 * What a section has to show, stripped of any layout, so every style can draw every section. Styles look at what is
 * filled in, never at which section it is; only [part] knows that.
 */
@Immutable
internal class HomeBlock(
    val part: HomePart,
    val title: String,
    val icon: ImageVector,
    val line: String? = null,
    val covers: List<BlockCover> = emptyList(),
    val figure: AnnotatedString? = null,
    /** Follows [figure]: "37" "songs to go". */
    val unit: String? = null,
    val bars: List<BlockBar> = emptyList(),
    val words: List<BlockWord> = emptyList(),
    val quote: String? = null,
    val links: List<BlockAction> = emptyList(),
    val play: BlockAction? = null,
    val shuffle: (() -> Unit)? = null,
    val seeAll: BlockAction? = null,
    /** Something only this section can do, like drawing other songs. */
    val extra: BlockAction? = null,
    val settling: Boolean = false,
) {
    val key: String get() = part.key
}

/** Turns the ready parts of Home into blocks. [actions] is read when something is tapped, so blocks outlive it. */
internal class HomeBlockBuilder(
    private val data: HomeData,
    private val resources: Resources,
    private val actions: () -> HomeDashboardActions,
) {
    private val state = data.state

    fun build(part: HomePart): HomeBlock? = when (part.section) {
        HomeSection.SHORTCUTS -> HomeBlock(part, part.section.label, part.section.icon, links = shortcuts())
        HomeSection.RELAXING_SOUNDS -> HomeBlock(
            part, part.section.label, part.section.icon,
            line = text(R.string.home_block_sounds_line),
            seeAll = seeAll { onOpenAmbience() },
        )
        HomeSection.NEW_RELEASES -> releases(part)
        HomeSection.ON_THIS_DAY -> (data.memories?.onThisDay as? UiState.Content)?.data?.let { onThisDay(part, it) }
        HomeSection.YOUR_WEEK -> (data.highlights?.week as? UiState.Content)?.data?.let { week(part, it) }
        HomeSection.LINE_FOR_TODAY -> (data.highlights?.line as? UiState.Content)?.data?.let { line(part, it) }
        HomeSection.SPEED_DIAL -> songs(part, state.speedDial, text(R.string.home_block_speed_dial_line))
        HomeSection.MADE_FOR_YOU -> songs(part, state.suggestions, text(R.string.home_block_made_for_you_line))
        HomeSection.QUICK_PICKS -> songs(part, state.quickPicks, text(R.string.home_block_quick_picks_line), seeAll { onOpenRecentlyPlayed() })
        HomeSection.RECENTLY_ADDED -> songs(part, state.recentSongs, text(R.string.home_block_recently_added_line), seeAll { onOpenRecentlyAdded() })
        HomeSection.QUICK_PLAYLISTS -> HomeBlock(
            part, text(R.string.home_block_playlists), part.section.icon,
            line = count(R.plurals.home_block_playlist_count, state.quickPlaylists.size),
            covers = state.quickPlaylists.map(::playlistCover),
        )
        HomeSection.TOP_ARTISTS -> artists(part)
        HomeSection.YOUR_TASTE -> HomeBlock(
            part, part.section.label, part.section.icon,
            line = text(R.string.home_your_taste_description),
            words = state.genreTags.sortedByDescending { it.playCount }.map { tag ->
                BlockWord(tag.stableId, tag.name, countOf(tag.playCount, "play")) { actions().onGenreClick(tag.genreId, tag.name) }
            },
            seeAll = seeAll { onOpenGenres() },
            settling = part.section in state.settlingSections,
        )
        HomeSection.FORGOTTEN_FAVOURITES -> forgotten(part)
        HomeSection.ALMOST_THERE -> milestones(part)
        HomeSection.MATCH_MY_PACE -> pace(part)
        HomeSection.STILL_UNHEARD -> unheard(part)
        HomeSection.LAST_FM -> part.lastFm?.let { lastFm(part, it) }
    }

    /** A song outside any section, for the top of a style. */
    fun song(song: Song): BlockCover = songCover(song) { actions().onSongClick(song.id) }

    private fun text(id: Int, vararg args: Any): String = resources.getString(id, *args)

    private fun count(id: Int, count: Int): String = resources.getQuantityString(id, count, InsightFormat.count(count))

    private fun seeAll(open: HomeDashboardActions.() -> Unit) =
        BlockAction(text(R.string.home_block_see_all), Icons.AutoMirrored.Rounded.ArrowForward) { actions().open() }

    private fun playLabel(title: String): String = text(R.string.home_block_play, title)

    private fun shortcuts(): List<BlockAction> = listOf(
        BlockAction(text(R.string.home_shortcut_favourites), Icons.Rounded.Favorite) { actions().onOpenFavourites() },
        BlockAction(text(R.string.home_shortcut_recently_played), Icons.Rounded.History) { actions().onOpenRecentlyPlayed() },
        BlockAction(text(R.string.home_shortcut_most_played), Icons.AutoMirrored.Rounded.TrendingUp) { actions().onOpenMostPlayed() },
        BlockAction(text(R.string.home_shortcut_recently_added), Icons.Rounded.CalendarMonth) { actions().onOpenRecentlyAdded() },
    )

    private fun songs(part: HomePart, songs: List<Song>, line: String, seeAll: BlockAction? = null): HomeBlock {
        val title = part.section.label
        return HomeBlock(
            part, title, part.section.icon,
            line = line,
            covers = songs.map { song -> songCover(song) { actions().onSongClick(song.id) } },
            play = BlockAction(playLabel(title), Icons.Rounded.PlayArrow) { actions().playAll(songs) },
            shuffle = { actions().playAll(songs.shuffled()) },
            seeAll = seeAll,
            settling = part.section in state.settlingSections,
        )
    }

    private fun songCover(song: Song, subtitle: String = song.artist, onClick: () -> Unit) = BlockCover(
        key = "song-${song.id}",
        title = song.title,
        subtitle = subtitle,
        artwork = song.artworkUri,
        onClick = onClick,
        song = song,
        resolving = song.id in state.resolvingSongIds,
    )

    private fun playlistCover(playlist: Playlist) = BlockCover(
        key = "playlist-${playlist.isSmart}-${playlist.id}",
        title = playlist.name,
        subtitle = count(R.plurals.home_block_song_count, playlist.trackCount),
        artwork = playlist.customArtworkUri ?: playlist.artworkUris.firstOrNull(String::isNotBlank),
        onClick = { actions().onOpenPlaylist(playlist) },
    )

    private fun artists(part: HomePart) = HomeBlock(
        part, topArtistsTitle(state.sectionRanges[part.section], state.artistsRanked), part.section.icon,
        line = state.topArtists.firstOrNull()?.name,
        covers = state.topArtists.map { artist ->
            BlockCover(
                key = "artist-${artist.id}",
                title = artist.name,
                subtitle = if (artist.playCount > 0) countOf(artist.playCount, "play") else "",
                artwork = artist.artworkUri,
                onClick = { actions().onArtistClick(artist.id) },
                round = true,
            )
        },
        settling = part.section in state.settlingSections,
    )

    private fun releases(part: HomePart): HomeBlock {
        val releases = state.newReleases.releases
        return HomeBlock(
            part, part.section.label, part.section.icon,
            line = releases.map { it.artistName }.distinct().take(2).joinToString(),
            covers = releases.map { release ->
                BlockCover(
                    key = "release-${release.catalogId}",
                    title = release.title,
                    subtitle = release.artistName,
                    artwork = release.coverUrl,
                    onClick = { actions().onOpenRelease(release) },
                    resolving = release.resolvingKey() in state.resolvingSongIds,
                )
            },
            extra = BlockAction(text(R.string.home_block_releases_seen), Icons.Rounded.Done) { actions().onDismissReleases() },
        )
    }

    private fun onThisDay(part: HomePart, memory: OnThisDayUi) = HomeBlock(
        part, part.section.label, part.section.icon,
        line = onThisDaySummary(memory),
        covers = memory.songs.map { song -> songCover(song) { actions().onPlaySongs(memory.songs, song.id) } },
        play = BlockAction(playLabel(part.section.label), Icons.Rounded.PlayArrow) { actions().onPlaySongs(memory.songs, null) },
        shuffle = { actions().onPlaySongs(memory.songs.shuffled(), null) },
        seeAll = seeAll { onOpenOnThisDay() },
    )

    private fun week(part: HomePart, week: WeekUi): HomeBlock {
        val longest = week.days.maxOf(WeekDayUi::listenedMs).coerceAtLeast(1L)
        val songs = week.days.asReversed().flatMap(WeekDayUi::covers).distinctBy(Song::id)
        return HomeBlock(
            part, part.section.label, part.section.icon,
            line = weekComparison(week.listenedMs, week.previousMs),
            figure = durationFigure(week.listenedMs),
            covers = songs.map { song -> songCover(song) { actions().onPlaySongs(songs, song.id) } },
            bars = week.days.mapIndexed { index, day ->
                BlockBar(day.listenedMs / longest.toFloat(), today = index == week.days.lastIndex, longest = day.listenedMs == longest)
            },
        )
    }

    private fun line(part: HomePart, line: LineUi): HomeBlock {
        val play = { data.highlightActions?.onPlayLine?.invoke(line) ?: Unit }
        return HomeBlock(
            part, part.section.label, part.section.icon,
            line = "${line.song.title} · ${line.song.artist}",
            quote = line.text,
            covers = listOf(songCover(line.song, onClick = play)),
            play = BlockAction(playLabel(line.song.title), Icons.Rounded.PlayArrow, onClick = play),
        )
    }

    private fun forgotten(part: HomePart): HomeBlock? {
        val highlights = data.highlights ?: return null
        val act = data.highlightActions ?: return null
        val songs = (highlights.forgotten as? UiState.Content)?.data ?: return null
        val today = LocalDate.now()
        return HomeBlock(
            part, part.section.label, part.section.icon,
            line = text(R.string.home_block_forgotten_line),
            covers = songs.map { item ->
                songCover(item.song, forgottenLine(item.plays, item.lastPlayed, today)) { act.onPlayForgotten(item.song.id) }
            },
            play = BlockAction(playLabel(part.section.label), Icons.Rounded.PlayArrow) { act.onPlayForgotten(songs.first().song.id) },
            extra = BlockAction(text(R.string.home_block_redraw), Icons.Rounded.Refresh, highlights.redrawing, act.onRedrawForgotten),
        )
    }

    private fun milestones(part: HomePart): HomeBlock? {
        val items = (data.highlights?.milestones as? UiState.Content)?.data ?: return null
        val act = data.highlightActions ?: return null
        val lead = items.first()
        return HomeBlock(
            part, part.section.label, part.section.icon,
            line = milestoneLine(lead),
            figure = AnnotatedString(InsightFormat.count(lead.plays)),
            unit = text(R.string.home_block_plays_of, lead.song.title),
            covers = items.map { item -> songCover(item.song, milestoneLine(item)) { act.onPlayMilestone(item.song) } },
            play = BlockAction(playLabel(lead.song.title), Icons.Rounded.PlayArrow) { act.onPlayMilestone(lead.song) },
        )
    }

    private fun pace(part: HomePart): HomeBlock? {
        val highlights = data.highlights ?: return null
        val act = data.highlightActions ?: return null
        val library = (highlights.pace as? UiState.Content)?.data ?: return null
        val bpm = highlights.paceBpm
        val songs = library.count(bpm)
        return HomeBlock(
            part, part.section.label, part.section.icon,
            line = count(R.plurals.home_block_song_count, songs),
            figure = AnnotatedString(bpm.toString()),
            unit = text(R.string.home_block_bpm),
            play = if (songs == 0) null else {
                BlockAction(playLabel(part.section.label), Icons.Rounded.PlayArrow, highlights.starting == part.section) { act.onPlayPace(bpm) }
            },
        )
    }

    private fun unheard(part: HomePart): HomeBlock? {
        val highlights = data.highlights ?: return null
        val act = data.highlightActions ?: return null
        val unheard = (highlights.unheard as? UiState.Content)?.data ?: return null
        return HomeBlock(
            part, part.section.label, part.section.icon,
            figure = AnnotatedString(InsightFormat.count(unheard.count)),
            unit = resources.getQuantityString(R.plurals.home_block_unheard, unheard.count),
            covers = unheard.newest.map { song -> songCover(song) { act.onPlayUnheard(song.id) } },
            play = BlockAction(playLabel(part.section.label), Icons.Rounded.PlayArrow, highlights.starting == part.section) { act.onPlayUnheard(null) },
        )
    }

    private fun lastFm(part: HomePart, list: LastFmPart): HomeBlock? {
        val lastFm = data.lastFm ?: return null
        val act = data.lastFmActions ?: return null
        val feed = lastFm.feed
        fun track(title: String, artist: String, artwork: String?, subtitle: String, durationMs: Long = 0L): BlockCover {
            val fallback = lastFm.localCovers[LastFmLibraryBridge.coverKey(artist, title)]
            return BlockCover(
                key = "lastfm-$artist|$title",
                title = title,
                subtitle = subtitle,
                artwork = artwork,
                fallback = fallback,
                onClick = { act.onPlay(title, artist, durationMs, artwork ?: fallback) },
                song = lastFmSong(title, artist, artwork ?: fallback, durationMs),
                resolving = "$artist|$title" in lastFm.resolvingKeys,
            )
        }
        val covers = when (list) {
            LastFmPart.TRACKS -> feed.weeklyTracks.map { track(it.name, it.artist, it.artworkUrl, it.artist) }
            LastFmPart.LOVED -> feed.lovedTracks.map { track(it.name, it.artist, it.artworkUrl, it.artist) }
            LastFmPart.DISCOVER -> feed.discover.map { track(it.title, it.artist, it.artworkUrl, it.artist, it.durationMs) }
            LastFmPart.ARTISTS -> feed.weeklyArtists.map { artist ->
                BlockCover(
                    key = "lastfm-artist-${artist.name}",
                    title = artist.name,
                    subtitle = countOf(artist.playCount, "play"),
                    artwork = artist.artworkUrl,
                    onClick = { act.onOpenArtist(artist.name) },
                    round = true,
                )
            }
        }.distinctBy(BlockCover::key)
        val (title, icon) = when (list) {
            LastFmPart.TRACKS -> R.string.home_block_lastfm_tracks to Icons.Rounded.GraphicEq
            LastFmPart.ARTISTS -> R.string.home_block_lastfm_artists to Icons.Rounded.Group
            LastFmPart.DISCOVER -> R.string.home_block_lastfm_discover to Icons.Rounded.Explore
            LastFmPart.LOVED -> R.string.home_block_lastfm_loved to Icons.Rounded.FavoriteBorder
        }
        return HomeBlock(part, text(title), icon, line = text(R.string.home_block_lastfm_line), covers = covers)
    }
}

/** Plays [songs] from the first one. Online picks have to be found one by one, so they only play when nothing else is there. */
internal fun HomeDashboardActions.playAll(songs: List<Song>) {
    val playable = songs.filter { it.source != SongSource.STREAM }
    if (playable.isNotEmpty()) onPlaySongs(playable, null) else songs.firstOrNull()?.let { onSongClick(it.id) }
}

/** The song Home leads with: the last one played, or the first pick while nothing was played yet. */
internal val HomeUiState.leadSong: Song?
    get() = quickPicks.firstOrNull() ?: speedDial.firstOrNull() ?: suggestions.firstOrNull() ?: recentSongs.firstOrNull()

/** Everything "play something for me" can pick from. */
internal val HomeUiState.mix: List<Song>
    get() = (suggestions + speedDial + quickPicks + recentSongs).distinctBy(Song::id)
