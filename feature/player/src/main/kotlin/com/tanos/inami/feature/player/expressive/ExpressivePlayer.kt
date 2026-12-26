package com.tanos.inami.feature.player.expressive

import androidx.compose.animation.Crossfade
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.feature.player.PlayerPreviewTarget
import com.tanos.inami.feature.player.SkinCallbacks
import com.tanos.inami.feature.player.SkinModel
import com.tanos.inami.feature.player.reportPlayerRegion
import com.tanos.inami.feature.player.style.PlayerVolumeBar
import com.tanos.inami.feature.player.style.placedAt
import com.tanos.inami.model.ExpressiveLayout
import com.tanos.inami.model.ExpressiveSection
import com.tanos.inami.model.OutputDevicePosition
import com.tanos.inami.model.PlayerActionPosition
import com.tanos.inami.model.PlayerOverflowPosition
import com.tanos.inami.model.QualityBadgePosition
import com.tanos.inami.model.QualityBadgeStyle

/**
 * The solid-colour players. A look is a list of sections the listener can reorder; the layout decides what each section
 * looks like. The picture takes whatever height the others leave, so every look fits every screen.
 */
@Composable
internal fun ExpressivePlayer(
    model: SkinModel,
    callbacks: SkinCallbacks,
    slots: LookSlots,
    fullPageSwipe: Boolean,
    modifier: Modifier = Modifier,
) {
    val style = model.style.expressive
    val scheme = MaterialTheme.colorScheme
    val immersive = model.style.immersive
    val colors = remember(style.tone, style.layout, scheme, immersive) { lookColors(style, scheme, immersive) }
    val playing = rememberPlayingMorph(model.state.isPlaying, style)
    val seek = rememberLookSeek(model.song.id, model.state.positionMs, model.state.durationMs, callbacks.onSeekFraction)
    val swipe = rememberLookSwipe(model.song.id)
    BoxWithConstraints(modifier.fillMaxSize().drawBehind { drawRect(colors.page.container) }) {
        val wide = maxWidth > maxHeight
        val fit = (maxHeight / if (wide) wideDesignHeight(style.layout) else DesignHeight).coerceIn(SmallestFit, LargestFit)
        val look = LookContext(model, callbacks, slots, seek, playing, swipe, fit * style.controlSizePercent / 100f, wide)
        CompositionLocalProvider(LocalLookColors provides colors, LocalLook provides look) {
            InkOn(colors.page, accent = colors.barColor) {
                val swipeAnywhere = if (fullPageSwipe || style.layout == ExpressiveLayout.ONE_LINE) {
                    Modifier.lookGestures(model, callbacks, swipe, tapShowsLyrics = false, overButtons = true, upwards = look.upOpensQueue)
                } else {
                    Modifier
                }
                val page: @Composable () -> Unit = { LookPage(swipeAnywhere) }
                when {
                    style.layout == ExpressiveLayout.TIDE && !model.showLyrics -> TidePage(page)
                    style.layout == ExpressiveLayout.ONE_LINE -> OneLinePage(page)
                    else -> page()
                }
            }
        }
    }
}

@Composable
private fun LookPage(modifier: Modifier) {
    val look = LocalLook.current
    val edge = if (look.style.layout == ExpressiveLayout.BLOCKS || look.style.layout == ExpressiveLayout.QUEUE_DECK) 16.dp else PageEdge
    Column(modifier.fillMaxSize()) {
        Box(Modifier.tideInk()) { look.slots.topBar() }
        val body = Modifier
            .fillMaxWidth()
            .weight(1f)
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))
            .padding(start = edge, end = edge, bottom = 12.dp)
        if (look.wide) WideSections(body) else Column(body) { look.style.sections.forEach { key(it) { LookSection(it) } } }
    }
}

