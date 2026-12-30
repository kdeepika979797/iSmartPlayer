package com.ismartplayer.data.repository

import android.content.Context
import android.net.Uri
import com.ismartplayer.core.common.dispatchers.IoDispatcher
import com.ismartplayer.core.common.format.Formatters
import com.ismartplayer.core.common.result.AppResult
import com.ismartplayer.core.common.result.runAppCatching
import com.ismartplayer.core.database.dao.PrivateAndSubtitleDao
import com.ismartplayer.core.database.entity.SubtitleDownloadEntity
import com.ismartplayer.core.security.EncryptedCredentialStore
import com.ismartplayer.data.mapper.toDomain
import com.ismartplayer.domain.model.SubtitleDownloadItem
import com.ismartplayer.domain.model.SubtitleSearchResult
import com.ismartplayer.domain.repository.SubtitleDownloadRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.EOFException
import java.io.File
import java.io.IOException
import java.net.ConnectException
import java.net.SocketException
import java.net.SocketTimeoutException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import javax.inject.Inject
import javax.inject.Singleton
import javax.net.ssl.SSLException

internal object OpenSubtitlesSupport {
    private val RETRYABLE_HTTP_CODES = setOf(429, 502, 503, 504)
    private val PRESERVED_FORMATS = setOf("SRT", "ASS", "SSA", "VTT")

    fun buildDownloadPayloadJson(fileId: Long, format: String): String {
        val normalized = format.trim().uppercase()
        return buildJsonObject {
            put("file_id", JsonPrimitive(fileId))
            // Only request format conversion when source isn't already a natively supported text format.
            if (normalized.isNotBlank() && normalized !in PRESERVED_FORMATS) {
                put("sub_format", JsonPrimitive("srt"))
            }
        }.toString()
    }

    fun isRetryableHttpCode(code: Int): Boolean = code in RETRYABLE_HTTP_CODES

    fun isRetryableIoError(error: Throwable): Boolean {
        if (error is SocketException || error is EOFException || error is ConnectException || error is SocketTimeoutException || error is SSLException) {
            return true
        }
        val msg = error.message.orEmpty().lowercase()
        return msg.contains("connection reset") ||
            msg.contains("stream_reset") ||
            msg.contains("stream was reset") ||
            msg.contains("unexpected end of stream") ||
            msg.contains("connection abort") ||
            msg.contains("broken pipe")
    }

    fun parseRetryAfterMs(header: String?, defaultMs: Long): Long {
        val seconds = header?.trim()?.toLongOrNull() ?: return defaultMs
        return (seconds * 1000L).coerceIn(300L, 3_000L)
    }

    fun buildSearchUrl(
        baseUrl: String,
        query: String,
        language: String,
        movieHash: String? = null,
        seasonNumber: Int? = null,
        episodeNumber: Int? = null
    ): String {
        val season = seasonNumber?.takeIf { it > 0 }
        val episode = episodeNumber?.takeIf { it > 0 }
        val cleanQuery = query.trim().lowercase()
        val cleanLang = language.trim().lowercase()
        // Omit moviehash when filtering by explicit season/episode so hash mismatches or searching
        // a different episode never hide valid results.
        val effectiveHash = if (season == null && episode == null) {
            movieHash?.trim()?.lowercase()?.takeIf { it.isNotBlank() }
        } else {
            null
        }
        // Parameters MUST be in strict ASCII alphabetical order to avoid OpenSubtitles' HTTP 301 canonical redirect:
        // episode_number, languages, moviehash, query, season_number.
        val urlBuilder = "$baseUrl/subtitles".toHttpUrl().newBuilder()
        if (episode != null) {
            urlBuilder.addQueryParameter("episode_number", episode.toString())
        }
        if (cleanLang.isNotBlank() && cleanLang != "all") {
            urlBuilder.addQueryParameter("languages", cleanLang)
        }
        if (effectiveHash != null) {
            urlBuilder.addQueryParameter("moviehash", effectiveHash)
        }
        if (cleanQuery.isNotBlank()) {
            urlBuilder.addQueryParameter("query", cleanQuery)
        }
        if (season != null) {
            urlBuilder.addQueryParameter("season_number", season.toString())
        }
        return urlBuilder.build().toString()
    }

    fun formatTransportError(error: Throwable): String {
        val raw = error.message.orEmpty()
        return if (isRetryableIoError(error) || raw.contains("reset", ignoreCase = true)) {
            "Connection reset by OpenSubtitles/network (${raw.ifBlank { error.javaClass.simpleName }}). " +
                "OpenSubtitles.com REST API v1 is active; this usually happens when Cloudflare or your ISP resets the connection. " +
                "Retry, switch Wi-Fi/mobile data, or try Private DNS / VPN."
        } else {
            raw.ifBlank { "Network error contacting OpenSubtitles." }
        }
    }
}

