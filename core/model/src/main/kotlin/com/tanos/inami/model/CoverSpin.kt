package com.tanos.inami.model

import kotlinx.serialization.Serializable

/** How the player's cover turns, like a record on its plate. */
@Serializable
data class CoverSpin(
    val enabled: Boolean = false,
    val part: CoverSpinPart = CoverSpinPart.COVER,
    val turnsPerMinute: Int = DEFAULT_COVER_TURNS_PER_MINUTE,
    val onPause: CoverSpinOnPause = CoverSpinOnPause.STOP,
    val direction: CoverSpinDirection = CoverSpinDirection.CLOCKWISE,
)

@Serializable
enum class CoverSpinPart {
    /** The picture goes round inside its frame. */
    COVER,

    /** The frame goes round and the picture stays upright. */
    SHAPE,
}

/** Why a look's cover shape can't turn. */
enum class CoverShapeLimit {
    /** It looks the same from every side. */
    ROUND,

    /** It fills a tall space that a turned shape would leave half empty. */
    TALL,
}

val PlayerStyle.coverShapeLimit: CoverShapeLimit?
    get() {
        val round = when (expressive.layout) {
            ExpressiveLayout.NONE -> coverShape == PlayerCoverShape.CIRCLE
            ExpressiveLayout.BLOCKS, ExpressiveLayout.CAROUSEL, ExpressiveLayout.ARCH, ExpressiveLayout.SIDE_BAR -> return CoverShapeLimit.TALL
            ExpressiveLayout.RING -> expressive.shape == ExpressiveShape.AUTO || expressive.shape == ExpressiveShape.CIRCLE
            ExpressiveLayout.COOKIE, ExpressiveLayout.HEADLINE, ExpressiveLayout.TRAIL, ExpressiveLayout.ONE_LINE -> expressive.shape == ExpressiveShape.CIRCLE
            else -> false
        }
        return if (round) CoverShapeLimit.ROUND else null
    }

/** What really turns: a shape that can't leaves it to the picture. */
val PlayerStyle.turningPart: CoverSpinPart
    get() = if (coverShapeLimit == null) coverSpin.part else CoverSpinPart.COVER

@Serializable
enum class CoverSpinOnPause {
    /** Slows down and stays at the angle it reached. */
    STOP,

    /** Goes back to standing upright. */
    STRAIGHTEN,

    KEEP_TURNING,
}

@Serializable
enum class CoverSpinDirection { CLOCKWISE, COUNTERCLOCKWISE }

const val DEFAULT_COVER_TURNS_PER_MINUTE = 4
val COVER_TURNS_PER_MINUTE_RANGE = 1..45
