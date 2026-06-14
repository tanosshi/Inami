package com.tanos.inami.data.metadata.fetchers

import android.util.Base64
import com.tanos.inami.data.metadata.cleanLyricsText
import com.tanos.inami.data.metadata.metaEncoded
import org.json.JSONArray
import org.json.JSONObject

class LyricsFetcher(private val http: MetadataHttp) {

    fun fetch(artist: String, track: String): String? {
        if (artist.isBlank() && track.isBlank()) return null
        val ua = randomBrowserUserAgent()
        val lrc = getLrcLib(artist, track, ua)
        if (lrc != null) return lrc
        val musixmatch = getMusixmatch(artist, track, ua)
        if (musixmatch != null) return musixmatch
        val vocadb = getVocaDb(artist, track, ua)
        if (vocadb != null) return vocadb
        val netease = getNetease(artist, track, ua)
        if (netease != null) return netease
        val qq = getQq(artist, track, ua)
        if (qq != null) return qq
        return null
    }

    private fun getLrcLib(artist: String, track: String, ua: String): String? {
        if (artist.isBlank() || track.isBlank()) return null
        val url = "https://lrclib.net/api/get?artist_name=${artist.metaEncoded()}&track_name=${track.metaEncoded()}"
        val json = http.getJson(url, mapOf("User-Agent" to ua)) ?: return null
        if (json.optInt("statusCode", 0) == 404) return null
        if (json.optBoolean("instrumental", false)) return "instrumental"
        val synced = json.optStr("syncedLyrics")?.replace("\r\n", "\n")?.trim()
        val plain = json.optStr("plainLyrics")?.replace("\r\n", "\n")?.trim()
        if (synced == "INSTRUMENTAL" || plain == "INSTRUMENTAL") return "instrumental"
        val raw = synced ?: plain ?: return null
        return raw.cleanLyricsText()
    }

    private fun getNetease(artist: String, track: String, ua: String): String? {
        val query = "$artist $track".trim()
        if (query.isBlank()) return null
        val headers = mapOf("Referer" to "https://music.163.com/", "User-Agent" to ua)
        val searchUrl = "https://music.163.com/api/search/get?s=${query.metaEncoded()}&type=1&limit=1&offset=0"
        val searchData = http.getJson(searchUrl, headers) ?: return null
        val song = searchData.optJSONObject("result")?.optJSONArray("songs")?.optJSONObject(0) ?: return null
        val id = song.optLong("id", 0L).takeIf { it != 0L } ?: return null
        val lyricUrl = "https://music.163.com/api/song/lyric?id=$id&lv=1&tv=1"
        val lyricData = http.getJson(lyricUrl, headers) ?: return null
        val lyric = lyricData.optJSONObject("lrc")?.optStr("lyric") ?: return null
        val hasTimestamp = listOf("[00:", "[01:", "[02:", "[03:", "[04:").any { lyric.contains(it) }
        if (!hasTimestamp && lyric.isBlank()) return null
        return lyric.cleanLyricsText()
    }

    private fun getQq(artist: String, track: String, ua: String): String? {
        val keyword = "$artist $track".trim()
        if (keyword.isBlank()) return null
        val referer = "https://y.qq.com/portal/player.html"
        val searchUrl = "https://c.y.qq.com/soso/fcgi-bin/client_search_cp?format=json&p=1&n=1&w=${keyword.metaEncoded()}"
        val searchData = http.getJson(searchUrl, mapOf("Referer" to referer, "User-Agent" to ua)) ?: return null
        val song = searchData.optJSONObject("data")
            ?.optJSONObject("song")
            ?.optJSONArray("list")
            ?.optJSONObject(0) ?: return null
        val songMid = song.optStr("songmid") ?: return null
        val now = System.currentTimeMillis()
        val lyricUrl = "https://c.y.qq.com/lyric/fcgi-bin/fcg_query_lyric_new.fcg?songmid=$songMid" +
            "&pcachetime=$now&platform=yqq&hostUin=0&needNewCode=0&ct=20&cv=1878"
        val text = http.getText(lyricUrl, mapOf("Referer" to referer, "User-Agent" to ua)) ?: return null
        val jsonText = unwrapCallback(text)
        val json = runCatching { JSONObject(jsonText) }.getOrNull() ?: return null
        val encoded = json.optStr("lyric") ?: return null
        val decoded = runCatching {
            String(Base64.decode(encoded, Base64.DEFAULT), Charsets.UTF_8)
        }.getOrNull() ?: return null
        if (decoded.isBlank()) return null
        return decoded.cleanLyricsText()
    }

