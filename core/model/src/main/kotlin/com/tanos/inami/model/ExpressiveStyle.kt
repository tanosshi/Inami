package com.tanos.inami.model

import kotlinx.serialization.Serializable

/** A part of an expressive player that can be moved up or down as a whole. */
@Serializable
enum class ExpressiveSection {
    PICTURE,
    DETAILS,
    PROGRESS,
    CONTROLS,
    UP_NEXT,
    ACTIONS,
}

/** What the editor offers for a layout beyond the settings every player has. */
enum class ExpressiveOption {
    SHAPE,
    SIDE,
    PICTURE_SIZE,
    TEXT_SIZE,
    BAR_COUNT,
    TOUCH_SEEK,
    HIDE_BUTTONS,
}

/**
 * The solid-colour players. [sections] is the order a layout is designed in, [options] what can be changed about it
 * besides its colour, morphing and control size.
 */
@Serializable
enum class ExpressiveLayout(
    val sections: List<ExpressiveSection> = emptyList(),
    val options: Set<ExpressiveOption> = emptySet(),
) {
    NONE,
    COOKIE(StandardSections, setOf(ExpressiveOption.SHAPE, ExpressiveOption.PICTURE_SIZE)),
    BLOCKS(StandardSections, setOf(ExpressiveOption.SIDE)),
    HEADLINE(
        StandardSections,
        setOf(ExpressiveOption.SHAPE, ExpressiveOption.SIDE, ExpressiveOption.TEXT_SIZE),
    ),
    BIG_BUTTON(
        listOf(
            ExpressiveSection.DETAILS,
            ExpressiveSection.PICTURE,
            ExpressiveSection.PROGRESS,
            ExpressiveSection.CONTROLS,
            ExpressiveSection.ACTIONS,
        ),
        setOf(ExpressiveOption.SHAPE, ExpressiveOption.PICTURE_SIZE),
    ),
    RING(StandardSections, setOf(ExpressiveOption.SHAPE, ExpressiveOption.PICTURE_SIZE)),
    TIDE(
        listOf(
            ExpressiveSection.PICTURE,
            ExpressiveSection.DETAILS,
            ExpressiveSection.CONTROLS,
            ExpressiveSection.ACTIONS,
        ),
        setOf(ExpressiveOption.SIDE, ExpressiveOption.TEXT_SIZE, ExpressiveOption.TOUCH_SEEK),
    ),
    QUEUE_DECK(
        listOf(ExpressiveSection.PICTURE, ExpressiveSection.UP_NEXT, ExpressiveSection.ACTIONS),
        setOf(ExpressiveOption.SIDE),
    ),
    CAROUSEL(StandardSections, setOf(ExpressiveOption.PICTURE_SIZE)),
    LOUD_LYRICS(
        listOf(ExpressiveSection.PICTURE, ExpressiveSection.CONTROLS, ExpressiveSection.ACTIONS),
        setOf(ExpressiveOption.SIDE, ExpressiveOption.TEXT_SIZE),
    ),
    ARCH(StandardSections, setOf(ExpressiveOption.SIDE, ExpressiveOption.PICTURE_SIZE)),
    SIDE_BAR(
        listOf(
            ExpressiveSection.PICTURE,
            ExpressiveSection.DETAILS,
            ExpressiveSection.CONTROLS,
            ExpressiveSection.ACTIONS,
        ),
        setOf(ExpressiveOption.SIDE),
    ),
    SOUND_BARS(
        listOf(
            ExpressiveSection.DETAILS,
            ExpressiveSection.PICTURE,
            ExpressiveSection.PROGRESS,
            ExpressiveSection.CONTROLS,
            ExpressiveSection.ACTIONS,
        ),
        setOf(ExpressiveOption.SIDE, ExpressiveOption.BAR_COUNT),
    ),
    TRAIL(StandardSections, setOf(ExpressiveOption.SHAPE, ExpressiveOption.SIDE, ExpressiveOption.PICTURE_SIZE)),
    DOTS(
        listOf(
            ExpressiveSection.DETAILS,
            ExpressiveSection.PICTURE,
            ExpressiveSection.PROGRESS,
            ExpressiveSection.CONTROLS,
            ExpressiveSection.ACTIONS,
        ),
        setOf(ExpressiveOption.SHAPE, ExpressiveOption.SIDE, ExpressiveOption.BAR_COUNT),
    ),
    DIAL(
        listOf(
            ExpressiveSection.PICTURE,
            ExpressiveSection.DETAILS,
            ExpressiveSection.ACTIONS,
            ExpressiveSection.CONTROLS,
        ),
        setOf(ExpressiveOption.SIDE, ExpressiveOption.PICTURE_SIZE),
    ),
    SPLIT(
        listOf(
            ExpressiveSection.PICTURE,
            ExpressiveSection.DETAILS,
            ExpressiveSection.ACTIONS,
            ExpressiveSection.CONTROLS,
        ),
        setOf(ExpressiveOption.SIDE, ExpressiveOption.PICTURE_SIZE),
    ),
    ONE_LINE(
        StandardSections,
        setOf(
            ExpressiveOption.SHAPE,
            ExpressiveOption.SIDE,
            ExpressiveOption.PICTURE_SIZE,
            ExpressiveOption.TEXT_SIZE,
            ExpressiveOption.HIDE_BUTTONS,
        ),
    ),
    ;

    /** Seeking happens on the picture itself instead of on a bar in the chosen style. */
    val seeksOnPicture: Boolean
        get() = when (this) {
            RING, TIDE, SIDE_BAR, SOUND_BARS, TRAIL, DOTS, DIAL, ONE_LINE -> true
            else -> false
        }
}

