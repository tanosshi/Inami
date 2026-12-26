package com.tanos.inami.feature.widget.model

import com.tanos.inami.feature.widget.model.WidgetElement.ALBUM
import com.tanos.inami.feature.widget.model.WidgetElement.APP_BADGE
import com.tanos.inami.feature.widget.model.WidgetElement.ARTIST
import com.tanos.inami.feature.widget.model.WidgetElement.ARTWORK
import com.tanos.inami.feature.widget.model.WidgetElement.LABEL
import com.tanos.inami.feature.widget.model.WidgetElement.LIKE
import com.tanos.inami.feature.widget.model.WidgetElement.NEXT
import com.tanos.inami.feature.widget.model.WidgetElement.OUTPUT
import com.tanos.inami.feature.widget.model.WidgetElement.PREVIOUS
import com.tanos.inami.feature.widget.model.WidgetElement.PROGRESS
import com.tanos.inami.feature.widget.model.WidgetElement.REPEAT
import com.tanos.inami.feature.widget.model.WidgetElement.SHUFFLE
import com.tanos.inami.feature.widget.model.WidgetElement.TIMES
import kotlinx.serialization.Serializable

@Serializable
enum class WidgetFamily(val label: String, val cellsWide: Int, val cellsHigh: Int) {
    SQUARE("Square", 2, 2),
    WIDE("Wide", 4, 1),
    LARGE("Large", 4, 2),
    TALL("Up next", 4, 3),
}