    private fun unwrapCallback(text: String): String {
        val match = Regex("callback\\((.*)\\)", RegexOption.DOT_MATCHES_ALL).find(text)
        return match?.groupValues?.getOrNull(1) ?: text
    }

    private fun getVocaDb(artist: String, track: String, ua: String): String? {
        if (artist.isBlank() || track.isBlank()) return null
        val artistUrl = "https://vocadb.net/api/artists?query=${artist.metaEncoded()}&allowBaseVoicebanks=true&maxResults=10&preferAccurateMatches=false"
        val artistJson = http.getJson(artistUrl, mapOf("User-Agent" to ua)) ?: return null
        val artistItems = artistJson.optJSONArray("items") ?: return null
        val artistIds = mutableListOf<Int>()
        for (i in 0 until artistItems.length()) {
            val item = artistItems.optJSONObject(i) ?: continue
            val id = item.optInt("id", -1)
            if (id != -1) {
                artistIds.add(id)
            }
        }
        if (artistIds.isEmpty()) return null

        var songId = -1
        for (id in artistIds) {
            val songUrl = "https://vocadb.net/api/songs?query=${track.metaEncoded()}&start=0&maxResults=10&artistId%5B%5D=$id"
            val songJson = http.getJson(songUrl, mapOf("User-Agent" to ua)) ?: continue
            val songItems = songJson.optJSONArray("items") ?: continue
            if (songItems.length() > 0) {
                val songItem = songItems.optJSONObject(0) ?: continue
                songId = songItem.optInt("id", -1)
                if (songId != -1) break
            }
        }
        if (songId == -1) return null

        val lyricsUrl = "https://vocadb.net/api/songs/$songId?fields=Lyrics"
        val lyricsJson = http.getJson(lyricsUrl, mapOf("User-Agent" to ua)) ?: return null
        val lyricsArray = lyricsJson.optJSONArray("lyrics") ?: return null
        if (lyricsArray.length() == 0) return null

        val lyricsList = mutableListOf<JSONObject>()
        for (i in 0 until lyricsArray.length()) {
            val item = lyricsArray.optJSONObject(i) ?: continue
            lyricsList.add(item)
        }

        val parts = mutableListOf<JSONObject>()
        val original = lyricsList.firstOrNull {
            it.optString("translationType").equals("Original", ignoreCase = true)
        }
        original?.let { parts.add(it) }

        val romanized = lyricsList.firstOrNull {
            it.optString("translationType").contains("Romanized", ignoreCase = true)
        }
        romanized?.let { parts.add(it) }

        val translations = lyricsList.filter {
            it.optString("translationType").contains("Translation", ignoreCase = true)
        }
        parts.addAll(translations)

        if (parts.isEmpty()) return null

        return parts.mapNotNull { item ->
            val transType = item.optString("translationType", "Lyrics")
            val valText = item.optString("value")
            if (valText.isBlank()) return@mapNotNull null

            val cultureCodesArray = item.optJSONArray("cultureCodes")
            val cultureCodes = mutableListOf<String>()
            if (cultureCodesArray != null) {
                for (j in 0 until cultureCodesArray.length()) {
                    val code = cultureCodesArray.optString(j)
                    if (!code.isNullOrBlank()) {
                        cultureCodes.add(code)
                    }
                }
            }
            val cultureStr = if (cultureCodes.isNotEmpty()) " (${cultureCodes.joinToString(", ")})" else ""
            "=== $transType$cultureStr ===\n${valText.cleanLyricsText()}"
        }.joinToString("\n\n\n")
    }

    private fun getMusixmatch(artist: String, track: String, ua: String): String? {
        if (artist.isBlank() || track.isBlank()) return null
        val url = "http://158.180.60.95/v2/full?artist=${artist.metaEncoded()}&track=${track.metaEncoded()}"
        val json = http.getJson(url, mapOf("User-Agent" to ua)) ?: return null
        val synced = json.optJSONObject("syncedLyrics")?.optStr("lyrics")
        val unsynced = json.optJSONObject("unsyncedLyrics")?.optStr("lyrics")
        val raw = synced ?: unsynced ?: return null
        return raw.cleanLyricsText()
    }
}
