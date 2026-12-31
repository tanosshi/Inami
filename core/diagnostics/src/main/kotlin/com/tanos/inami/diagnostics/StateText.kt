package com.tanos.inami.diagnostics

/** The fields of a data class from its `toString`, so a new setting shows up in the log by itself. */
fun fieldsOf(text: String): Map<String, String> {
    val body = text.substringAfter('(', "").removeSuffix(")")
    val fields = LinkedHashMap<String, String>()
    var depth = 0
    var from = 0
    fun take(until: Int) {
        val part = body.substring(from, until).trim()
        val name = part.substringBefore('=')
        if (name.length < part.length) fields[name] = part.substringAfter('=')
    }
    body.forEachIndexed { index, letter ->
        when (letter) {
            '(', '[', '{' -> depth++
            ')', ']', '}' -> depth--
            ',' -> if (depth == 0) {
                take(index)
                from = index + 1
            }
        }
    }
    take(body.length)
    return fields
}
