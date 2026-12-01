package com.tanos.inami.provider.newpipe

/**
 * YouTube moved comment avatars from `commentEntityPayload.avatar` to `author.avatarThumbnailUrl`,
 * which NewPipeExtractor still doesn't read. The comment responses already pass through our
 * downloader, so avatars are captured there by channel id instead of costing extra requests.
 */
internal object YouTubeCommentAvatars {
    private const val MAX_ENTRIES = 512
    private val authorAvatar =
        Regex("\"author\":\\s*\\{\\s*\"channelId\":\\s*\"([^\"]+)\"[^{}]*?\"avatarThumbnailUrl\":\\s*\"([^\"]+)\"")
    private val avatars = object : LinkedHashMap<String, String>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>?): Boolean = size > MAX_ENTRIES
    }

    fun record(url: String, body: String?) {
        if (body == null || "youtubei/v1/next" !in url || "commentEntityPayload" !in body) return
        val found = authorAvatar.findAll(body).map { it.groupValues[1] to it.groupValues[2] }.toList()
        if (found.isEmpty()) return
        synchronized(avatars) { found.forEach { (channelId, avatar) -> avatars[channelId] = avatar } }
    }

    fun forChannelUrl(channelUrl: String?): String? {
        val channelId = channelUrl
            ?.substringAfter("/channel/", "")
            ?.substringBefore('/')
            ?.substringBefore('?')
            ?.takeIf(String::isNotBlank)
            ?: return null
        return synchronized(avatars) { avatars[channelId] }
    }
}
