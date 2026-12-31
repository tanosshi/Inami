package com.tanos.inami.data.internal

import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import com.tanos.inami.data.BackupSettingsGroup
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.floatOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull

/**
 * Every key of the settings store with its type and the backup group it travels in. A null group never leaves the
 * device: SAF grants, caches, engine state, and custom providers, whose header secrets live in their own store and
 * travel through the decoded settings instead. A unit test fails when a key is missing here, so new settings can't
 * silently drop out of backups.
 */
internal object SettingsBackupKeys {
    enum class Kind { STRING, BOOLEAN, INT, LONG, FLOAT, STRING_SET }

    class Entry(val kind: Kind, val group: BackupSettingsGroup?)

    private val table: Map<String, Entry> = buildMap {
        fun add(group: BackupSettingsGroup?, kind: Kind, vararg names: String) = names.forEach { put(it, Entry(kind, group)) }

        val appearance = BackupSettingsGroup.APPEARANCE
        add(appearance, Kind.STRING, "nav_mode", "theme_mode", "theme_preset", "own_theme_preset", "launcher_icon", "launcher_name", "ui_preset",
            "app_font", "animation_speed", "vendor_animation_speed", "reduce_motion", "tab_indicator_style", "nav_rail_side", "side_nav_style", "bottom_bar_style",
            "activity_indicator_style", "enabled_tabs", "corner_overrides")
        add(appearance, Kind.BOOLEAN, "dynamic_color", "amoled_dark", "sync_theme_to_album", "cover_tinted_backgrounds", "cover_tinted_player", "expressive_vibrations",
            "bottom_bar_labels", "bottom_bar_album_backdrop", "mini_player_skip_button", "mini_player_play_button_filled")
        add(appearance, Kind.LONG, "custom_seed_argb", "own_seed_argb")
        add(appearance, Kind.INT, "corner_radius_dp")
        add(appearance, Kind.STRING_SET, GOALS)

        val player = BackupSettingsGroup.PLAYER
        add(player, Kind.STRING, "progress_bar_style", "progress_bar_dragging_style", "progress_bar_paused_style",
            "default_player_layout", "player_swipe_mode", "player_top_bar_style", "player_like_position",
            "player_sleep_position", "player_lyrics_position", "player_queue_position", "player_shuffle_position",
            "player_repeat_position", "player_comments_position", "player_action_order", "player_style",
            "classic_player_style", "notification_small_icon", "notification_player_actions", "head_gesture_settings",
            "saved_player_looks")
        add(player, Kind.BOOLEAN, "progress_bar_dragging_enabled", "progress_bar_paused_enabled", "fluid_progress",
            "player_comment_button", "player_top_back", "player_top_song_properties", "player_top_sleep", "player_top_lyrics",
            "player_top_queue", "player_show_shuffle", "player_show_repeat", "player_show_like", "player_show_share",
            "player_show_download", "player_show_lyrics", "player_bottom_pref_auto_artwork_fallback", "player_artwork_tap_lyrics",
            "player_always_show_lyrics", "player_center_track_info", "player_play_wide", "player_play_anim_radius",
            "player_one_line_lyric", "player_floating_card", "player_show_separator", "player_show_drag_handle",
            "samsung_shrink_cover_on_pause")
        add(player, Kind.INT, "player_one_line_lyrics_font_scale_percent", "player_play_corner_radius", "player_play_playing_radius")
        add(player, Kind.STRING_SET, "like_actions")

        val playback = BackupSettingsGroup.PLAYBACK
        add(playback, Kind.STRING, "normalization_mode", "auto_sleep_timer_schedule", "equalizer_settings", "external_audio_settings", "sponsor_block", "ambience",
            "sound_shape", "queue_end")
        add(playback, Kind.BOOLEAN, "skip_silence", "speed_pitch_linked", "fade_on_pause", "play_on_headphones", "play_alongside_apps",
            "auto_sleep_timer_enabled", "gapless_playback_enabled", "smart_shuffle_enabled",
            "crossfade_enabled", "volume_normalization_enabled", "autoplay_similar_songs", "fresh_mix_suggestions")
        add(playback, Kind.FLOAT, "pre_amp_db", "playback_speed")
        add(playback, Kind.INT, "auto_sleep_timer_bedtime_minutes", "crossfade_duration_ms", "playback_pitch_semitones", "song_gap_seconds")
        add(playback, Kind.STRING_SET, "auto_sleep_timer_inactivity_checks")

        val library = BackupSettingsGroup.LIBRARY
        add(library, Kind.STRING, "listening_habits_settings", "library_display_settings",
            "cross_sync_trigger", "home_layout", "duplicate_rules")
        add(library, Kind.BOOLEAN, "playlist_show_covers", "cross_sync_enabled", "auto_rescan_on_permission_grant",
            "minimal_quick_filter", "hide_duplicates")
        add(library, Kind.INT, "recycle_bin_retention_days")

        val metadata = BackupSettingsGroup.METADATA_AND_LYRICS
        add(metadata, Kind.STRING, "floating_lyrics_font", "floating_lyrics_animation", "floating_lyrics_layout", "lyrics_source", "translation_provider_order",
            "translation_target_language", "translated_lyrics_place", "lyrics_romanization", "lyrics_look", "lyrics_style", "enricher_behavior")
        add(metadata, Kind.BOOLEAN, "improve_streamed_covers", "auto_enrich", "auto_enrich_online_only", "floating_lyrics",
            "floating_lyrics_locked", "floating_lyrics_no_background", "floating_lyrics_auto_contrast", "auto_translate_lyrics",
            "auto_translate_comments", "auto_save_translations", "show_translate_icon_on_lyrics", "lyrics_loose_file_matching",
            "process_lyrics", "word_synced_lyrics", "predictive_word_lyrics", "search_by_lyrics_enabled", "lyrics_pre_index_enabled")
        add(metadata, Kind.LONG, "floating_lyrics_bg_color", "floating_lyrics_text_color")
        add(metadata, Kind.INT, "floating_lyrics_font_size_sp", "floating_lyrics_corner_radius_dp", "floating_lyrics_padding_dp",
            "floating_lyrics_line_count", "floating_lyrics_opacity", "lyrics_timing_offset_ms", "player_lyrics_font_scale_percent")
        add(metadata, Kind.STRING_SET, "metadata_enricher_options", "translation_providers_enabled")

        val downloads = BackupSettingsGroup.DOWNLOADS
        add(downloads, Kind.STRING, "download_format", "stream_like_download_source", "yt_dlp_custom_arguments")
        add(downloads, Kind.BOOLEAN, "legal_disclaimer_accepted", "resolve_import_downloads_enabled",
            "youtube_music_auto_download_playlists", "youtube_music_auto_download_liked", "download_wifi_only")
        add(downloads, Kind.INT, "max_concurrent_downloads")

        val services = BackupSettingsGroup.SERVICES
        add(services, Kind.STRING, "networking_settings", "streaming_fallback_settings", "soulseek_username",
            "soulseek_hidden_uploaders", "lastfm_preferences", "youtube_dns", "yt_dlp_auto_update", "ai_music")
        add(services, Kind.BOOLEAN, "hide_explicit_songs", "soulseek_search_enabled", "soulseek_streaming_enabled", "soundcloud_search_enabled",
            "streaming_enabled",
            "lastfm_recommendation_improvement", "strict_youtube_search_enabled", "ensure_youtube_music_results",
            "show_extra_search_information", "deezer_artist_search_enabled",
            "find_missing_album_songs", "scrobbling_enabled", "replace_settings_with_profile", "telemetry_enabled",
            "automatic_update_check")
        add(services, Kind.INT, "newpipe_resolve_amount")

        add(null, Kind.STRING, "custom_metadata_providers", "download_tree_uri", "lyrics_index_snapshot", "custom_font", "installed_sources")
        add(null, Kind.INT, "metadata_backfill_version", "cover_cache_limit_mb", "stream_cache_limit_mb")
        add(null, Kind.BOOLEAN, "setup_completed", "song_recognition_consent")
        add(null, Kind.LONG, "album_seed_argb", "activity_indicator_muted_until")
        add(null, Kind.STRING_SET, "saf_trees", "ignored_saf_trees", "debug_corrupted_song_ids")
    }

