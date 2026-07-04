package com.tanos.inami.data.metadata.translation

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TranslationParsersTest {

    @Test
    fun `gtx concatenates translated segments preserving newlines`() {
        val body = """[[["Hello\n","こんにちは\n",null,null,10],["World","世界",null,null,10]],null,"ja"]"""
        assertEquals("Hello\nWorld", parseGtxResponse(body))
    }

    @Test
    fun `gtx single segment`() {
        val body = """[[["Good evening","こんばんは",null,null,1]],null,"ja"]"""
        assertEquals("Good evening", parseGtxResponse(body))
    }

    @Test
    fun `gtx malformed json returns null`() {
        assertNull(parseGtxResponse("not json"))
        assertNull(parseGtxResponse("{}"))
        assertNull(parseGtxResponse("[]"))
    }

    @Test
    fun `gtx empty segments returns null`() {
        assertNull(parseGtxResponse("""[[],null,"ja"]"""))
    }

    @Test
    fun `clients5 flat string shape`() {
        assertEquals("Hello\nWorld", parseClients5Response("""["Hello\nWorld"]"""))
    }

    @Test
    fun `clients5 nested array shape from sl auto`() {
        assertEquals("Hello", parseClients5Response("""[["Hello","ja"]]"""))
    }

    @Test
    fun `clients5 malformed returns null`() {
        assertNull(parseClients5Response("nope"))
        assertNull(parseClients5Response("[]"))
    }

    @Test
    fun `mozhi reads translated-text field`() {
        val json = JSONObject().put("translated-text", "Bonjour le monde")
        assertEquals("Bonjour le monde", parseMozhiResponse(json))
    }

    @Test
    fun `mozhi blank or missing returns null`() {
        assertNull(parseMozhiResponse(JSONObject()))
        assertNull(parseMozhiResponse(JSONObject().put("translated-text", "")))
    }

    @Test
    fun `mymemory reads nested translatedText`() {
        val json = JSONObject().put(
            "responseData",
            JSONObject().put("translatedText", "Hola mundo"),
        )
        assertEquals("Hola mundo", parseMyMemoryResponse(json))
    }

    @Test
    fun `mymemory missing responseData returns null`() {
        assertNull(parseMyMemoryResponse(JSONObject()))
    }

    @Test
    fun `alignTranslated splits and trims to matching count`() {
        val aligned = alignTranslated(listOf("a", "b"), "Hello \nWorld")
        assertEquals(listOf("Hello", "World"), aligned)
    }

    @Test
    fun `alignTranslated count mismatch returns null`() {
        assertNull(alignTranslated(listOf("a", "b"), "merged into one line"))
        assertNull(alignTranslated(listOf("a"), "one\ntwo"))
    }
}
