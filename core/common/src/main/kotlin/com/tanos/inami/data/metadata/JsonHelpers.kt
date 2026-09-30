package com.tanos.inami.data.metadata

import org.json.JSONObject
import org.json.JSONTokener

fun parseJson(source: String): Any? = JSONTokener(source).nextValue()

fun JSONObject.optStr(name: String): String? =
    optString(name, "").trim().takeIf { it.isNotBlank() }
