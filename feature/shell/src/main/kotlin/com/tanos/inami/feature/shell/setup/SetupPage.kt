package com.tanos.inami.feature.shell.setup

import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.HighQuality
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.Lyrics
import com.tanos.inami.feature.shell.settings.LastFmLogo
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Celebration
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.TravelExplore
import androidx.compose.material.icons.rounded.WavingHand
import androidx.compose.material3.MaterialShapes
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.graphics.shapes.RoundedPolygon
import com.tanos.inami.model.UserGoal

internal enum class SetupPage(val shortTitle: String, val icon: ImageVector) {
    WELCOME("Hello", Icons.Rounded.WavingHand),
    GOALS("Goals", Icons.Rounded.Flag),
    LIBRARY("Library", Icons.Rounded.LibraryMusic),
    IMPORT("Import", Icons.Rounded.SwapHoriz),
    SOURCES("Sources", Icons.Rounded.TravelExplore),
    SOULSEEK("Soulseek", Icons.Rounded.Hub),
    SOUND("Sound", Icons.Rounded.HighQuality),
    RELAX("Relaxing sounds", Icons.Rounded.Bedtime),
    LYRICS("Lyrics", Icons.Rounded.Lyrics),
    ENRICHER("Song info", Icons.Rounded.AutoAwesome),
    LAST_FM("Last.fm", LastFmLogo),
    PERSONALIZE("Look", Icons.Rounded.Palette),
    LAYOUT("Layout", Icons.Rounded.Dashboard),
    ROUNDUP("Done", Icons.Rounded.Celebration),
    ;

    /** The backdrop shapes this page settles into; the drifting shapes morph between pages. */
    val backdrop: List<RoundedPolygon>
        get() = when (this) {
            WELCOME -> listOf(MaterialShapes.Cookie12Sided, MaterialShapes.Clover4Leaf, MaterialShapes.Pill)
            LIBRARY -> listOf(MaterialShapes.Cookie9Sided, MaterialShapes.Sunny, MaterialShapes.Circle)
            IMPORT -> listOf(MaterialShapes.Arrow, MaterialShapes.Cookie6Sided, MaterialShapes.Slanted)
            SOURCES -> listOf(MaterialShapes.SoftBurst, MaterialShapes.Gem, MaterialShapes.Pentagon)
            GOALS -> listOf(MaterialShapes.Clover4Leaf, MaterialShapes.Cookie7Sided, MaterialShapes.Diamond)
            SOULSEEK -> listOf(MaterialShapes.Gem, MaterialShapes.Clover8Leaf, MaterialShapes.Circle)
            SOUND -> listOf(MaterialShapes.Sunny, MaterialShapes.Pill, MaterialShapes.Cookie12Sided)
            RELAX -> listOf(MaterialShapes.Puffy, MaterialShapes.Oval, MaterialShapes.Circle)
            LYRICS -> listOf(MaterialShapes.Heart, MaterialShapes.Slanted, MaterialShapes.Cookie6Sided)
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
            SOURCES -> MaterialShapes.SoftBurst
            GOALS -> MaterialShapes.Clover4Leaf
            SOULSEEK -> MaterialShapes.Gem
            SOUND -> MaterialShapes.Cookie12Sided
            RELAX -> MaterialShapes.Puffy
            LYRICS -> MaterialShapes.Cookie6Sided
            LAST_FM -> MaterialShapes.Clover8Leaf
            PERSONALIZE -> MaterialShapes.Flower
            LAYOUT -> MaterialShapes.Cookie7Sided
            ENRICHER -> MaterialShapes.Sunny
            ROUNDUP -> MaterialShapes.VerySunny
        }
}

/** The pages for what someone wants Inami for. "Play my music" alone is over after the library and the look. */
internal fun setupPages(goals: Set<UserGoal>, hasSearch: Boolean, hasSoulseek: Boolean): List<SetupPage> {
    fun wants(vararg goal: UserGoal) = goal.any(goals::contains)
    return SetupPage.entries.filter { page ->
        when (page) {
            SetupPage.WELCOME, SetupPage.GOALS, SetupPage.LIBRARY, SetupPage.PERSONALIZE, SetupPage.ROUNDUP -> true
            SetupPage.IMPORT -> wants(UserGoal.MOVE_IN)
            // Playlists from another app mostly hold songs that aren't on the phone, and those play from a source.
            SetupPage.SOURCES -> hasSearch && wants(UserGoal.FIND_ONLINE, UserGoal.MOVE_IN)
            SetupPage.SOULSEEK -> hasSoulseek && wants(UserGoal.SOULSEEK)
            SetupPage.SOUND -> wants(UserGoal.BEST_SOUND)
            SetupPage.RELAX -> wants(UserGoal.RELAX)
            SetupPage.LYRICS -> wants(UserGoal.SING_ALONG)
            SetupPage.ENRICHER -> wants(UserGoal.FIND_ONLINE, UserGoal.MOVE_IN, UserGoal.SING_ALONG)
            SetupPage.LAST_FM -> wants(UserGoal.STATS)
            SetupPage.LAYOUT -> (goals - UserGoal.MY_MUSIC).isNotEmpty()
        }
    }
}
