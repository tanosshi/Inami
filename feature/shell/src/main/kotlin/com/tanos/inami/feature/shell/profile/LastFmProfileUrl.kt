package com.tanos.inami.feature.shell.profile

import com.tanos.inami.common.LastFmLinks

internal fun lastFmProfileUrl(username: String): String? = LastFmLinks.user(username)
