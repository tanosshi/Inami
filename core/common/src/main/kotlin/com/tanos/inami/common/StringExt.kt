package com.tanos.inami.common

private val HTML_ENTITIES = mapOf(
    "&apos;" to "'",
    "&quot;" to "\"",
    "&lt;" to "<",
    "&gt;" to ">",
    "&amp;" to "&",
    "&nbsp;" to "\u00A0",
    "&copy;" to "©",
    "&reg;" to "®",
    "&euro;" to "€",
    "&pound;" to "£",
    "&yen;" to "¥",
    "&cent;" to "¢",
    "&times;" to "×",
    "&divide;" to "÷",
    "&plusmn;" to "±",
    "&mdash;" to "—",
    "&ndash;" to "–",
    "&hellip;" to "…",
)

private val ENTITY_REGEX = Regex("&[a-zA-Z0-9#]+;")
fun String.unescapeHtml(): String {
    if ('&' !in this && '\\' !in this && '<' !in this) return this
    val unescaped = this.replace("\\'", "'")
        .replace(Regex("<br\\s*/?>", RegexOption.IGNORE_CASE), "\n")
    if ('&' !in unescaped) return unescaped
    return ENTITY_REGEX.replace(unescaped) { match ->
        val entity = match.value
        HTML_ENTITIES[entity] ?: when {
            entity == "&#39;" -> "'"
            entity == "&#34;" -> "\""
            entity.startsWith("&#x", ignoreCase = true) -> {
                runCatching {
                    entity.substring(3, entity.length - 1).toInt(16).toChar().toString()
                }.getOrDefault(entity)
            }
            entity.startsWith("&#") -> {
                runCatching {
                    entity.substring(2, entity.length - 1).toInt().toChar().toString()
                }.getOrDefault(entity)
            }
            else -> entity
        }
    }
}
