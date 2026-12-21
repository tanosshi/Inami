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
