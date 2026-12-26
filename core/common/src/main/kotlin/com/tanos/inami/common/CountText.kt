package com.tanos.inami.common

/** "1 song", "12 songs", "1,234 songs". */
fun countOf(count: Long, noun: String): String = if (count == 1L) "1 $noun" else "%,d %ss".format(count, noun)

fun countOf(count: Int, noun: String): String = countOf(count.toLong(), noun)
