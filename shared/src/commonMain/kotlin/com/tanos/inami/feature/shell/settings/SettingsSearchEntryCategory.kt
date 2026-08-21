package com.tanos.inami.feature.shell.settings

internal val SettingsSearchEntry.category: SettingsCategory
    get() = checkNotNull(SettingsCategory.fromTitle(section)) {
        "Unknown settings category: $section"
    }
