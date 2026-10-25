package com.tanos.inami.data.fonts

import kotlin.math.abs
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl

/** Reads family names out of Google Fonts links and picks which of a family's files to download. */
internal object GoogleFontsLink {

    /** Null when [url] isn't a Google Fonts link; empty when it is one but names no family. */
    fun families(url: HttpUrl): List<String>? = when (url.host) {
        "fonts.google.com" -> buildList {
            val segments = url.pathSegments.filter { it.isNotBlank() }
            if (segments.firstOrNull() == "specimen") segments.getOrNull(1)?.let(::add)
            url.queryParameterValues("family").filterNotNull().forEach(::add)
            url.queryParameterValues("selection.family").filterNotNull().forEach { addAll(it.split('|')) }
            if (isEmpty()) url.queryParameter("query")?.let(::add)
        }.cleaned()
        "fonts.googleapis.com" -> url.queryParameterValues("family").filterNotNull()
            .flatMap { it.split('|') }
            .cleaned()
        else -> null
    }

    fun listUrl(family: String): String =
        "https://fonts.google.com/download/list".toHttpUrl().newBuilder()
            .addQueryParameter("family", family)
            .build()
            .toString()

    /** The listing starts with `)]}'` to stop it being run as a script. */
    fun stripXssiPrefix(body: String): String = body.trimStart().removePrefix(")]}'").trimStart()

    /**
     * Static files when the family has them, because Android renders those exactly; otherwise the variable file.
     * Families like Inter ship one static set per optical size, so only the one meant for text is taken.
     */
    fun pickFiles(family: String, refs: List<Pair<String, String>>): List<Pair<String, String>> {
        val fonts = refs.filter { (name, _) -> name.endsWith(".ttf", true) || name.endsWith(".otf", true) }
        val statics = fonts.filter { it.first.startsWith("static/") }
        if (statics.isEmpty()) return fonts
        val groups = statics.groupBy { it.first.removePrefix("static/").substringBeforeLast('-') }
        val compact = family.replace(" ", "")
        val chosen = groups[compact]
            ?: groups.keys
                .filter { it.startsWith("${compact}_") }
                .mapNotNull { key -> OPTICAL_SIZE.matchEntire(key.removePrefix("${compact}_"))?.let { key to it.groupValues[1].toInt() } }
                .minByOrNull { abs(it.second - TEXT_OPTICAL_SIZE) }
                ?.first
                ?.let(groups::get)
            ?: groups.minBy { it.key.length }.value
        return chosen
    }

    private fun List<String>.cleaned(): List<String> =
        map { it.substringBefore(':').replace('+', ' ').trim() }
            .filter { it.isNotEmpty() }
            .distinctBy { it.lowercase() }

    private val OPTICAL_SIZE = Regex("(\\d+)pt")
    private const val TEXT_OPTICAL_SIZE = 18
}