@Serializable
enum class WidgetLayout(
    val title: String,
    val description: String,
    val family: WidgetFamily,
    val elements: Set<WidgetElement>,
    val motion: Boolean = false,
    val showsTitle: Boolean = true,
) {
    PIXEL(
        "Pixel Media", "Blurred art, output chip and a wavy progress line",
        WidgetFamily.LARGE, setOf(APP_BADGE, OUTPUT, ARTIST, PROGRESS, TIMES, PREVIOUS, NEXT, SHUFFLE, REPEAT, LIKE),
    ),
    EXPRESSIVE(
        "Expressive", "Big type, a shaped cover and a connected button group",
        WidgetFamily.LARGE, setOf(ARTWORK, APP_BADGE, OUTPUT, ARTIST, PROGRESS, TIMES, PREVIOUS, NEXT, LIKE),
        motion = true,
    ),
    NOW_PLAYING(
        "Now Playing", "Cover, label and a pill button that adapts from small to wide",
        WidgetFamily.LARGE, setOf(ARTWORK, LABEL, ARTIST, APP_BADGE, OUTPUT, PROGRESS),
    ),
    GLASS(
        "Glass", "Frosted card with transport controls and live times",
        WidgetFamily.LARGE, setOf(ARTWORK, ARTIST, OUTPUT, PROGRESS, TIMES, PREVIOUS, NEXT),
    ),
    HISTORY(
        "History", "Tinted cover with a history and up-next panel",
        WidgetFamily.LARGE, setOf(ARTIST, WidgetElement.HISTORY, PROGRESS, TIMES, PREVIOUS, NEXT),
    ),
    TILT(
        "Tilt", "Song card next to a diagonal cover with corner skips",
        WidgetFamily.LARGE, setOf(APP_BADGE, ARTIST),
    ),
    LYRICS(
        "Lyrics", "The line being sung with the lines around it",
        WidgetFamily.LARGE, setOf(ARTWORK, ARTIST),
    ),
    DISC(
        "Art Disc", "Round cover with a play button and a skip bubble",
        WidgetFamily.SQUARE, setOf(NEXT), motion = true, showsTitle = false,
    ),
    CARD(
        "Info Card", "Cover with badge, title, artist and time chip",
        WidgetFamily.SQUARE, setOf(ARTWORK, APP_BADGE, ARTIST, TIMES),
    ),
    SQUARE(
        "Square Player", "Blurred art, progress and three buttons",
        WidgetFamily.SQUARE, setOf(APP_BADGE, ARTIST, PROGRESS, PREVIOUS, NEXT),
    ),
    MINI(
        "Mini", "Title, artist, time chip and a round play button",
        WidgetFamily.SQUARE, setOf(APP_BADGE, ARTIST, TIMES),
    ),
    VINYL(
        "Vinyl", "A record with the cover as its label",
        WidgetFamily.SQUARE, setOf(NEXT), motion = true, showsTitle = false,
    ),
    POSTER(
        "Poster", "Full-bleed cover with the song over a soft fade",
        WidgetFamily.SQUARE, setOf(ARTIST, PROGRESS, PREVIOUS, NEXT),
    ),
    STRIP(
        "Control Strip", "Cover pill with three round buttons",
        WidgetFamily.WIDE, setOf(ARTWORK, PREVIOUS, NEXT, LIKE), showsTitle = false,
    ),
    BAR(
        "Progress Bar", "The whole bar fills as the song plays",
        WidgetFamily.WIDE, setOf(APP_BADGE, ARTIST, ALBUM, TIMES),
    ),
    COMPACT(
        "Compact", "Cover, song and two buttons in one row",
        WidgetFamily.WIDE, setOf(ARTWORK, ARTIST, PREVIOUS, NEXT),
    ),
    BUBBLE(
        "Bubble", "Round cover with the song in a speech bubble",
        WidgetFamily.WIDE, setOf(ARTIST),
    ),
    SPLIT(
        "Split Row", "Play, cover, title and skip as separate pieces",
        WidgetFamily.WIDE, setOf(ARTWORK, ARTIST, NEXT), motion = false,
    ),
    PILL(
        "Play Pill", "Just the cover and one button",
        WidgetFamily.WIDE, setOf(ARTWORK), motion = true, showsTitle = false,
    ),
    QUEUE(
        "Up Next", "Now playing on top, the queue below",
        WidgetFamily.TALL, setOf(ARTWORK, ARTIST, PREVIOUS, NEXT),
    ),
    ;

    val defaultHidden: Set<WidgetElement>
        get() = when (this) {
            PIXEL -> setOf(TIMES, LIKE)
            NOW_PLAYING -> setOf(PROGRESS)
            COMPACT -> setOf(PREVIOUS)
            SPLIT -> setOf(ARTIST)
            BAR -> setOf(ALBUM)
            else -> emptySet()
        }

    val controlPositions: List<ControlsPosition>
        get() = when (this) {
            COMPACT, PILL, QUEUE, MINI -> ControlsPosition.entries
            PIXEL, EXPRESSIVE, GLASS, SQUARE, POSTER -> listOf(ControlsPosition.BOTTOM, ControlsPosition.TOP)
            else -> emptyList()
        }

    val defaultControls: ControlsPosition
        get() = if (ControlsPosition.BESIDE in controlPositions || controlPositions.isEmpty()) ControlsPosition.BESIDE else ControlsPosition.BOTTOM

    val defaultAlignment: ControlsAlignment
        get() = when (this) {
            SQUARE, POSTER -> ControlsAlignment.SPREAD
            GLASS -> ControlsAlignment.CENTER
            else -> ControlsAlignment.START
        }

    /** Layouts whose control row follows the alignment choice; the rest keep a designed arrangement. */
    fun alignsControls(position: ControlsPosition): Boolean = when (this) {
        GLASS, SQUARE, POSTER -> true
        COMPACT, PILL, QUEUE, MINI -> position != ControlsPosition.BESIDE
        else -> false
    }

    val flipsArt: Boolean get() = this == COMPACT || this == PILL || this == GLASS || this == QUEUE || this == EXPRESSIVE

    val defaultArtSide: ArtSide get() = if (this == EXPRESSIVE) ArtSide.END else ArtSide.START

    val needsLyrics: Boolean get() = this == LYRICS

    val needsQueue: Boolean get() = this == HISTORY || this == QUEUE
}