private val StandardSections = listOf(
    ExpressiveSection.PICTURE,
    ExpressiveSection.DETAILS,
    ExpressiveSection.PROGRESS,
    ExpressiveSection.CONTROLS,
    ExpressiveSection.ACTIONS,
)

@Serializable
enum class ExpressiveTone {
    /** What the layout was designed in. */
    AUTO,
    NEUTRAL,
    PRIMARY,
    SECONDARY,
    TERTIARY,
}

@Serializable
enum class ExpressiveShape {
    /** What the layout was designed with. */
    AUTO,
    COOKIE,
    SCALLOP,
    CLOVER,
    FLOWER,
    SUNNY,
    CIRCLE,
    SQUARE,
}

@Serializable
data class ExpressiveStyle(
    val layout: ExpressiveLayout = ExpressiveLayout.NONE,
    /** The moved order; empty keeps the layout's own. Read it through [sections]. */
    val sectionOrder: List<ExpressiveSection> = emptyList(),
    val tone: ExpressiveTone = ExpressiveTone.AUTO,
    val shape: ExpressiveShape = ExpressiveShape.AUTO,
    /** Shapes change between playing and paused. */
    val morph: Boolean = true,
    /** Swaps the sides of the parts that stand next to each other. */
    val mirrored: Boolean = false,
    val pictureSizePercent: Int = 100,
    val textSizePercent: Int = 100,
    val controlSizePercent: Int = 100,
    val barCount: Int = DEFAULT_SOUND_BARS,
    val touchSeek: Boolean = true,
    /** The page shows no buttons until it is held. */
    val hideButtons: Boolean = true,
) {
    /** Every section the layout has exactly once, moved ones first in their order. */
    val sections: List<ExpressiveSection>
        get() = if (sectionOrder.isEmpty()) layout.sections else (sectionOrder.filter { it in layout.sections } + layout.sections).distinct()

    fun has(option: ExpressiveOption): Boolean = option in layout.options

    fun withSections(order: List<ExpressiveSection>): ExpressiveStyle =
        copy(sectionOrder = if (order == layout.sections) emptyList() else order)

    /** The layout as it was designed, without any change made to it. */
    fun reset(): ExpressiveStyle = ExpressiveStyle(layout = layout)

    fun normalized(): ExpressiveStyle = copy(
        sectionOrder = if (sectionOrder.isEmpty() || sections == layout.sections) emptyList() else sections,
        pictureSizePercent = pictureSizePercent.coerceIn(EXPRESSIVE_PICTURE_RANGE),
        textSizePercent = textSizePercent.coerceIn(EXPRESSIVE_TEXT_RANGE),
        controlSizePercent = controlSizePercent.coerceIn(EXPRESSIVE_CONTROL_RANGE),
        barCount = barCount.coerceIn(SOUND_BARS_RANGE),
    )
}

const val DEFAULT_SOUND_BARS = 24
val SOUND_BARS_RANGE = 12..48
val EXPRESSIVE_PICTURE_RANGE = 60..100
val EXPRESSIVE_TEXT_RANGE = 60..120
val EXPRESSIVE_CONTROL_RANGE = 80..120
