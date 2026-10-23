package com.tanos.inami.feature.shell.setup

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Celebration
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.TravelExplore
import androidx.compose.material.icons.rounded.WavingHand
import androidx.compose.material3.MaterialShapes
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.graphics.shapes.RoundedPolygon

internal enum class SetupPage(val shortTitle: String, val icon: ImageVector) {
    WELCOME("Hello", Icons.Rounded.WavingHand),
    LIBRARY("Library", Icons.Rounded.LibraryMusic),
    IMPORT("Import", Icons.Rounded.SwapHoriz),
    ENGINES("Engines", Icons.Rounded.TravelExplore),
    LAST_FM("Last.fm", Icons.Rounded.GraphicEq),
    PERSONALIZE("Personalize", Icons.Rounded.Palette),
    LAYOUT("Layout", Icons.Rounded.Dashboard),
    ENRICHER("Enricher", Icons.Rounded.AutoAwesome),
    ROUNDUP("Roundup", Icons.Rounded.Celebration),
    ;

    val isFirst: Boolean get() = ordinal == 0
    val isLast: Boolean get() = ordinal == entries.lastIndex

    /** The backdrop shapes this page settles into; the drifting shapes morph between pages. */
    val backdrop: List<RoundedPolygon>
        get() = when (this) {
            WELCOME -> listOf(MaterialShapes.Cookie12Sided, MaterialShapes.Clover4Leaf, MaterialShapes.Pill)
            LIBRARY -> listOf(MaterialShapes.Cookie9Sided, MaterialShapes.Sunny, MaterialShapes.Circle)
            IMPORT -> listOf(MaterialShapes.Arrow, MaterialShapes.Cookie6Sided, MaterialShapes.Slanted)
            ENGINES -> listOf(MaterialShapes.SoftBurst, MaterialShapes.Gem, MaterialShapes.Pentagon)
            LAST_FM -> listOf(MaterialShapes.Clover8Leaf, MaterialShapes.Heart, MaterialShapes.Cookie4Sided)
            PERSONALIZE -> listOf(MaterialShapes.Flower, MaterialShapes.Puffy, MaterialShapes.Oval)
            LAYOUT -> listOf(MaterialShapes.Square, MaterialShapes.Cookie7Sided, MaterialShapes.Triangle)
            ENRICHER -> listOf(MaterialShapes.Burst, MaterialShapes.Sunny, MaterialShapes.Ghostish)
            ROUNDUP -> listOf(MaterialShapes.VerySunny, MaterialShapes.Clover4Leaf, MaterialShapes.PixelCircle)
        }

    val heroShape: RoundedPolygon
        get() = when (this) {
            WELCOME -> MaterialShapes.Cookie12Sided
            LIBRARY -> MaterialShapes.Cookie9Sided
            IMPORT -> MaterialShapes.Slanted
            ENGINES -> MaterialShapes.SoftBurst
            LAST_FM -> MaterialShapes.Clover8Leaf
            PERSONALIZE -> MaterialShapes.Flower
            LAYOUT -> MaterialShapes.Cookie7Sided
            ENRICHER -> MaterialShapes.Sunny
            ROUNDUP -> MaterialShapes.VerySunny
        }
}
