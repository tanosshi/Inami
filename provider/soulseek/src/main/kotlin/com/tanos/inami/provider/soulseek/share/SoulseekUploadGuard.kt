package com.tanos.inami.provider.soulseek.share

/**
 * Recognises the generated usernames of the scraper and streaming bots Soulseek users report, by name shape only:
 * `wordWord1234` (lumenMeadow2468, cobaltBrooks5472), four or more capitalised words glued together
 * (TheCookFeelsBraveNearby), and long hex strings. Narrow on purpose: a human with an odd name, a new user with an
 * empty share and automated archivers that share back all pass.
 */
internal object SoulseekBotNames {
    private val WORD_WORD_DIGITS = Regex("^[a-z]{3,12}[A-Z][a-z]{2,12}\\d{3,4}$")
    private val GLUED_WORDS = Regex("^(?:[A-Z][a-z]{1,12}){4,}$")
    private val HEX = Regex("^[0-9a-f]{16,}$")

    fun looksLikeBot(username: String): Boolean {
        val name = username.trim()
        return WORD_WORD_DIGITS.matches(name) ||
            GLUED_WORDS.matches(name) ||
            (HEX.matches(name) && name.any(Char::isDigit) && name.any(Char::isLetter))
    }
}

internal class RepeatRequestLimiter(
    private val limit: Int = DEFAULT_LIMIT,
    private val windowMs: Long = WINDOW_MS,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val requests = HashMap<String, ArrayDeque<Long>>()

    @Synchronized
    fun allow(peer: String, path: String): Boolean {
        val now = clock()
        prune(now)
        val times = requests.getOrPut("${peer.lowercase()}\u0000${path.lowercase()}") { ArrayDeque() }
        if (times.size >= limit) return false
        times.addLast(now)
        return true
    }

    private fun prune(now: Long) {
        val iterator = requests.values.iterator()
        while (iterator.hasNext()) {
            val times = iterator.next()
            while (times.isNotEmpty() && now - times.first() >= windowMs) times.removeFirst()
            if (times.isEmpty()) iterator.remove()
        }
    }

    companion object {
        const val DEFAULT_LIMIT = 10
        const val WINDOW_MS = 60 * 60_000L
    }
}
