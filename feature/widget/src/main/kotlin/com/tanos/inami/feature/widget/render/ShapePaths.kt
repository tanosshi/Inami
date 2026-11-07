package com.tanos.inami.feature.widget.render

import android.graphics.Matrix
import android.graphics.Path
import android.graphics.RectF
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialShapes
import androidx.graphics.shapes.RoundedPolygon
import androidx.graphics.shapes.toPath
import com.tanos.inami.feature.widget.model.ArtShape
import com.tanos.inami.feature.widget.model.ButtonShape
import kotlin.math.min

internal sealed interface ShapeSpec {
    data class Rounded(val cornerPx: Float) : ShapeSpec
    data object Oval : ShapeSpec
    data class Corners(val startPx: Float, val endPx: Float) : ShapeSpec
    data class Polygon(val key: String) : ShapeSpec

    fun path(width: Float, height: Float): Path = when (this) {
        is Rounded -> Path().apply {
            val radius = min(cornerPx, min(width, height) / 2f)
            addRoundRect(RectF(0f, 0f, width, height), radius, radius, Path.Direction.CW)
        }
        Oval -> Path().apply { addOval(RectF(0f, 0f, width, height), Path.Direction.CW) }
        is Corners -> Path().apply {
            val limit = min(width, height) / 2f
            val start = min(startPx, limit)
            val end = min(endPx, limit)
            val radii = floatArrayOf(start, start, end, end, end, end, start, start)
            addRoundRect(RectF(0f, 0f, width, height), radii, Path.Direction.CW)
        }
        is Polygon -> polygonPath(key, width, height)
    }
}

internal fun ArtShape.spec(cornerPx: Float, width: Float, height: Float): ShapeSpec = when (this) {
    ArtShape.SQUARE -> ShapeSpec.Rounded(0f)
    ArtShape.ROUNDED -> ShapeSpec.Rounded(cornerPx)
    ArtShape.CIRCLE -> if (width == height) ShapeSpec.Oval else ShapeSpec.Rounded(min(width, height) / 2f)
    ArtShape.PILL -> ShapeSpec.Rounded(min(width, height) / 2f)
    else -> ShapeSpec.Polygon(name)
}

internal fun ButtonShape.polygonKey(): String? = if (isPolygon) name else null

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
internal fun materialPolygon(key: String): RoundedPolygon = with(MaterialShapes) {
    when (key) {
        "COOKIE_4" -> Cookie4Sided
        "COOKIE_6" -> Cookie6Sided
        "COOKIE_7" -> Cookie7Sided
        "COOKIE_9" -> Cookie9Sided
        "COOKIE_12" -> Cookie12Sided
        "FLOWER" -> Flower
        "CLOVER_4" -> Clover4Leaf
        "CLOVER_8" -> Clover8Leaf
        "SUNNY" -> Sunny
        "VERY_SUNNY" -> VerySunny
        "SOFT_BURST" -> SoftBurst
        "BURST" -> Burst
        "SOFT_BOOM" -> SoftBoom
        "PUFFY" -> Puffy
        "PUFFY_DIAMOND" -> PuffyDiamond
        "GHOSTISH" -> Ghostish
        "ARCH" -> Arch
        "FAN" -> Fan
        "GEM" -> Gem
        "PENTAGON" -> Pentagon
        "DIAMOND" -> Diamond
        "SLANTED" -> Slanted
        "OVAL" -> Oval
        "BUN" -> Bun
        "HEART" -> Heart
        "PIXEL_CIRCLE" -> PixelCircle
        else -> Circle
    }
}

private val unitPaths = HashMap<String, Path>()

private fun polygonPath(key: String, width: Float, height: Float): Path {
    val unit = synchronized(unitPaths) {
        unitPaths.getOrPut(key) {
            val polygon = materialPolygon(key)
            val bounds = polygon.calculateBounds()
            val path = polygon.toPath()
            val boundsWidth = bounds[2] - bounds[0]
            val boundsHeight = bounds[3] - bounds[1]
            path.transform(
                Matrix().apply {
                    setTranslate(-bounds[0], -bounds[1])
                    postScale(1f / boundsWidth, 1f / boundsHeight)
                },
            )
            path
        }
    }
    // Expressive shapes keep their proportions; a stretched flower reads as a broken button.
    val side = min(width, height)
    return Path(unit).apply {
        transform(Matrix().apply { setScale(side, side); postTranslate((width - side) / 2f, (height - side) / 2f) })
    }
}
