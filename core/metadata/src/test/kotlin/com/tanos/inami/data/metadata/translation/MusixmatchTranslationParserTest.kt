package com.tanos.inami.data.metadata.translation

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MusixmatchTranslationParserTest {

    private fun crowdResponse(vararg entries: Pair<String, String>): JSONObject {
        val list = JSONArray()
        entries.forEach { (source, translated) ->
            list.put(
                JSONObject().put(
                    "translation",
                    JSONObject()
                        .put("subtitle_matched_line", source)
                        .put("description", translated),
                ),
            )
        }
        return JSONObject().put(
            "message",
            JSONObject().put("body", JSONObject().put("translations_list", list)),
        )
    }

    @Test
    fun `maps matched lines to their translations`() {
        val map = parseMusixmatchTranslations(
            crowdResponse("こんにちは" to "Hello", "世界" to "World"),
        )
        assertEquals(mapOf("こんにちは" to "Hello", "世界" to "World"), map)
    }

    @Test
    fun `falls back to snippet and translation fields`() {
        val json = JSONObject().put(
            "message",
            JSONObject().put(
                "body",
                JSONObject().put(
                    "translations_list",
                    JSONArray().put(
                        JSONObject().put(
                            "translation",
                            JSONObject()
                                .put("snippet", "さようなら")
                                .put("translation", "Goodbye"),
                        ),
                    ),
                ),
            ),
        )
        assertEquals(mapOf("さようなら" to "Goodbye"), parseMusixmatchTranslations(json))
    }

    @Test
    fun `trims whitespace around keys and values`() {
        val map = parseMusixmatchTranslations(crowdResponse("  行こう  " to "  Let's go  "))
        assertEquals(mapOf("行こう" to "Let's go"), map)
    }

    @Test
    fun `skips entries missing source or translation`() {
        val list = JSONArray()
            .put(JSONObject().put("translation", JSONObject().put("subtitle_matched_line", "source only")))
            .put(JSONObject().put("translation", JSONObject().put("description", "translation only")))
        val json = JSONObject().put(
            "message",
            JSONObject().put("body", JSONObject().put("translations_list", list)),
        )
        assertTrue(parseMusixmatchTranslations(json).isEmpty())
    }

    @Test
    fun `missing body or list yields empty map`() {
        assertTrue(parseMusixmatchTranslations(JSONObject()).isEmpty())
        assertTrue(
            parseMusixmatchTranslations(
                JSONObject().put("message", JSONObject().put("body", JSONObject())),
            ).isEmpty(),
        )
    }
}
