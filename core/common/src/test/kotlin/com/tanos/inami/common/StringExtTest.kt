package com.tanos.inami.common

import org.junit.Assert.assertEquals
import org.junit.Test

class StringExtTest {

    @Test
    fun `unescapeHtml handles the full supported entity matrix`() {
        val cases = mapOf(
            "plain text" to "plain text",
            "Rock &amp; Roll" to "Rock & Roll",
            "&apos;&quot;&lt;&gt;" to "'\"<>",
            "&copy;&reg;&euro;&pound;&yen;&cent;" to "©®€£¥¢",
            "&times;&divide;&plusmn;&mdash;&ndash;&hellip;" to "×÷±—–…",
            "one<br>two<BR/>three<br />four" to "one\ntwo\nthree\nfour",
            "it\\'s" to "it's",
            "&#39;&#34;&#65;&#x42;&#X43;" to "'\"ABC",
            "&unknown; &#oops; &#xNOPE;" to "&unknown; &#oops; &#xNOPE;",
        )

        cases.forEach { (input, expected) ->
            assertEquals("input=$input", expected, input.unescapeHtml())
        }
    }
}
