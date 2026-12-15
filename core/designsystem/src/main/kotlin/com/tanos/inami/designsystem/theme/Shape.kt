package com.tanos.inami.designsystem.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.ui.unit.dp

/** Preset corner sets. Every value sits on the M3 Expressive 10-step scale (0/4/8/12/16/20/28/32/48/full). */
internal object InamiShapes {

    val Default: Shapes = Shapes(
        extraSmall = RoundedCornerShape(8.dp),
        small = RoundedCornerShape(12.dp),
        medium = RoundedCornerShape(20.dp),
        large = RoundedCornerShape(28.dp),
        extraLarge = RoundedCornerShape(32.dp),
        largeIncreased = RoundedCornerShape(32.dp),
        extraLargeIncreased = RoundedCornerShape(48.dp),
        extraExtraLarge = RoundedCornerShape(48.dp),
    )

    val Rounded: Shapes = Shapes(
        extraSmall = RoundedCornerShape(8.dp),
        small = RoundedCornerShape(12.dp),
        medium = RoundedCornerShape(16.dp),
        large = RoundedCornerShape(20.dp),
        extraLarge = RoundedCornerShape(32.dp),
        largeIncreased = RoundedCornerShape(28.dp),
        extraLargeIncreased = RoundedCornerShape(48.dp),
        extraExtraLarge = RoundedCornerShape(48.dp),
    )

    val Pill: Shapes = Shapes(
        extraSmall = RoundedCornerShape(12.dp),
        small = RoundedCornerShape(20.dp),
        medium = RoundedCornerShape(28.dp),
        large = RoundedCornerShape(32.dp),
        extraLarge = RoundedCornerShape(48.dp),
        largeIncreased = RoundedCornerShape(48.dp),
        extraLargeIncreased = RoundedCornerShape(48.dp),
        extraExtraLarge = RoundedCornerShape(48.dp),
    )

    val Soft: Shapes = Shapes(
        extraSmall = RoundedCornerShape(4.dp),
        small = RoundedCornerShape(8.dp),
        medium = RoundedCornerShape(8.dp),
        large = RoundedCornerShape(12.dp),
        extraLarge = RoundedCornerShape(16.dp),
        largeIncreased = RoundedCornerShape(16.dp),
        extraLargeIncreased = RoundedCornerShape(20.dp),
        extraExtraLarge = RoundedCornerShape(28.dp),
    )

    val Sharp: Shapes = Shapes(
        extraSmall = RoundedCornerShape(0.dp),
        small = RoundedCornerShape(4.dp),
        medium = RoundedCornerShape(4.dp),
        large = RoundedCornerShape(4.dp),
        extraLarge = RoundedCornerShape(8.dp),
        largeIncreased = RoundedCornerShape(8.dp),
        extraLargeIncreased = RoundedCornerShape(8.dp),
        extraExtraLarge = RoundedCornerShape(12.dp),
    )
}
