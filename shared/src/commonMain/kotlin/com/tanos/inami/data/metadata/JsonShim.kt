package com.tanos.inami.data.metadata

import kotlinx.serialization.json.*

private val JSON_INSTANCE = Json { 
    ignoreUnknownKeys = true 
    encodeDefaults = true
    prettyPrint = true
}

fun parseJson(source: String): Any? = when (val element = JSON_INSTANCE.parseToJsonElement(source)) {
    is JsonObject -> JSONObject(element)
    is JsonArray -> JSONArray(element)
    is JsonPrimitive -> element.contentOrNull
}

class JSONObject(initialJson: JsonObject = buildJsonObject { }) {
    private val mutableJson = initialJson.toMutableMap()
    val json: JsonObject get() = JsonObject(mutableJson)

    constructor(source: String) : this(JSON_INSTANCE.parseToJsonElement(source).jsonObject)
    
    fun optString(name: String, default: String = ""): String = 
        (mutableJson[name] as? JsonPrimitive)?.contentOrNull ?: default
        
    fun optLong(name: String, default: Long = 0L): Long = 
        (mutableJson[name] as? JsonPrimitive)?.longOrNull ?: default

    fun optInt(name: String, default: Int = 0): Int = 
        (mutableJson[name] as? JsonPrimitive)?.intOrNull ?: default

    fun optDouble(name: String, default: Double = 0.0): Double = 
        (mutableJson[name] as? JsonPrimitive)?.doubleOrNull ?: default

    fun optBoolean(name: String, default: Boolean = false): Boolean = 
        (mutableJson[name] as? JsonPrimitive)?.booleanOrNull ?: default
        
    fun optJSONArray(name: String): JSONArray? = 
        (mutableJson[name] as? JsonArray)?.let { JSONArray(it) }
        
    fun optJSONObject(name: String): JSONObject? = 
        (mutableJson[name] as? JsonObject)?.let { JSONObject(it) }
        
    fun has(name: String): Boolean = mutableJson.containsKey(name)

    fun opt(name: String): Any? = when (val value = mutableJson[name]) {
        null -> null
        is JsonNull -> NULL
        is JsonObject -> JSONObject(value)
        is JsonArray -> JSONArray(value)
        else -> value.jsonPrimitive.contentOrNull
    }

    fun put(name: String, value: Any?) {
        mutableJson[name] = value.toJsonElement()
    }

    fun toString(indent: Int): String = JSON_INSTANCE.encodeToString(JsonObject.serializer(), json)
    override fun toString(): String = json.toString()

    companion object {
        val NULL = Any()
    }
}

class JSONArray(initialJson: JsonArray = buildJsonArray { }) {
    private val mutableJson = initialJson.toMutableList()
    val json: JsonArray get() = JsonArray(mutableJson)

    constructor(source: String) : this(JSON_INSTANCE.parseToJsonElement(source).jsonArray)
    constructor(items: List<*>) : this(buildJsonArray { items.forEach { add(it.toJsonElement()) } })

    val length: Int get() = mutableJson.size
    
    fun length(): Int = mutableJson.size

    fun optJSONObject(index: Int): JSONObject? = 
        (mutableJson.getOrNull(index) as? JsonObject)?.let { JSONObject(it) }

    fun optJSONArray(index: Int): JSONArray? = 
        (mutableJson.getOrNull(index) as? JsonArray)?.let { JSONArray(it) }
        
    fun optString(index: Int, default: String = ""): String = 
        (mutableJson.getOrNull(index) as? JsonPrimitive)?.contentOrNull ?: default

    fun optInt(index: Int, default: Int = 0): Int = 
        (mutableJson.getOrNull(index) as? JsonPrimitive)?.intOrNull ?: default

    fun optLong(index: Int, default: Long = 0L): Long = 
        (mutableJson.getOrNull(index) as? JsonPrimitive)?.longOrNull ?: default

    fun opt(index: Int): Any? = when (val value = mutableJson.getOrNull(index)) {
        null -> null
        is JsonNull -> JSONObject.NULL
        is JsonObject -> JSONObject(value)
        is JsonArray -> JSONArray(value)
        else -> value.jsonPrimitive.contentOrNull
    }

    fun get(index: Int): Any = opt(index) ?: ""

    fun put(value: Any?) {
        mutableJson.add(value.toJsonElement())
    }
}

private fun Any?.toJsonElement(): JsonElement = when (this) {
    null, JSONObject.NULL -> JsonNull
    is String -> JsonPrimitive(this)
    is Number -> JsonPrimitive(this)
    is Boolean -> JsonPrimitive(this)
    is JSONObject -> this.json
    is JSONArray -> this.json
    is JsonElement -> this
    is Iterable<*> -> buildJsonArray { this@toJsonElement.forEach { add(it.toJsonElement()) } }
    else -> JsonPrimitive(this.toString())
}

fun JSONObject.optStr(name: String): String? =
    optString(name, "").trim().takeIf { it.isNotBlank() }
