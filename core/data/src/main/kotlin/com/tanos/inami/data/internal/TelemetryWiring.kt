package com.tanos.inami.data.internal

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

/** Keys whose value differs between two settings snapshots (added or mutated; removals ignored). */
fun changedSettingKeys(old: Map<String, Any?>, new: Map<String, Any?>): List<String> =
    new.entries
        .filter { (key, value) -> !old.containsKey(key) || old[key] != value }
        .map { it.key }

/**
 * Dotted paths of the fields that changed inside a setting stored as one JSON object (Ambience, equalizer, …),
 * so a single blob key still says which option moved. Empty when either side is not a JSON object.
 */
fun changedJsonFields(old: Any?, new: Any?, maxDepth: Int = 3): List<String> {
    val before = (old as? String)?.parseObject() ?: return emptyList()
    val after = (new as? String)?.parseObject() ?: return emptyList()
    return buildList { diff(before, after, "", maxDepth) }
}

private fun String.parseObject(): JsonObject? {
    if (!trimStart().startsWith("{")) return null
    return runCatching { Json.parseToJsonElement(this) as? JsonObject }.getOrNull()
}

private fun MutableList<String>.diff(old: JsonObject, new: JsonObject, prefix: String, depth: Int) {
    for ((field, value) in new) {
        val previous: JsonElement? = old[field]
        if (previous == value) continue
        val path = prefix + field
        if (depth > 1 && previous is JsonObject && value is JsonObject) {
            diff(previous, value, "$path.", depth - 1)
        } else {
            add(path)
        }
    }
    // Fields dropped from the JSON went back to their default when defaults are not encoded.
    for (field in old.keys) if (field !in new) add(prefix + field)
}
