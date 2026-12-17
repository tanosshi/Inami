package com.tanos.inami.provider.soulseek.chat

internal object SoulseekCheckDetector {
    private val INSTRUCTION = Regex(
        "\\b(?:type|reply|respond|send|enter|answer|say|write|message me)\\b(?:\\s+(?:back|me|us))?(?:\\s+(?:with|in))?" +
            "(?:\\s+(?:the|this|a))?(?:\\s+(?:word|phrase|keyword|code))?\\s*[:=-]?\\s*[\"“'‘]?([\\p{L}\\p{N}_-]{2,40})[\"”'’]?",
        RegexOption.IGNORE_CASE,
    )
    private val QUOTED = Regex(
        "[\"“'‘]([\\p{L}\\p{N}_-]{2,40})[\"”'’]\\s*(?:to|and)\\s*(?:get|be|access|download|verify|whitelist|unlock)",
        RegexOption.IGNORE_CASE,
    )
    private val SINGLE_TOKEN = Regex("^[\\p{L}\\p{N}_-]{2,40}$")
    private val NOT_A_WORD = setOf("me", "us", "it", "this", "the", "a", "an", "to", "back", "with", "message", "pm", "msg")
    private val UNSAFE = Regex(
        "password|passphrase|login|account|seed phrase|wallet|crypto|bitcoin|\\bpay\\b|payment|donat|\\bfee\\b|price|" +
            "subscri|\\bcash\\b|paypal|venmo|https?://|www\\.|@\\w+\\.|[$€£¥₿]",
        RegexOption.IGNORE_CASE,
    )
    private val PASSED = Regex("whitelist|verified|approved|you can (?:now )?download|access granted|thank", RegexOption.IGNORE_CASE)
    private val FAILED = Regex("wrong|incorrect|try again|not (?:the )?right", RegexOption.IGNORE_CASE)

    fun findWord(text: String, transferPending: Boolean): String? {
        if (!transferPending) return null
        val trimmed = text.trim()
        if (trimmed.isEmpty() || UNSAFE.containsMatchIn(trimmed)) return null
        INSTRUCTION.findAll(trimmed).map { it.groupValues[1] }.firstOrNull { it.lowercase() !in NOT_A_WORD }?.let { return it }
        QUOTED.find(trimmed)?.groupValues?.get(1)?.let { return it }
        if (trimmed.length <= SINGLE_TOKEN_MAX && SINGLE_TOKEN.matches(trimmed)) return trimmed
        return null
    }

    fun outcome(text: String): CheckState? = when {
        FAILED.containsMatchIn(text) -> CheckState.FAILED
        PASSED.containsMatchIn(text) -> CheckState.PASSED
        else -> null
    }

    private const val SINGLE_TOKEN_MAX = 40
}
