package com.tanos.inami.model

enum class LauncherIcon(val id: String, val label: String, internal val aliasStem: String) {
    DEFAULT("default", "Inami", "Default"),
    MONO("mono", "Mono", "Mono"),
    BLACK("black", "Black", "Black"),
    LAVENDER("lavender", "Lavender", "Lavender"),
    ROSE("rose", "Rose", "Rose"),
    HEADPHONES("headphones", "Headphones", "Headphones"),
    VINYL("vinyl", "Vinyl", "Vinyl"),
    EQUALIZER("equalizer", "Equalizer", "Equalizer"),
    ;

    companion object {
        fun fromId(id: String): LauncherIcon = entries.firstOrNull { it.id == id } ?: DEFAULT
    }
}

enum class LauncherName(val id: String, val label: String, internal val aliasSuffix: String) {
    INAMI("inami", "Inami", ""),
    MUSIC("music", "Music", "Music"),
    MUSIC_PLAYER("music_player", "Music Player", "MusicPlayer"),
    INAMI_MUSIC("inami_music", "Inami Music", "InamiMusic"),
    ;

    companion object {
        fun fromId(id: String): LauncherName = entries.firstOrNull { it.id == id } ?: INAMI
    }
}

/** Launcher `<activity-alias>` class names in the app manifest; exactly one is enabled at a time. */
object LauncherAliases {
    private const val PREFIX = "com.tanos.inami.Launcher"

    fun className(icon: LauncherIcon, name: LauncherName): String = PREFIX + icon.aliasStem + name.aliasSuffix

    val all: List<String> = LauncherIcon.entries.flatMap { icon -> LauncherName.entries.map { className(icon, it) } }
}
