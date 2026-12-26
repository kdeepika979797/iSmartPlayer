package com.ismartplayer.playback.lyrics

import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.Locale
import java.util.concurrent.TimeUnit

data class LyricsCandidate(
    val trackName: String,
    val artistName: String,
    val albumName: String,
    val durationSec: Long?,
    val track: LyricsTrack
)

/**
 * Optional, strictly **user-triggered** client for LRCLIB (free, no API key, no account).
 * Never invoked automatically during offline playback to uphold iSmartPlayer's privacy-first design.
 */
object LrclibClient {

    private val client by lazy {
        OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .build()
    }

    private const val USER_AGENT = "iSmartPlayer/1.0.0 (Android; offline-first media player)"

    private val audioExtensionRegex = Regex(
        """\.(?:mp3|m4a|m4b|flac|wav|ogg|opus|aac|wma|amr|aiff|alac|mp4|mkv|webm|3gp)$""",
        RegexOption.IGNORE_CASE
    )
    private val noiseBracketRegex = Regex(
        """\s*[\[\(](?:[^\]\)]*\b(?:official|lyrics?|lyric video|audio|video|mv|hd|4k|8k|remaster(?:ed)?|(?:\d+\s*)?kbps|mp3|flac|m4a|from\b|feat\.?|ft\.?|full song|slowed|reverb|pagalworld|songspk|masstamilan|naasongs|jiosaavn|mr-jatt|pendujatt)[^\]\)]*)[\]\)]""",
        RegexOption.IGNORE_CASE
    )
    private val leadingTrackNoRegex = Regex("""^\d{1,3}\s*[.\-_)]\s*""")
    private val bitrateNoiseRegex = Regex("""\b(?:64|96|128|160|192|256|320)\s*kbps\b|\bwww\.[a-z0-9\-]+\.[a-z]{2,}\b""", RegexOption.IGNORE_CASE)
    private val multiSpaceRegex = Regex("""\s{2,}""")

    private val placeholderValues = setOf(
        "unknown",
        "unknown artist",
        "unknown album",
        "various artists",
        "no artist",
        "none",
        "null",
        "untitled",
        "http",
        "https",
        "rtsp",
        "smb",
        "ftp",
        "webdav"
    )

    data class FetchOutcome(
        val track: LyricsTrack?,
        val queryUsed: String
    )

    fun fetchLyricsWithQuery(
        title: String,
        artist: String?,
        album: String?,
        durationMs: Long
    ): FetchOutcome {
        val cleanTitle = cleanQuery(title)
        val cleanArtist = sanitizeMeta(artist)
        val cleanAlbum = sanitizeMeta(album)
        val durationSec = (durationMs / 1000L).takeIf { it in 1L..3600L }

        if (cleanTitle.isBlank()) return FetchOutcome(null, title.trim())

        // 1. Exact lookup when a real artist tag is available (gracefully ignores 400/404)
        if (cleanArtist != null) {
            val urlBuilder = "https://lrclib.net/api/get".toHttpUrl().newBuilder()
                .addQueryParameter("track_name", cleanTitle)
                .addQueryParameter("artist_name", cleanArtist)
            if (cleanAlbum != null) urlBuilder.addQueryParameter("album_name", cleanAlbum)
            if (durationSec != null) urlBuilder.addQueryParameter("duration", durationSec.toString())
            val body = runCatching { executeGet(urlBuilder.build().toString(), ignoreBadRequest = true) }.getOrNull()
            if (body != null) {
                parseLyricsResponseJson(body)?.let {
                    return FetchOutcome(it, "$cleanTitle $cleanArtist")
                }
            }
        }

        // 2. Fallback search queries: title + artist -> title only -> split "Artist - Title"
        val queriesToTry = buildList {
            if (cleanArtist != null) add("$cleanTitle $cleanArtist")
            add(cleanTitle)
            if (cleanTitle.contains(" - ")) {
                val parts = cleanTitle.split(" - ").map { it.trim() }.filter { it.isNotBlank() }
                if (parts.size >= 2) {
                    add("${parts[1]} ${parts[0]}")
                    add(parts[0])
                    add(parts[1])
                }
            }
        }.distinct()

        var lastNetworkError: Throwable? = null
        for (q in queriesToTry) {
            val res = runCatching { searchCandidatesInternal(q, durationSec) }
            val candidates = res.getOrElse {
                lastNetworkError = it
                emptyList()
            }
            if (candidates.isNotEmpty()) {
                return FetchOutcome(candidates.first().track, q)
            }
        }

        if (lastNetworkError != null) {
            throw lastNetworkError
        }
        return FetchOutcome(null, queriesToTry.first())
    }

