package com.tanos.inami.feature.widget.render

import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.tanos.inami.feature.widget.model.WidgetFamily

internal data class WidgetSizeCase(val name: String, val size: DpSize) {
    val label: String get() = "$name ${size.width.value.toInt()}x${size.height.value.toInt()}"
}

/**
 * Sizes launchers hand each family under SizeMode.Exact. Each placement reports a portrait shape (narrow,
 * tall) and a landscape shape (wide, short). Cell math was measured from Pixel Launcher options on a
 * 360dp-wide phone: the default 4-column grid, plus a dense 5-column grid for the thinnest cells. Spans
 * cover the smallest the launcher allows from the minResize values in widget_info_*.xml, the target
 * span and the largest stretch.
 */
internal object WidgetSizeMatrix {
    fun sizesFor(family: WidgetFamily): List<WidgetSizeCase> {
        val spec = specs.getValue(family)
        val floor = spec.floorOn(Standard)
        val denseFloor = spec.floorOn(Dense)
        return listOf(
            Standard.portrait("floor-p", floor), Standard.landscape("floor-l", floor),
            Standard.portrait("target-p", spec.target), Standard.landscape("target-l", spec.target),
            Standard.portrait("max-p", spec.max), Standard.landscape("max-l", spec.max),
            Dense.portrait("dense-floor", denseFloor), Dense.portrait("dense-target", spec.target.coerceColumns(Dense)),
        ).distinctBy { it.size }
    }

    private class Grid(
        val columns: Int,
        val portraitColumn: Float,
        val landscapeColumn: Float,
    ) {
        fun portraitWidth(columns: Int) = portraitColumn * columns - 12f
        fun landscapeWidth(columns: Int) = landscapeColumn * columns - 11f
        fun portraitHeight(rows: Int) = 99.5f * rows - 16.5f
        fun landscapeHeight(rows: Int) = 63.5f * rows - 10.5f

        fun portrait(name: String, span: Span) = WidgetSizeCase(name, DpSize(portraitWidth(span.columns).dp, portraitHeight(span.rows).dp))
        fun landscape(name: String, span: Span) = WidgetSizeCase(name, DpSize(landscapeWidth(span.columns).dp, landscapeHeight(span.rows).dp))
    }

    private data class Span(val columns: Int, val rows: Int) {
        fun coerceColumns(grid: Grid) = copy(columns = columns.coerceAtMost(grid.columns))
    }

    private class FamilySpec(val minResizeWidth: Float, val minResizeHeight: Float, val target: Span, val max: Span) {
        fun floorOn(grid: Grid): Span {
            val columns = (1..grid.columns).first { grid.portraitWidth(it) >= minResizeWidth || it == grid.columns }
            val rows = (1..MAX_ROWS).first { grid.portraitHeight(it) >= minResizeHeight }
            return Span(columns, rows)
        }
    }

    private val Standard = Grid(columns = 4, portraitColumn = 68.25f, landscapeColumn = 113.5f)
    private val Dense = Grid(columns = 5, portraitColumn = 55f, landscapeColumn = 90f)

    private const val MAX_ROWS = 6

    private val specs = mapOf(
        WidgetFamily.SQUARE to FamilySpec(80f, 110f, Span(2, 2), Span(4, 3)),
        WidgetFamily.WIDE to FamilySpec(180f, 40f, Span(4, 1), Span(4, 2)),
        WidgetFamily.LARGE to FamilySpec(180f, 110f, Span(4, 2), Span(4, 3)),
        WidgetFamily.TALL to FamilySpec(180f, 190f, Span(4, 3), Span(4, 4)),
    )
}
