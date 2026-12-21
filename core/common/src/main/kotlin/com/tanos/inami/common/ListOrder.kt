package com.tanos.inami.common

/**
 * Puts the items that [order] names in that order. Every other item stays right behind the item it follows now, so
 * nothing gets lost when [order] knows only a part of the list. Items must be distinct.
 */
fun <T : Any> List<T>.reorderedLike(order: List<T>): List<T> {
    val present = toHashSet()
    val named = order.filterTo(LinkedHashSet()) { it in present }
    val followers = HashMap<T?, MutableList<T>>()
    var anchor: T? = null
    forEach { item ->
        if (item in named) anchor = item else followers.getOrPut(anchor) { ArrayList() } += item
    }
    return buildList(size) {
        followers[null]?.let(::addAll)
        named.forEach { item ->
            add(item)
            followers[item]?.let(::addAll)
        }
    }
}

data class ListMove<T>(val item: T, val before: T?)

/**
 * The fewest moves that bring this list into [target], which holds the same distinct items: the longest run that is
 * in order already stays put. The moves are in the order they have to be made, from the end of the list to its start,
 * so every item goes in front of one that is in place.
 */
fun <T : Any> List<T>.movesTo(target: List<T>): List<ListMove<T>> {
    if (target == this) return emptyList()
    val indexNow = withIndex().associate { (index, item) -> item to index }
    // Patience sorting: tails[n] ends the best run of length n + 1 found so far.
    val tails = ArrayList<T>()
    val previous = HashMap<T, T?>()
    target.forEach { item ->
        val found = tails.binarySearchBy(indexNow.getValue(item)) { indexNow.getValue(it) }
        val at = if (found < 0) -found - 1 else found
        previous[item] = tails.getOrNull(at - 1)
        if (at == tails.size) tails += item else tails[at] = item
    }
    val staying = HashSet<T>()
    var item = tails.lastOrNull()
    while (item != null) {
        staying += item
        item = previous[item]
    }
    return target.indices.reversed()
        .filter { target[it] !in staying }
        .map { ListMove(item = target[it], before = target.getOrNull(it + 1)) }
}