@Composable
private fun WideSections(modifier: Modifier) {
    val look = LocalLook.current
    val listed = look.style.layout == ExpressiveLayout.QUEUE_DECK
    val picture: @Composable (Modifier) -> Unit = { side ->
        Column(side.fillMaxHeight(), verticalArrangement = Arrangement.Center) {
            // The song card stays beside the lyrics, which take the list's place.
            if (listed) {
                LookPicture(Modifier.fillMaxWidth())
            } else {
                PictureOrLyrics(Modifier.fillMaxWidth().weight(1f))
                // Under the picture, or a low screen would push the row off the end of the other side.
                LookSection(ExpressiveSection.ACTIONS)
            }
        }
    }
    val rest: @Composable (Modifier) -> Unit = { side ->
        Column(
            // A list scrolls by itself; everything else may need to on a very low screen.
            if (listed) side.fillMaxHeight() else side.fillMaxHeight().verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.Center,
        ) {
            look.style.sections.filter { it != ExpressiveSection.PICTURE && (listed || it != ExpressiveSection.ACTIONS) }.forEach { key(it) { LookSection(it) } }
        }
    }
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(24.dp), verticalAlignment = Alignment.CenterVertically) {
        if (look.style.mirrored) {
            rest(Modifier.weight(1f))
            picture(Modifier.weight(1f))
        } else {
            picture(Modifier.weight(1f))
            rest(Modifier.weight(1f))
        }
    }
}

@Composable
private fun ColumnScope.LookSection(section: ExpressiveSection) {
    val look = LocalLook.current
    val layout = look.style.layout
    val lyrics = look.model.showLyrics
    val gap = Modifier.fillMaxWidth().padding(top = sectionGap(layout) * look.controlScale.coerceAtMost(1f))
    when (section) {
        ExpressiveSection.PICTURE ->
            if (layout == ExpressiveLayout.QUEUE_DECK) LookPicture(gap) else PictureOrLyrics(gap.weight(1f))
        ExpressiveSection.UP_NEXT -> Crossfade(
            targetState = lyrics,
            modifier = gap.weight(1f),
            animationSpec = InamiMotion.current.effects(),
            label = "queueOrLyrics",
        ) { shown -> if (shown) LyricsPane(Modifier.fillMaxSize()) else UpNext(Modifier.fillMaxSize()) }
        ExpressiveSection.DETAILS -> Box(gap) {
            when (layout) {
                ExpressiveLayout.BLOCKS -> BlocksTitle()
                ExpressiveLayout.HEADLINE -> if (lyrics) LookDetails(TitleStep.MEDIUM, showActions = false) else HeadlineArtist()
                ExpressiveLayout.TIDE -> TideDetails()
                ExpressiveLayout.BIG_BUTTON -> CoverAndTitle(88.dp, 20.dp, TitleStep.MEDIUM)
                ExpressiveLayout.SOUND_BARS -> CoverAndTitle(72.dp, 36.dp, TitleStep.LARGE, showActions = false)
                ExpressiveLayout.SIDE_BAR -> SideBarDetails()
                ExpressiveLayout.DOTS -> CoverAndTitle(80.dp, 24.dp, TitleStep.LARGE)
                ExpressiveLayout.DIAL -> DialDetails()
                ExpressiveLayout.ONE_LINE -> if (lyrics) LookDetails(TitleStep.MEDIUM) else OneLineArtist()
                ExpressiveLayout.SPLIT -> LookDetails(TitleStep.HUGE)
                ExpressiveLayout.CAROUSEL, ExpressiveLayout.ARCH, ExpressiveLayout.TRAIL -> LookDetails(TitleStep.DISPLAY)
                ExpressiveLayout.COOKIE -> LookDetails(TitleStep.LARGE)
                else -> LookDetails(TitleStep.MEDIUM)
            }
        }
        ExpressiveSection.PROGRESS -> Box(gap) {
            when {
                layout == ExpressiveLayout.BLOCKS -> BlocksProgress()
                layout == ExpressiveLayout.HEADLINE -> HeadlineProgress()
                lyrics -> LookProgress()
                layout == ExpressiveLayout.RING || layout == ExpressiveLayout.TRAIL || layout == ExpressiveLayout.DOTS -> RingTimes()
                layout == ExpressiveLayout.ONE_LINE -> OneLineProgress()
                layout == ExpressiveLayout.SOUND_BARS -> BarTimes()
                else -> LookProgress()
            }
        }
        ExpressiveSection.CONTROLS -> {
            // These two seek on the picture and have no section for the bar that replaces it.
            val barMissing = (layout == ExpressiveLayout.TIDE && (lyrics || !look.style.touchSeek)) ||
                (layout == ExpressiveLayout.SIDE_BAR && lyrics)
            if (barMissing) Box(gap.tideInk()) { LookProgress() }
            // The colour of these two runs on to the edge of the screen, as long as nothing else stands below.
            val bleeds = !look.wide && !look.model.style.showVolumeSlider && look.lastSection == section
            when (layout) {
                ExpressiveLayout.DIAL -> Box(gap) { DialControls(bleeds) }
                ExpressiveLayout.SPLIT ->
                    SplitControls(if (look.wide) gap else gap.weight(1f), bleeds)
                else -> Box(gap.quietly()) { LookControls() }
            }
            if (look.model.style.showVolumeSlider) {
                Box(gap.tideInk().reportPlayerRegion(PlayerPreviewTarget.VOLUME)) { PlayerVolumeBar() }
            }
        }
        ExpressiveSection.ACTIONS -> {
            val actions = look.actionsLeftOver()
            if (!look.hasActionRow(actions)) return
            if (look.model.showSectionSeparator) {
                HorizontalDivider(
                    gap.tideInk().reportPlayerRegion(PlayerPreviewTarget.SEPARATOR),
                    color = LocalContentColor.current.copy(alpha = SeparatorInk),
                )
            }
            Box(gap.quietly()) { if (layout == ExpressiveLayout.BLOCKS) BlocksActions(actions) else LookActions(actions = actions) }
        }
    }
}

