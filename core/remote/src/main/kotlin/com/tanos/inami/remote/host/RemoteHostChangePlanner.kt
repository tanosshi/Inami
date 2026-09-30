package com.tanos.inami.remote.host

import com.tanos.inami.database.RemoteHostMetadataRow
import com.tanos.inami.remote.protocol.RemoteEntityType

/**
 * Maps host database invalidations to the narrowest Remote changes. Tables without a change journal
 * fall back to collection markers, but routine playback and metadata writes (a lyrics lookup, an
 * enrichment pass) name only what changed, so clients never refetch whole catalogs for them.
 */
class RemoteHostChangePlanner(private val fingerprintCapacity: Int = 4096) {
    private val lyricsPrints = lru()
    private val imagePrints = lru()

    fun forTables(tables: Set<String>): List<RemoteHostChange> = buildList {
        val songs = "songs" in tables
        if (songs || "song_genres" in tables) add(RemoteHostChange.Invalidated(RemoteEntityType.SONG))
        if (songs) add(RemoteHostChange.Invalidated(RemoteEntityType.FOLDER))
        if (songs || "albums" in tables) add(RemoteHostChange.Invalidated(RemoteEntityType.ALBUM))
        if (songs || "artists" in tables) add(RemoteHostChange.Invalidated(RemoteEntityType.ARTIST))
        if (songs || "genres" in tables || "song_genres" in tables) add(RemoteHostChange.Invalidated(RemoteEntityType.GENRE))
        if (songs || tables.any { it in PLAYLIST_TABLES }) add(RemoteHostChange.Invalidated(RemoteEntityType.PLAYLIST))
    }

    /**
     * [songIds] is null when history changed without a usable journal (a delete or bulk import).
     * Smart playlists can depend on play counts, so only their items are refreshed.
     */
    fun forPlays(songIds: Set<Long>?, smartPlaylistIds: List<String>): List<RemoteHostChange> = buildList {
        if (songIds == null) {
            add(RemoteHostChange.Invalidated(RemoteEntityType.SONG))
        } else {
            songIds.map(Long::toString).chunked(MAX_IDS).forEach { add(RemoteHostChange.Upserted(RemoteEntityType.SONG, it.toSet())) }
        }
        add(RemoteHostChange.Invalidated(RemoteEntityType.HISTORY))
        add(RemoteHostChange.Invalidated(RemoteEntityType.STATS))
        smartPlaylistIds.chunked(MAX_IDS).forEach { add(RemoteHostChange.Upserted(RemoteEntityType.PLAYLIST_ITEM, it.toSet())) }
    }

    /** Emits only lyrics and artist images whose content changed since this planner last saw them. */
    fun forMetadata(rows: List<RemoteHostMetadataRow>, overflow: Boolean): List<RemoteHostChange> {
        if (overflow) {
            lyricsPrints.clear()
            imagePrints.clear()
            return listOf(RemoteHostChange.Invalidated(RemoteEntityType.LYRICS), RemoteHostChange.Invalidated(RemoteEntityType.ARTIST))
        }
        val lyricSongs = linkedSetOf<String>()
        val artists = linkedSetOf<String>()
        for (row in rows) {
            val lyrics = "${row.lyricsLength}:${row.lyricsOrigin.orEmpty()}"
            if (lyricsPrints.put(row.songId, lyrics) != lyrics) lyricSongs += row.songId.toString()
            val image = row.artistImageUrl.orEmpty()
            if ((imagePrints.put(row.songId, image) ?: "") != image) row.artistId?.let { artists += it.toString() }
        }
        return buildList {
            lyricSongs.chunked(MAX_IDS).forEach { add(RemoteHostChange.Upserted(RemoteEntityType.LYRICS, it.toSet())) }
            artists.chunked(MAX_IDS).forEach { add(RemoteHostChange.Upserted(RemoteEntityType.ARTIST, it.toSet())) }
        }
    }

    private fun lru() = object : LinkedHashMap<Long, String>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Long, String>?) = size > fingerprintCapacity
    }

    companion object {
        const val MAX_IDS = 500
        val TABLES = arrayOf("songs", "albums", "artists", "genres", "song_genres", "playlists", "playlist_songs",
            "play_events", "metadata_cache", "smart_playlists", "cross_sync_playlist_links", "playlist_import_logs")
        private val PLAYLIST_TABLES = setOf("playlists", "playlist_songs", "smart_playlists",
            "cross_sync_playlist_links", "playlist_import_logs")
    }
}
