package com.tanos.inami.diagnostics

import java.net.URI
import java.time.Instant

object DiagnosticJson {

    fun escape(value: String): String {
        if (value.none { it == '"' || it == '\\' || it < ' ' || it == '\u2028' || it == '\u2029' }) return value
        val out = StringBuilder(value.length + 16)
        for (char in value) {
            when (char) {
                '"' -> out.append("\\\"")
                '\\' -> out.append("\\\\")
                '\n' -> out.append("\\n")
                '\r' -> out.append("\\r")
                '\t' -> out.append("\\t")
                '\b' -> out.append("\\b")
                '\u000C' -> out.append("\\f")
                '\u2028', '\u2029' -> out.append("\\u").append(char.code.toString(16).padStart(4, '0'))
                else -> if (char < ' ') {
                    out.append("\\u").append(char.code.toString(16).padStart(4, '0'))
                } else {
                    out.append(char)
                }
            }
        }
        return out.toString()
    }

    fun quote(value: String): String = "\"" + escape(value) + "\""

    fun rawValue(value: String): String {
        if (value.length in 1..24) {
            val numeric = value.toDoubleOrNull()
            if (numeric != null && numeric.isFinite() && value.none { it == ' ' }) {
                return if (value.contains('.') || value.contains('e', true)) "%.4f".format(java.util.Locale.US, numeric).trimEnd('0').trimEnd('.')
                else numeric.toLong().toString()
            }
            if (value == "true" || value == "false") return value
        }
        return quote(value)
    }

    fun line(event: DiagnosticEvent): String = buildString(256) {
        append("{\"v\":1")
        append(",\"seq\":").append(event.seq)
        append(",\"sid\":").append(quote(event.sessionId))
        append(",\"proc\":").append(quote(event.processInstance))
        append(",\"pid\":").append(event.pid)
        append(",\"wall\":").append(event.wallTimeMs)
        append(",\"up\":").append(event.uptimeMs)
        append(",\"mono\":").append(event.monotonicNs)
        append(",\"cat\":").append(quote(event.category.id))
        append(",\"sev\":").append(quote(event.severity.json))
        append(",\"name\":").append(quote(event.name))
        append(",\"f\":{")
        var first = true
        for ((key, value) in event.fields) {
            if (!first) append(',')
            first = false
            append(quote(key)).append(':').append(rawValue(value))
        }
        append("}}\n")
    }

    fun isoTime(wallMs: Long): String = Instant.ofEpochMilli(wallMs).toString()
}

object DiagnosticFields {
    const val MAX_FIELDS = 64
    const val MAX_VALUE_CHARS = 1024

    fun parse(raw: String): Map<String, String> {
        if (raw.isEmpty()) return emptyMap()
        val out = LinkedHashMap<String, String>(minOf(16, raw.length))
        var i = 0
        val length = raw.length
        while (i < length && out.size < MAX_FIELDS) {
            while (i < length && raw[i] == ' ') i++
            if (i >= length) break
            val keyStart = i
            while (i < length && raw[i] != '=' && raw[i] != ' ') i++
            val key = raw.substring(keyStart, i)
            if (i >= length || raw[i] != '=') {
                if (key.isNotEmpty()) out[key] = ""
                while (i < length && raw[i] != ' ') i++
                continue
            }
            i++
            val value: String
            if (i < length && raw[i] == '"') {
                i++
                val valueStart = i
                while (i < length && raw[i] != '"') i++
                value = raw.substring(valueStart, i)
                if (i < length) i++
            } else {
                val valueStart = i
                while (i < length && raw[i] != ' ') i++
                value = raw.substring(valueStart, i)
            }
            if (key.isNotEmpty()) out[key] = value.take(MAX_VALUE_CHARS)
        }
        return out
    }
}

object DiagnosticPrivacy {
    const val REDACTED = "[redacted]"
    const val OMITTED = "[omitted]"

    private val secretKey = Regex(
        "(?i)(token|secret|passw|authorization|cookie|credential|api[-_]?key|access[-_]?key|private[-_]?key|" +
            "refresh|signature|auth[-_]?key|client[-_]?id|client[-_]?secret)",
    )
    private val privateKeys = setOf("title", "artist", "album", "lyrics", "filename", "file", "path", "query", "data")
    private val urlKeys = setOf("uri", "url", "endpoint")

    fun filter(fields: Map<String, String>): Map<String, String> {
        if (fields.isEmpty()) return emptyMap()
        val out = LinkedHashMap<String, String>(fields.size)
        for ((key, value) in fields) {
            val cleanKey = key.take(64)
            when {
                secretKey.containsMatchIn(cleanKey) -> out[cleanKey] = REDACTED
                cleanKey in privateKeys -> out[cleanKey] = OMITTED
                cleanKey in urlKeys -> out[cleanKey] = cleanUrl(value)
                else -> out[cleanKey] = cleanValue(value)
            }
        }
        return out
    }

    private fun cleanValue(value: String): String {
        if (value.length > DiagnosticFields.MAX_VALUE_CHARS) return value.take(DiagnosticFields.MAX_VALUE_CHARS)
        if (value.startsWith("http://") || value.startsWith("https://")) return cleanUrl(value)
        return value
    }

    private fun cleanUrl(value: String): String {
        if (value.isEmpty()) return value
        val parsed = runCatching { URI(value) }.getOrNull() ?: return safeTruncate(value)
        val scheme = parsed.scheme?.lowercase()
        if (scheme == "file" || scheme == "content") return OMITTED
        val path = parsed.rawPath.orEmpty().take(160)
        val authority = parsed.rawAuthority?.substringAfter('@')?.take(120)
        return when {
            authority == null -> safeTruncate(value)
            path.isBlank() -> "$scheme://$authority"
            else -> "$scheme://$authority$path"
        }
    }

    private fun safeTruncate(value: String): String {
        val query = value.indexOf('?')
        val fragment = value.indexOf('#')
        val cut = listOf(query, fragment).filter { it > 0 }.minOrNull()
        return (if (cut == null) value else value.substring(0, cut)).take(200)
    }

    fun cleanMessage(message: String): String = cleanValue(message.replace('\n', ' ').take(400))
}