/** Every layout has its own way with the bottom row's buttons; what it has no place for still shows here. */
private fun LookContext.actionsLeftOver() = when (style.layout) {
    ExpressiveLayout.ARCH -> at(PlayerActionPosition.BOTTOM).drop(ArchToolbarActions)
    ExpressiveLayout.HEADLINE -> at(PlayerActionPosition.BOTTOM) + headlineTiles.drop(HeadlineTiles)
    else -> at(PlayerActionPosition.BOTTOM)
}

/** The lowest section that has anything to show. */
private val LookContext.lastSection: ExpressiveSection?
    get() = style.sections.lastOrNull { it != ExpressiveSection.ACTIONS || hasActionRow(actionsLeftOver()) }

private fun LookContext.hasActionRow(actions: List<*>): Boolean = actions.isNotEmpty() || !onlyActions()

/** False when the song menu, the output device or the quality tag shares the bottom row. */
internal fun LookContext.onlyActions(): Boolean =
    model.overflowPosition != PlayerOverflowPosition.BOTTOM && !model.overflowFallbackInBottom &&
        (model.style.qualityBadge == QualityBadgeStyle.HIDDEN || model.style.qualityBadgePosition != QualityBadgePosition.BOTTOM) &&
        OutputDevicePosition.entries.none { it.inBottomRow && model.outputRoute.placedAt(model.style, it) != null }

private fun sectionGap(layout: ExpressiveLayout): Dp = when (layout) {
    ExpressiveLayout.BLOCKS -> 8.dp
    ExpressiveLayout.QUEUE_DECK, ExpressiveLayout.LOUD_LYRICS -> 12.dp
    else -> 16.dp
}

@Composable
private fun PictureOrLyrics(modifier: Modifier) {
    val look = LocalLook.current
    Crossfade(look.model.showLyrics, modifier, InamiMotion.current.effects(), label = "pictureOrLyrics") { lyrics ->
        if (lyrics) LyricsPane(Modifier.fillMaxSize()) else LookPicture(Modifier.fillMaxSize())
    }
}

@Composable
private fun LyricsPane(modifier: Modifier) {
    val look = LocalLook.current
    Box(modifier.reportPlayerRegion(PlayerPreviewTarget.COVER)) {
        look.slots.lyrics(Modifier.fillMaxSize(), Color.Transparent, look.model.lyricsLook, look.model.lyricsFontScale)
    }
}

@Composable
private fun LookPicture(modifier: Modifier) {
    val look = LocalLook.current
    // The big button takes touches itself, and the tide seeks where the others only listen for a skip.
    val swiped = modifier.lookGestures(
        model = look.model,
        callbacks = look.callbacks,
        swipe = look.swipe,
        tapShowsLyrics = when (look.style.layout) {
            ExpressiveLayout.ARCH, ExpressiveLayout.SPLIT -> true
            ExpressiveLayout.BIG_BUTTON, ExpressiveLayout.ONE_LINE -> false
            else -> look.model.artworkTapShowsLyrics
        },
        overButtons = look.style.layout == ExpressiveLayout.BIG_BUTTON,
        upwards = look.upOpensQueue,
    )
    when (look.style.layout) {
        ExpressiveLayout.NONE, ExpressiveLayout.COOKIE -> CookiePicture(swiped)
        ExpressiveLayout.BLOCKS -> BlocksPicture(swiped)
        ExpressiveLayout.HEADLINE -> HeadlinePicture(swiped)
        ExpressiveLayout.BIG_BUTTON -> BigButtonPicture(swiped)
        ExpressiveLayout.RING -> RingPicture(swiped)
        ExpressiveLayout.TIDE -> TidePicture(swiped)
        ExpressiveLayout.QUEUE_DECK -> QueueDeckCard(modifier)
        ExpressiveLayout.CAROUSEL -> CarouselPicture(modifier)
        ExpressiveLayout.LOUD_LYRICS -> LoudLyricsPicture(swiped)
        ExpressiveLayout.ARCH -> ArchPicture(swiped)
        ExpressiveLayout.SIDE_BAR -> SideBarPicture(swiped)
        ExpressiveLayout.SOUND_BARS -> SoundBarsPicture(modifier)
        ExpressiveLayout.TRAIL -> TrailPicture(swiped)
        ExpressiveLayout.DOTS -> DotsPicture(modifier)
        ExpressiveLayout.DIAL -> DialPicture(swiped)
        ExpressiveLayout.SPLIT -> SplitPicture(swiped)
        ExpressiveLayout.ONE_LINE -> OneLinePicture(swiped)
    }
}

