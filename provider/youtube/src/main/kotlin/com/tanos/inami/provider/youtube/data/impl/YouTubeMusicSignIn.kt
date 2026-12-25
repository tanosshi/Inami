package com.tanos.inami.provider.youtube.data.impl

import com.tanos.inami.data.*
import java.security.MessageDigest
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import kotlinx.serialization.json.JsonObject

internal fun youtubeMusicAccountKey(cookieText: String, authUser: String): String {
    val authCookie = requireNotNull(authCookieValue(cookieText)) {
        "YouTube Music account key requires an authenticated cookie."
    }
    return MessageDigest.getInstance("SHA-256")
        .digest("${authUser.trim()}:$authCookie".toByteArray())
        .joinToString("") { byte -> "%02x".format(byte.toInt() and 0xff) }
        .take(24)
}

internal fun isYouTubeMusicAuthenticationFailure(error: Throwable): Boolean {
    val message = generateSequence(error) { it.cause }
        .mapNotNull(Throwable::message)
        .joinToString(" ")
        .lowercase()
    return listOf(
        "http 401",
        "http 403",
        "unauthorized",
        "forbidden",
        "login required",
        "sign in",
        "session expired",
    ).any(message::contains)
}

fun normalizeCookies(input: String): String {
    val trimmed = input.trim()
    if (trimmed.isBlank()) return ""
    val withoutPrefix = trimmed.removePrefix("Cookie:").trim()
    if ('\t' !in withoutPrefix && '=' in withoutPrefix && '\n' !in withoutPrefix) {
        return withoutPrefix.trimEnd(';')
    }
    if (withoutPrefix.startsWith("[") || withoutPrefix.startsWith("{")) {
        val root = runCatchingCancellable { ytmJson.parseToJsonElement(withoutPrefix) }.getOrNull()
        if (root != null) {
            with(YouTubeMusicParser) {
                (root as? JsonObject)?.entries?.firstOrNull { it.key.equals("cookie", ignoreCase = true) }
                    ?.value?.stringValue()?.takeIf(String::isNotBlank)?.let { return it.trimEnd(';') }
                val cookies = mutableListOf<Pair<String, String>>()
                root.walkObjects { obj ->
                    val name = obj["name"]?.stringValue()
                    val value = obj["value"]?.stringValue()
                    val domain = obj["domain"]?.stringValue().orEmpty()
                    if (name != null && value != null && (domain.isBlank() || "youtube.com" in domain)) {
                        cookies += name to value
                    }
                }
                if (cookies.isNotEmpty()) return cookies.distinctBy { it.first }.joinToString("; ") { "${it.first}=${it.second}" }
            }
        }
    }
    return withoutPrefix.lineSequence()
        .map(String::trim)
        .filter { it.isNotBlank() && (!it.startsWith("#") || it.startsWith("#HttpOnly_")) }
        .mapNotNull { line ->
            val actualLine = line.removePrefix("#HttpOnly_").trimStart()
            val columns = actualLine.split('\t')
            if (columns.size >= 7 && "youtube.com" in columns[0]) {
                columns[5] to columns[6]
            } else {
                actualLine.takeIf { '=' in it }?.substringBefore(';')?.let { cookie ->
                    cookie.substringBefore('=').trim() to cookie.substringAfter('=').trim()
                }
            }
        }
        .distinctBy { it.first }
        .joinToString("; ") { "${it.first}=${it.second}" }
}

fun extractAuthUser(input: String): String {
    val trimmed = input.trim()
    if (trimmed.startsWith("{")) {
        val root = runCatchingCancellable { ytmJson.parseToJsonElement(trimmed) as? JsonObject }.getOrNull()
        with(YouTubeMusicParser) {
            root?.entries?.firstOrNull { it.key.equals("x-goog-authuser", ignoreCase = true) }
                ?.value?.stringValue()?.takeIf(String::isNotBlank)?.let { return it }
        }
    }
    return trimmed.lineSequence()
        .map(String::trim)
        .firstOrNull { it.startsWith("x-goog-authuser:", ignoreCase = true) }
        ?.substringAfter(':')?.trim()?.takeIf(String::isNotBlank)
        ?: "0"
}

fun mergeSetCookies(existing: String, setCookieHeaders: List<String>): String {
    if (setCookieHeaders.isEmpty()) return existing
    val jar = LinkedHashMap<String, String>()
    cookiePairs(existing).forEach { (name, value) -> jar[name] = value }
    setCookieHeaders.forEach { header ->
        val pair = header.substringBefore(';')
        val name = pair.substringBefore('=').trim()
        if (name.isEmpty() || !pair.contains('=')) return@forEach
        val value = pair.substringAfter('=').trim()
        val attributes = header.substringAfter(';', "").lowercase()
        val deleted = value.isEmpty() ||
            attributes.contains("max-age=0") ||
            attributes.contains("expires=thu, 01 jan 1970")
        if (deleted) jar.remove(name) else jar[name] = value
    }
    return jar.entries.joinToString("; ") { (name, value) -> "$name=$value" }
}

fun buildSapisidAuthorization(
    sapisid: String,
    nowEpochSec: Long = System.currentTimeMillis() / 1_000L,
): String {
    val input = "$nowEpochSec $sapisid https://music.youtube.com"
    val digest = MessageDigest.getInstance("SHA-1").digest(input.toByteArray())
        .joinToString("") { byte -> "%02x".format(byte.toInt() and 0xff) }
    return "SAPISIDHASH ${nowEpochSec}_$digest"
}

internal fun cookiePairs(header: String): List<Pair<String, String>> =
    header.split(';').mapNotNull { part ->
        val name = part.substringBefore('=', "").trim()
        val value = part.substringAfter('=', "").trim()
        if (name.isBlank() || value.isBlank()) null else name to value
    }

internal fun authCookieValue(header: String): String? {
    val cookies = cookiePairs(header).associate { it.first to it.second }
    return cookies["__Secure-3PAPISID"] ?: cookies["SAPISID"]
}

internal fun webRemixVersion(): String =
    "1.${LocalDate.now(ZoneOffset.UTC).format(DateTimeFormatter.BASIC_ISO_DATE)}.01.00"
