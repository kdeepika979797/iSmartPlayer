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
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import javax.inject.Inject
import javax.inject.Singleton

/**
 * VLC-style online subtitle search and download backed by the official OpenSubtitles REST API v1.
 * No API key is bundled in the app; users provide their own free OpenSubtitles.com key in
 * Subtitle Settings, stored encrypted in Android Keystore.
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
        videoUri: String?
    ): AppResult<List<SubtitleSearchResult>> = withContext(ioDispatcher) {
        runAppCatching {
            val apiKey = credentialStore.getSecretValue(EncryptedCredentialStore.KEY_OPENSUBTITLES_API)
            require(!apiKey.isNullOrBlank()) {
                "Add your free OpenSubtitles.com API key in Settings → Subtitles to search and download online subtitles."
            }

            val movieHash = videoUri?.let { computeOpenSubtitlesHash(it) }
            // Parameters MUST be in strict alphabetical order to avoid OpenSubtitles' HTTP 301 canonical redirect
            val urlBuilder = "$BASE_URL/subtitles".toHttpUrl().newBuilder()
            if (language.isNotBlank() && language != "all") {
                urlBuilder.addQueryParameter("languages", language.trim().lowercase())
            }
            if (!movieHash.isNullOrBlank()) {
                urlBuilder.addQueryParameter("moviehash", movieHash)
            }
            if (query.isNotBlank()) {
                urlBuilder.addQueryParameter("query", query.trim().lowercase())
            }
            require(query.isNotBlank() || !movieHash.isNullOrBlank()) {
                "Enter a movie or show title to search subtitles."
            }

            val request = Request.Builder()
                .url(urlBuilder.build())
                .get()
                .header("Api-Key", apiKey)
                .header("User-Agent", USER_AGENT)
                .header("Accept", "application/json")
                .build()

            okHttpClient.newCall(request).execute().use { response ->
                check(response.isSuccessful) {
                    val detail = extractErrorDetail(response.body?.string().orEmpty())
                    when (response.code) {
                        401, 403 -> {
                            val suffix = if (detail.isNotBlank()) " ($detail)" else ""
                            if (detail.contains("user-agent", ignoreCase = true)) {
                                "OpenSubtitles blocked the User-Agent (HTTP ${response.code}$suffix)."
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

            val payload = """{"file_id":${result.fileId},"sub_format":"srt"}"""
                .toRequestBody("application/json; charset=utf-8".toMediaType())

            val downloadLinkRequest = Request.Builder()
                .url("$BASE_URL/download")
                .post(payload)
                .header("Api-Key", apiKey)
                .header("User-Agent", USER_AGENT)
                .header("Accept", "application/json")
                .build()

            val directLink = okHttpClient.newCall(downloadLinkRequest).execute().use { response ->
                check(response.isSuccessful) {
                    val detail = extractErrorDetail(response.body?.string().orEmpty())
                    val suffix = if (detail.isNotBlank()) " ($detail)" else ""
                    "Failed to obtain subtitle download link (HTTP ${response.code}$suffix)."
                }
                val body = response.body?.string().orEmpty()
                json.decodeFromString(DownloadResponse.serializer(), body).link
            }

            val safeName = Formatters.sanitizeFileName(result.fileName.ifBlank { "${videoTitle}_${result.language}.srt" })
            val destFile = File(subtitlesDir, "${System.currentTimeMillis()}_$safeName")

            val fileRequest = Request.Builder()
                .url(directLink)
                .get()
                .header("User-Agent", USER_AGENT)
                .build()

            okHttpClient.newCall(fileRequest).execute().use { response ->
                check(response.isSuccessful) { "Subtitle file download failed (HTTP ${response.code})." }
                val bytes = response.body?.bytes() ?: error("Empty subtitle response")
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

    override suspend fun deleteSubtitleDownload(id: Long) = withContext(ioDispatcher) {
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
        return parsed?.message?.ifBlank { parsed.error }.orEmpty().ifBlank { parsed?.error.orEmpty() }
            .ifBlank { body.replace(Regex("\\s+"), " ").take(120) }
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
    private data class DownloadResponse(val link: String = "")

    @Serializable
    private data class ApiErrorBody(val message: String = "", val error: String = "")

    companion object {
        private const val BASE_URL = "https://api.opensubtitles.com/api/v1"
        private const val USER_AGENT = "iSmartPlayer v1.0.0"
        private const val HASH_CHUNK_SIZE = 65536
    }
}
