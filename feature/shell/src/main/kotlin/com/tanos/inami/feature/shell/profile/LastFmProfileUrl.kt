package com.tanos.inami.feature.shell.profile

import java.net.URLEncoder

private const val LAST_FM_PROFILE_BASE_URL = "https://www.last.fm/user/"

internal fun lastFmProfileUrl(username: String): String? {
    val normalizedUsername = username.trim()
    if (normalizedUsername.isEmpty()) return null

    val encodedUsername = URLEncoder
        .encode(normalizedUsername, Charsets.UTF_8.name())
        .replace("+", "%20")
    return LAST_FM_PROFILE_BASE_URL + encodedUsername
}