/**
 * VLC-style online subtitle search and download backed by the official OpenSubtitles.com REST API v1.
 * No API key is bundled in the app; users provide their own free OpenSubtitles.com key in
 * Subtitle Settings, stored encrypted in Android Keystore.
 *
 * Includes automatic HTTP/1.1 + Connection: close fallback retries to survive Cloudflare/Kong
 * HTTP/2 TLS resets and transient ISP connection resets.
 */
@Singleton
class OpenSubtitlesRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val dao: PrivateAndSubtitleDao,
    private val okHttpClient: OkHttpClient,
    private val credentialStore: EncryptedCredentialStore,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher
) : SubtitleDownloadRepository {

    private val json = Json { ignoreUnknownKeys = true }
    private val http1FallbackClient: OkHttpClient by lazy {
        okHttpClient.newBuilder()
            .protocols(listOf(Protocol.HTTP_1_1))
            .retryOnConnectionFailure(true)
            .build()
    }
    private val subtitlesDir: File by lazy {
        File(context.filesDir, "downloaded_subtitles").apply { mkdirs() }
    }

    override fun observeDownloadedSubtitles(): Flow<List<SubtitleDownloadItem>> =
        dao.observeSubtitleDownloads().map { list -> list.map { it.toDomain() } }

    override fun observeSubtitlesForVideo(videoUri: String): Flow<List<SubtitleDownloadItem>> =
        dao.observeSubtitlesForVideo(videoUri).map { list -> list.map { it.toDomain() } }

    override suspend fun searchSubtitles(
        query: String,
        language: String,
        videoUri: String?,
        seasonNumber: Int?,
        episodeNumber: Int?
    ): AppResult<List<SubtitleSearchResult>> = withContext(ioDispatcher) {
        runAppCatching {
            val apiKey = credentialStore.getSecretValue(EncryptedCredentialStore.KEY_OPENSUBTITLES_API)
            require(!apiKey.isNullOrBlank()) {
                "Add your free OpenSubtitles.com API key in Settings → Subtitles to search and download online subtitles."
            }

            val season = seasonNumber?.takeIf { it > 0 }
            val episode = episodeNumber?.takeIf { it > 0 }
            val movieHash = if (season == null && episode == null) {
                videoUri?.let { computeOpenSubtitlesHash(it) }
            } else {
                null
            }
            require(query.isNotBlank() || (season == null && episode == null && !movieHash.isNullOrBlank())) {
                "Enter a movie or show title to search subtitles."
            }

            val searchUrl = OpenSubtitlesSupport.buildSearchUrl(
                baseUrl = BASE_URL,
                query = query,
                language = language,
                movieHash = movieHash,
                seasonNumber = season,
                episodeNumber = episode
            )

            val request = Request.Builder()
                .url(searchUrl)
                .get()
                .header("Api-Key", apiKey)
                .header("User-Agent", USER_AGENT)
                .header("Accept", "application/json")
                .build()

            executeWithRetry(request).use { response ->
                check(response.isSuccessful) {
                    val detail = extractErrorDetail(response.body?.string().orEmpty())
                    when (response.code) {
                        401, 403 -> {
                            val suffix = if (detail.isNotBlank()) " ($detail)" else ""
                            if (detail.contains("user-agent", ignoreCase = true) || detail.contains("kong", ignoreCase = true)) {
                                "OpenSubtitles gateway blocked the request (HTTP ${response.code}$suffix). Ensure your Consumer API key is active on opensubtitles.com/consumers."
                            } else {
                                "OpenSubtitles rejected the API key (HTTP ${response.code}$suffix). Use the Consumer API key from opensubtitles.com/consumers (not your password)."
                            }
                        }
                        406 -> "OpenSubtitles request format rejected (HTTP 406${if (detail.isNotBlank()) ": $detail" else ""})."
                        429 -> "OpenSubtitles rate limit reached. Please retry in a minute."
                        else -> "Subtitle search failed (HTTP ${response.code}${if (detail.isNotBlank()) ": $detail" else ""})."
                    }
                }
                val body = response.body?.string().orEmpty()
                val parsed = json.decodeFromString(SearchResponse.serializer(), body)
                parsed.data.mapNotNull { entry ->
                    val firstFile = entry.attributes.files.firstOrNull() ?: return@mapNotNull null
                    SubtitleSearchResult(
                        fileId = firstFile.fileId,
                        fileName = firstFile.fileName.ifBlank { "${entry.attributes.release}.srt" },
                        language = entry.attributes.language,
                        releaseName = entry.attributes.release,
                        downloadCount = entry.attributes.downloadCount,
                        rating = entry.attributes.ratings,
                        format = Formatters.extensionOf(firstFile.fileName).ifBlank { "srt" }.uppercase(),
                        hearingImpaired = entry.attributes.hearingImpaired
                    )
                }
            }
        }
    }

    override suspend fun downloadSubtitle(
        result: SubtitleSearchResult,
        videoUri: String,
        videoTitle: String
    ): AppResult<SubtitleDownloadItem> = withContext(ioDispatcher) {
        runAppCatching {
            val apiKey = credentialStore.getSecretValue(EncryptedCredentialStore.KEY_OPENSUBTITLES_API)
            require(!apiKey.isNullOrBlank()) { "OpenSubtitles API key is not configured." }

            val payload = OpenSubtitlesSupport.buildDownloadPayloadJson(result.fileId, result.format)
                .toRequestBody(JSON_MEDIA_TYPE.toMediaType())

            val downloadLinkRequest = Request.Builder()
                .url("$BASE_URL/download")
                .post(payload)
                .header("Api-Key", apiKey)
                .header("User-Agent", USER_AGENT)
                .header("Accept", "application/json")
                .build()

            val directLink = executeWithRetry(downloadLinkRequest).use { response ->
                val rawBody = response.body?.string().orEmpty()
                check(response.isSuccessful) {
                    val detail = extractErrorDetail(rawBody)
                    val suffix = if (detail.isNotBlank()) " ($detail)" else ""
                    when (response.code) {
                        406 -> "OpenSubtitles rejected download request (HTTP 406$suffix). Verify your daily quota or API key."
                        429 -> "OpenSubtitles download rate limit reached$suffix. Please wait and retry."
                        503 -> "OpenSubtitles download service temporarily unavailable (HTTP 503$suffix). Retry shortly."
                        else -> "Failed to obtain subtitle download link (HTTP ${response.code}$suffix)."
                    }
                }
                val parsed = json.decodeFromString(DownloadResponse.serializer(), rawBody)
                val link = parsed.link.trim()
                check(link.startsWith("http://") || link.startsWith("https://")) {
                    parsed.message.ifBlank { "OpenSubtitles returned an invalid subtitle download link." }
                }
                link
            }

            val safeName = Formatters.sanitizeFileName(result.fileName.ifBlank { "${videoTitle}_${result.language}.srt" })
            val destFile = File(subtitlesDir, "${System.currentTimeMillis()}_$safeName")

            val fileRequest = Request.Builder()
                .url(directLink)
                .get()
                .header("User-Agent", USER_AGENT)
                .header("Accept", "*/*")
                .build()

            // Retry only the signed CDN link on resets so daily API download quota is never double-charged.
            executeWithRetry(fileRequest).use { response ->
                check(response.isSuccessful) { "Subtitle file download failed (HTTP ${response.code})." }
                val bytes = response.body?.bytes() ?: error("Empty subtitle response")
                check(bytes.isNotEmpty()) { "Downloaded subtitle file was empty." }
                destFile.writeBytes(bytes)
            }

            val entity = SubtitleDownloadEntity(
                videoUri = videoUri,
                videoTitle = videoTitle,
                language = result.language,
                fileName = safeName,
                localFilePath = destFile.absolutePath,
                source = "OpenSubtitles"
            )
            val id = dao.insertSubtitleDownload(entity)
            entity.copy(id = id).toDomain()
        }
    }

    private suspend fun executeWithRetry(baseRequest: Request): Response {
        var lastError: Throwable? = null
        val maxAttempts = 3
        for (attempt in 0 until maxAttempts) {
            val useHttp1Fresh = attempt > 0
            val client = if (useHttp1Fresh) http1FallbackClient else okHttpClient
            val req = if (useHttp1Fresh) {
                baseRequest.newBuilder().header("Connection", "close").build()
            } else {
                baseRequest
            }
            try {
                val response = client.newCall(req).execute()
                if (OpenSubtitlesSupport.isRetryableHttpCode(response.code) && attempt < maxAttempts - 1) {
                    val waitMs = OpenSubtitlesSupport.parseRetryAfterMs(
                        response.header("Retry-After"),
                        if (attempt == 0) 600L else 1_500L
                    )
                    response.close()
                    delay(waitMs)
                    continue
                }
                return response
            } catch (e: IOException) {
                lastError = e
                if (OpenSubtitlesSupport.isRetryableIoError(e) && attempt < maxAttempts - 1) {
                    delay(if (attempt == 0) 450L else 1_200L)
                    continue
                }
                throw IOException(OpenSubtitlesSupport.formatTransportError(e), e)
            }
        }
        val err = lastError ?: IOException("OpenSubtitles request failed after retries.")
        throw IOException(OpenSubtitlesSupport.formatTransportError(err), err)
    }

    override suspend fun deleteSubtitleDownload(id: Long) = withContext(ioDispatcher) {
        val existing = dao.getSubtitleDownloadById(id)
        existing?.localFilePath?.takeIf { it.isNotBlank() }?.let { path ->
            runCatching { File(path).delete() }
        }
        dao.deleteSubtitleDownload(id)
    }

    override fun hasApiKey(): Boolean =
        !credentialStore.getSecretValue(EncryptedCredentialStore.KEY_OPENSUBTITLES_API).isNullOrBlank()

    override fun saveApiKey(apiKey: String) {
        val cleaned = apiKey
            .replace("\r", "")
            .replace("\n", "")
            .trim()
            .trim('"', '\'')
            .trim()
        credentialStore.saveSecretValue(EncryptedCredentialStore.KEY_OPENSUBTITLES_API, cleaned)
    }

    override fun getMaskedApiKey(): String {
        val key = credentialStore.getSecretValue(EncryptedCredentialStore.KEY_OPENSUBTITLES_API) ?: return ""
        return if (key.length <= 6) "••••••" else "${key.take(3)}••••••${key.takeLast(3)}"
    }

    private fun extractErrorDetail(body: String): String {
        if (body.isBlank()) return ""
        val parsed = runCatching { json.decodeFromString(ApiErrorBody.serializer(), body) }.getOrNull()
        val raw = parsed?.message?.ifBlank { parsed.error }.orEmpty().ifBlank { parsed?.error.orEmpty() }
            .ifBlank { body.replace(Regex("\\s+"), " ").take(120) }
        val resetSuffix = parsed?.resetTime?.takeIf { it.isNotBlank() }?.let { " • resets $it" }.orEmpty()
        return raw + resetSuffix
    }

    /**
     * Standard OpenSubtitles 64-bit hash: fileSize + sum of little-endian 64-bit words
     * in the first 64 KB and last 64 KB of the video file.
     */
    private fun computeOpenSubtitlesHash(uriString: String): String? = runCatching {
        val uri = Uri.parse(uriString)
        val pfd = context.contentResolver.openFileDescriptor(uri, "r") ?: return null
        pfd.use {
            val size = it.statSize
            if (size < HASH_CHUNK_SIZE * 2) return null
            java.io.FileInputStream(it.fileDescriptor).channel.use { channel ->
                var hash = size
                val buf = ByteBuffer.allocate(HASH_CHUNK_SIZE).order(ByteOrder.LITTLE_ENDIAN)

                buf.clear()
                var readHead = 0
                while (readHead < HASH_CHUNK_SIZE) {
                    val r = channel.read(buf, readHead.toLong())
                    if (r <= 0) break
                    readHead += r
                }
                buf.flip()
                while (buf.remaining() >= 8) hash += buf.long

                buf.clear()
                var readTail = 0
                val tailStart = size - HASH_CHUNK_SIZE
                while (readTail < HASH_CHUNK_SIZE) {
                    val r = channel.read(buf, tailStart + readTail)
                    if (r <= 0) break
                    readTail += r
                }
                buf.flip()
                while (buf.remaining() >= 8) hash += buf.long

                String.format("%016x", hash)
            }
        }
    }.getOrNull()

    @Serializable
    private data class SearchResponse(val data: List<SubtitleEntry> = emptyList())

    @Serializable
    private data class SubtitleEntry(val attributes: SubtitleAttributes = SubtitleAttributes())

    @Serializable
    private data class SubtitleAttributes(
        val language: String = "en",
        val release: String = "",
        @SerialName("download_count") val downloadCount: Int = 0,
        val ratings: Double = 0.0,
        @SerialName("hearing_impaired") val hearingImpaired: Boolean = false,
        val files: List<SubtitleFileRef> = emptyList()
    )

    @Serializable
    private data class SubtitleFileRef(
        @SerialName("file_id") val fileId: Long = 0,
        @SerialName("file_name") val fileName: String = ""
    )

    @Serializable
    private data class DownloadResponse(
        val link: String = "",
        val message: String = "",
        val remaining: Int? = null,
        @SerialName("reset_time") val resetTime: String = ""
    )

    @Serializable
    private data class ApiErrorBody(
        val message: String = "",
        val error: String = "",
        @SerialName("reset_time") val resetTime: String = ""
    )

    companion object {
        private const val BASE_URL = "https://api.opensubtitles.com/api/v1"
        private const val JSON_MEDIA_TYPE = "application/json"
        private const val USER_AGENT = "iSmartPlayer v1.0.0"
        private const val HASH_CHUNK_SIZE = 65536
    }
}
