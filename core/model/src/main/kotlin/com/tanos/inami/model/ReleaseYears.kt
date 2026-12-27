package com.tanos.inami.model

/**
 * Which release years to show. A decade stands for all its years until some of them are picked; empty shows everything.
 * Decades are named by their first year, songs without a usable year by [UNKNOWN].
 */
data class ReleaseYears(val decades: Set<Int> = emptySet(), val years: Set<Int> = emptySet()) {
    val isEmpty: Boolean get() = decades.isEmpty()

    fun matches(year: Int?): Boolean {
        if (isEmpty) return true
        val decade = decadeOf(year)
        return decade in decades && (decade == UNKNOWN || year in years || years.none { decadeOf(it) == decade })
    }

    fun toggleDecade(decade: Int): ReleaseYears = if (decade in decades) {
        copy(decades = decades - decade, years = years.filterTo(HashSet()) { decadeOf(it) != decade })
    } else {
        copy(decades = decades + decade)
    }

    fun toggleYear(year: Int): ReleaseYears = copy(years = if (year in years) years - year else years + year)

    /** The same rule as [matches] in SQL; only numbers go into the text. Null when nothing is chosen. */
    fun sql(column: String): String? {
        if (isEmpty) return null
        return decades.sorted().joinToString(" OR ", "(", ")") { decade ->
            val picked = years.filter { decadeOf(it) == decade }.sorted()
            when {
                decade == UNKNOWN -> "COALESCE($column, 0) NOT BETWEEN $FIRST_YEAR AND $LAST_YEAR"
                picked.isEmpty() -> "$column BETWEEN $decade AND ${decade + 9}"
                else -> "$column IN (${picked.joinToString()})"
            }
        }
    }

    companion object {
        const val UNKNOWN = 0
        private const val FIRST_YEAR = 1000
        private const val LAST_YEAR = 9999

        fun decadeOf(year: Int?): Int = if (year == null || year !in FIRST_YEAR..LAST_YEAR) UNKNOWN else year / 10 * 10
    }
}