    val names: Set<String> get() = table.keys

    fun groupOf(name: String): BackupSettingsGroup? = table[name]?.group

    fun export(prefs: Preferences, groups: Set<BackupSettingsGroup>): Map<String, JsonElement> =
        prefs.asMap().entries.mapNotNull { (key, value) ->
            val entry = table[key.name]?.takeIf { it.group != null && it.group in groups } ?: return@mapNotNull null
            encode(entry.kind, value)?.let { key.name to it }
        }.toMap()

    /**
     * Writes the backed-up values of [groups] into [prefs]. Keys this version doesn't know and values of the wrong
     * type are skipped, so a backup from another version can never plant a value the app would fail to read.
     * Returns the groups that had at least one value restored.
     */
    fun restore(prefs: MutablePreferences, values: Map<String, JsonElement>, groups: Set<BackupSettingsGroup>): Set<BackupSettingsGroup> {
        val restored = HashSet<BackupSettingsGroup>()
        values.forEach { (name, element) ->
            val entry = table[name] ?: return@forEach
            val group = entry.group?.takeIf { it in groups } ?: return@forEach
            // Only this phone's owner knows what they want it for, so an answer given here stays.
            if (name == GOALS && !prefs[stringSetPreferencesKey(GOALS)].isNullOrEmpty()) return@forEach
            if (write(prefs, name, entry.kind, element)) restored += group
        }
        return restored
    }

