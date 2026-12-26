package com.ismartplayer.playback.lyrics

import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * Optional, strictly **user-triggered** client for LRCLIB (free, no API key, no account).
 * Never invoked automatically during offline playback to uphold iSmartPlayer's privacy-first design.
 */
object LrclibClient {

    private val client by lazy {
        OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(12, TimeUnit.SECONDS)
            .build()
    }

    private const val USER_AGENT = "iSmartPlayer/1.0.0 (Android; offline-first media player)"

    fun fetchLyrics(
        title: String,
        artist: String?,
        album: String?,
        durationMs: Long
    ): LyricsTrack? {
        val cleanTitle = cleanQuery(title)
        if (cleanTitle.isBlank()) return null
        val cleanArtist = artist?.let(::cleanQuery)?.takeIf { it.isNotBlank() && !it.startsWith("<") && !it.equals("unknown", true) }
        val cleanAlbum = album?.let(::cleanQuery)?.takeIf { it.isNotBlank() && !it.startsWith("<") && !it.equals("unknown", true) }
        val durationSec = (durationMs / 1000L).takeIf { it > 0L }

        // 1. Exact lookup when artist is known
        if (cleanArtist != null) {
            val urlBuilder = "https://lrclib.net/api/get".toHttpUrl().newBuilder()
                .addQueryParameter("track_name", cleanTitle)
                .addQueryParameter("artist_name", cleanArtist)
            if (cleanAlbum != null) urlBuilder.addQueryParameter("album_name", cleanAlbum)
            if (durationSec != null) urlBuilder.addQueryParameter("duration", durationSec.toString())
            val body = executeGet(urlBuilder.build().toString())
            if (body != null) {
                parseLyricsResponseJson(body)?.let { return it }
            }
        }

        // 2. Fallback search query (works even when artist/album tags are missing or formatted differently)
        val searchQuery = listOfNotNull(cleanTitle, cleanArtist).joinToString(" ")
        val searchUrl = "https://lrclib.net/api/search".toHttpUrl().newBuilder()
            .addQueryParameter("q", searchQuery)
            .build()
            .toString()
        val searchBody = executeGet(searchUrl) ?: return null
        return parseLyricsSearchArrayJson(searchBody, durationSec)
    }

    private fun executeGet(url: String): String? {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .header("Accept", "application/json")
            .get()
            .build()
        client.newCall(request).execute().use { resp ->
            if (resp.code == 404) return null
            if (!resp.isSuccessful) throw IOException("LRCLIB returned HTTP ${resp.code}")
            return resp.body?.string()
        }
    }

    private fun cleanQuery(raw: String): String =
        raw.replace(Regex("""\s*[\[(](?:official|lyrics|audio|video|hd|4k|remastered)[^])]*[])]""", RegexOption.IGNORE_CASE), "")
            .replace('_', ' ')
            .trim()

    /**
     * Parses a single LRCLIB JSON object preferring `syncedLyrics` over `plainLyrics`.
     * Pure Kotlin so JVM unit tests run without Robolectric/`org.json`.
     */
    internal fun parseLyricsResponseJson(json: String): LyricsTrack? {
        val synced = extractJsonStringField(json, "syncedLyrics")
        if (!synced.isNullOrBlank()) {
            LyricsParser.parse(synced, LyricsSource.ONLINE_LRCLIB, "LRCLIB (Synced)")?.let { return it }
        }
        val plain = extractJsonStringField(json, "plainLyrics")
        if (!plain.isNullOrBlank()) {
            LyricsParser.parse(plain, LyricsSource.ONLINE_LRCLIB, "LRCLIB")?.let { return it }
        }
        return null
    }

    internal fun parseLyricsSearchArrayJson(json: String, targetDurationSec: Long?): LyricsTrack? {
        val objects = splitTopLevelJsonObjects(json)
        if (objects.isEmpty()) return null
        val scored = objects.mapNotNull { obj ->
            val track = parseLyricsResponseJson(obj) ?: return@mapNotNull null
            val dur = extractJsonNumberField(obj, "duration")
            val durPenalty = if (targetDurationSec != null && dur != null) {
                kotlin.math.abs(dur - targetDurationSec)
            } else {
                30.0
            }
            // Prefer synced lyrics heavily, then closest duration
            val syncBonus = if (track.isSynced) 0.0 else 10_000.0
            (syncBonus + durPenalty) to track
        }
        return scored.minByOrNull { it.first }?.second
    }

    internal fun extractJsonStringField(json: String, field: String): String? {
        val pattern = Regex(""""${Regex.escape(field)}"\s*:\s*""")
        val m = pattern.find(json) ?: return null
        var i = m.range.last + 1
        while (i < json.length && json[i].isWhitespace()) i++
        if (i >= json.length || json[i] == 'n') return null // null
        if (json[i] != '"') return null
        i++
        val sb = StringBuilder()
        while (i < json.length) {
            val ch = json[i]
            if (ch == '"') return sb.toString()
            if (ch == '\\' && i + 1 < json.length) {
                i++
                when (val esc = json[i]) {
                    '"' -> sb.append('"')
                    '\\' -> sb.append('\\')
                    '/' -> sb.append('/')
                    'b' -> sb.append('\b')
                    'f' -> sb.append('\u000C')
                    'n' -> sb.append('\n')
                    'r' -> sb.append('\r')
                    't' -> sb.append('\t')
                    'u' -> {
                        if (i + 4 < json.length) {
                            val hex = json.substring(i + 1, i + 5)
                            hex.toIntOrNull(16)?.let { sb.append(it.toChar()) }
                            i += 4
                        }
                    }
                    else -> sb.append(esc)
                }
            } else {
                sb.append(ch)
            }
            i++
        }
        return null
    }

    private fun extractJsonNumberField(json: String, field: String): Double? {
        val pattern = Regex(""""${Regex.escape(field)}"\s*:\s*(-?\d+(?:\.\d+)?)""")
        return pattern.find(json)?.groupValues?.getOrNull(1)?.toDoubleOrNull()
    }

    private fun splitTopLevelJsonObjects(json: String): List<String> {
        val objects = mutableListOf<String>()
        var depth = 0
        var inString = false
        var escaped = false
        var objStart = -1
        for (i in json.indices) {
            val ch = json[i]
            if (inString) {
                if (escaped) {
                    escaped = false
                } else if (ch == '\\') {
                    escaped = true
                } else if (ch == '"') {
                    inString = false
                }
            } else {
                when (ch) {
                    '"' -> inString = true
                    '{' -> {
                        if (depth == 0) objStart = i
                        depth++
                    }
                    '}' -> {
                        depth--
                        if (depth == 0 && objStart >= 0) {
                            objects.add(json.substring(objStart, i + 1))
                            objStart = -1
                        }
                    }
                }
            }
        }
        return objects
    }
}