    fun fetchLyrics(
        title: String,
        artist: String?,
        album: String?,
        durationMs: Long
    ): LyricsTrack? = fetchLyricsWithQuery(title, artist, album, durationMs).track

    fun searchCandidates(
        title: String,
        artist: String?,
        durationMs: Long
    ): List<LyricsCandidate> {
        val cleanTitle = cleanQuery(title)
        val cleanArtist = sanitizeMeta(artist)
        val durationSec = (durationMs / 1000L).takeIf { it in 1L..3600L }
        val q = listOfNotNull(cleanTitle.takeIf { it.isNotBlank() }, cleanArtist).joinToString(" ").trim()
        if (q.isBlank()) return emptyList()
        return searchCandidatesInternal(q, durationSec)
    }

    fun cleanQuery(raw: String): String = raw
        .trim()
        .replace(audioExtensionRegex, "")
        .replace(leadingTrackNoRegex, "")
        .replace('_', ' ')
        .replace(noiseBracketRegex, " ")
        .replace(bitrateNoiseRegex, " ")
        .replace(multiSpaceRegex, " ")
        .trim(' ', '-', '•', '·')

    fun sanitizeMeta(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        val cleaned = cleanQuery(raw)
        val lower = cleaned.lowercase(Locale.ROOT)
        if (cleaned.isBlank() || lower.startsWith("<") || lower in placeholderValues || lower.contains("ismartplayer")) {
            return null
        }
        return cleaned
    }

    private fun searchCandidatesInternal(query: String, targetDurationSec: Long?): List<LyricsCandidate> {
        val searchUrl = "https://lrclib.net/api/search".toHttpUrl().newBuilder()
            .addQueryParameter("q", query)
            .build()
            .toString()
        val searchBody = executeGet(searchUrl, ignoreBadRequest = false) ?: return emptyList()
        return parseCandidatesArrayJson(searchBody, targetDurationSec)
    }

    private fun executeGet(url: String, ignoreBadRequest: Boolean): String? {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .header("Accept", "application/json")
            .get()
            .build()
        client.newCall(request).execute().use { resp ->
            if (resp.code == 404 || (ignoreBadRequest && resp.code == 400)) return null
            if (!resp.isSuccessful) throw IOException("LRCLIB returned HTTP ${resp.code}")
            return resp.body?.string()
        }
    }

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

    internal fun parseCandidatesArrayJson(json: String, targetDurationSec: Long?): List<LyricsCandidate> {
        val objects = splitTopLevelJsonObjects(json)
        if (objects.isEmpty()) return emptyList()
        return objects.mapNotNull { obj ->
            val track = parseLyricsResponseJson(obj) ?: return@mapNotNull null
            val trackName = extractJsonStringField(obj, "trackName")
                ?: extractJsonStringField(obj, "name")
                ?: "Unknown Track"
            val artistName = extractJsonStringField(obj, "artistName") ?: ""
            val albumName = extractJsonStringField(obj, "albumName") ?: ""
            val dur = extractJsonNumberField(obj, "duration")
            val durPenalty = if (targetDurationSec != null && dur != null) {
                kotlin.math.abs(dur - targetDurationSec)
            } else {
                30.0
            }
            val syncBonus = if (track.isSynced) 0.0 else 10_000.0
            (syncBonus + durPenalty) to LyricsCandidate(
                trackName = trackName,
                artistName = artistName,
                albumName = albumName,
                durationSec = dur?.toLong()?.takeIf { it > 0L },
                track = track
            )
        }
            .sortedBy { it.first }
            .map { it.second }
    }

    internal fun parseLyricsSearchArrayJson(json: String, targetDurationSec: Long?): LyricsTrack? =
        parseCandidatesArrayJson(json, targetDurationSec).firstOrNull()?.track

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
