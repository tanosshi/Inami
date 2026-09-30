package com.tanos.inami.data.internal

/** Keys whose value differs between two settings snapshots (added or mutated; removals ignored). */
fun changedSettingKeys(old: Map<String, Any?>, new: Map<String, Any?>): List<String> =
    new.entries
        .filter { (key, value) -> !old.containsKey(key) || old[key] != value }
        .map { it.key }
