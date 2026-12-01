package com.tanos.inami.provider.youtube.network.ytdlp

import com.yausername.youtubedl_android.YoutubeDLRequest

data class YtDlpRequestOptions(
    val customArguments: String = "",
    val youtubeCookieHeader: String? = null,
)

interface YtDlpRequestOptionsProvider {
    suspend fun get(): YtDlpRequestOptions
}

internal data class YtDlpOption(
    val name: String,
    val value: String? = null,
)

internal fun YoutubeDLRequest.addCustomArguments(arguments: String) {
    parseYtDlpCustomArguments(arguments).forEach { option ->
        if (option.value == null) addOption(option.name) else addOption(option.name, option.value)
    }
}

internal fun parseYtDlpCustomArguments(arguments: String): List<YtDlpOption> {
    val tokens = tokenizeYtDlpArguments(arguments)
    val options = mutableListOf<YtDlpOption>()
    var index = 0
    while (index < tokens.size) {
        val token = tokens[index]
        require(token.value.startsWith('-') && token.value != "-") {
            "Expected a yt-dlp option, found '${token.value}'"
        }
        val equalsIndex = token.value.indexOf('=').takeIf { it > 0 }
        if (equalsIndex != null) {
            options += YtDlpOption(
                name = token.value.substring(0, equalsIndex),
                value = token.value.substring(equalsIndex + 1),
            )
            index++
            continue
        }

        val next = tokens.getOrNull(index + 1)
        val hasValue = next != null && (
            next.quoted ||
                !next.value.startsWith('-') ||
                next.value.toDoubleOrNull() != null
            )
        options += YtDlpOption(token.value, next?.value?.takeIf { hasValue })
        index += if (hasValue) 2 else 1
    }
    return options
}

internal fun youtubeCookieHeaderToNetscape(cookieHeader: String): String = buildString {
    appendLine("# Netscape HTTP Cookie File")
    cookieHeader.split(';')
        .map(String::trim)
        .filter(String::isNotEmpty)
        .forEach { cookie ->
            val separator = cookie.indexOf('=')
            if (separator <= 0) return@forEach
            val name = cookie.substring(0, separator).trim()
            val value = cookie.substring(separator + 1).trim()
            if (name.any { it.isWhitespace() }) return@forEach
            append(".youtube.com\tTRUE\t/\tTRUE\t2147483647\t")
            append(name)
            append('\t')
            appendLine(value)
        }
}

private data class YtDlpToken(
    val value: String,
    val quoted: Boolean,
)

private fun tokenizeYtDlpArguments(arguments: String): List<YtDlpToken> {
    val tokens = mutableListOf<YtDlpToken>()
    val value = StringBuilder()
    var quote: Char? = null
    var quoted = false
    var started = false
    var index = 0

    fun flush() {
        if (!started) return
        tokens += YtDlpToken(value.toString(), quoted)
        value.clear()
        quoted = false
        started = false
    }

    while (index < arguments.length) {
        val char = arguments[index]
        when {
            char == '\\' && quote != '\'' && index + 1 < arguments.length -> {
                started = true
                value.append(arguments[++index])
            }
            quote != null && char == quote -> {
                quote = null
                quoted = true
                started = true
            }
            quote == null && (char == '\'' || char == '"') -> {
                quote = char
                quoted = true
                started = true
            }
            quote == null && char.isWhitespace() -> flush()
            else -> {
                started = true
                value.append(char)
            }
        }
        index++
    }
    require(quote == null) { "Unterminated quote in yt-dlp arguments" }
    flush()
    return tokens
}