    private fun encode(kind: Kind, value: Any): JsonElement? = when (kind) {
        Kind.STRING -> (value as? String)?.let(::JsonPrimitive)
        Kind.BOOLEAN -> (value as? Boolean)?.let(::JsonPrimitive)
        Kind.INT -> (value as? Int)?.let(::JsonPrimitive)
        Kind.LONG -> (value as? Long)?.let(::JsonPrimitive)
        Kind.FLOAT -> (value as? Float)?.let(::JsonPrimitive)
        Kind.STRING_SET -> (value as? Set<*>)?.let { set -> JsonArray(set.filterIsInstance<String>().map(::JsonPrimitive)) }
    }

    private fun write(prefs: MutablePreferences, name: String, kind: Kind, element: JsonElement): Boolean {
        val primitive = element as? JsonPrimitive
        when (kind) {
            Kind.STRING -> prefs[stringPreferencesKey(name)] = primitive?.takeIf { it.isString }?.content ?: return false
            Kind.BOOLEAN -> prefs[booleanPreferencesKey(name)] = primitive?.takeUnless { it.isString }?.booleanOrNull ?: return false
            Kind.INT -> prefs[intPreferencesKey(name)] = primitive?.takeUnless { it.isString }?.intOrNull ?: return false
            Kind.LONG -> prefs[longPreferencesKey(name)] = primitive?.takeUnless { it.isString }?.longOrNull ?: return false
            Kind.FLOAT -> prefs[floatPreferencesKey(name)] = primitive?.takeUnless { it.isString }?.floatOrNull ?: return false
            Kind.STRING_SET -> prefs[stringSetPreferencesKey(name)] = (element as? JsonArray)
                ?.map { (it as? JsonPrimitive)?.takeIf(JsonPrimitive::isString)?.content ?: return false }
                ?.toSet()
                ?: return false
        }
        return true
    }

    private const val GOALS = "goals"
}