@Composable
private fun LookControls() {
    val look = LocalLook.current
    when (look.style.layout) {
        ExpressiveLayout.HEADLINE -> HeadlineControls()
        ExpressiveLayout.BIG_BUTTON -> if (look.model.showLyrics) LookTransport(LyricsTransport) else BigButtonSkips()
        ExpressiveLayout.LOUD_LYRICS -> LoudLyricsCard()
        ExpressiveLayout.ARCH -> ArchToolbar()
        ExpressiveLayout.SOUND_BARS -> SoundBarsControls()
        ExpressiveLayout.TIDE -> TideControls()
        ExpressiveLayout.ONE_LINE -> LookTransport(if (look.style.hideButtons && !look.model.showLyrics) OneLineTransport else CookieTransport)
        ExpressiveLayout.TRAIL -> LookTransport(TrailTransport)
        ExpressiveLayout.DOTS -> LookTransport(DotsTransport)
        ExpressiveLayout.BLOCKS -> LookTransport(BlocksTransport)
        ExpressiveLayout.RING -> LookTransport(RingTransport)
        ExpressiveLayout.CAROUSEL -> LookTransport(CarouselTransport)
        ExpressiveLayout.SIDE_BAR -> LookTransport(SideBarTransport)
        else -> LookTransport(CookieTransport)
    }
}

private val CookieTransport = TransportDesign(104.dp, 100f, 148f, playPlaying = 28.dp, playPaused = 52.dp, sidePlaying = 52.dp)
private val BlocksTransport = TransportDesign(152.dp, 96f, 172f, playPlaying = 48.dp, playPaused = 76.dp)
private val RingTransport = TransportDesign(84.dp, 84f, 180f, playPlaying = 28.dp, playPaused = 42.dp, sidePlaying = 42.dp, sidePaused = 42.dp)
private val CarouselTransport = TransportDesign(96.dp, 84f, 180f, playPlaying = 28.dp, playPaused = 48.dp)
private val SideBarTransport = TransportDesign(84.dp, 84f, 184f, playPlaying = 28.dp, playPaused = 42.dp)
private val OneLineTransport = TransportDesign(80.dp, 100f, 148f, playPlaying = 24.dp, playPaused = 40.dp, sidePlaying = 40.dp)
private val TrailTransport = TransportDesign(104.dp, 100f, 148f, playPlaying = 28.dp, playPaused = 52.dp, sidePlaying = 50.dp)
private val DotsTransport = TransportDesign(132.dp, 100f, 148f, playPlaying = 28.dp, playPaused = 66.dp, sidePlaying = 50.dp)
private val LyricsTransport = TransportDesign(96.dp, 100f, 148f, playPlaying = 48.dp, playPaused = 28.dp)

internal val PageEdge = 24.dp
private val DesignHeight = 860.dp

/** The lowest screen on its side that shows a layout's controls at full size. */
private fun wideDesignHeight(layout: ExpressiveLayout): Dp = when (layout) {
    ExpressiveLayout.HEADLINE -> 680.dp
    ExpressiveLayout.SOUND_BARS -> 690.dp
    ExpressiveLayout.BLOCKS -> 540.dp
    ExpressiveLayout.DIAL, ExpressiveLayout.SPLIT -> 540.dp
    else -> 440.dp
}

private const val SmallestFit = 0.6f
private const val LargestFit = 1.1f
private const val SeparatorInk = 0.2f
