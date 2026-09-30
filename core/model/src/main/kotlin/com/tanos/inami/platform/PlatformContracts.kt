package com.tanos.inami.platform


enum class InamiLayoutMode {
    Compact,
    Medium,
    Expanded,
}

fun inamiLayoutModeForWidth(widthDp: Float): InamiLayoutMode = when {
    widthDp < 600f -> InamiLayoutMode.Compact
    widthDp < 1_000f -> InamiLayoutMode.Medium
    else -> InamiLayoutMode.Expanded
}

@JvmInline
value class PathRef(val value: String) {
    init {
        require(value.isNotBlank()) { "PathRef cannot be blank" }
    }
}
