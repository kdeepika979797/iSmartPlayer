package com.ismartplayer.data.repository

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.hierynomus.msdtyp.AccessMask
import com.hierynomus.mssmb2.SMB2CreateDisposition
import com.hierynomus.mssmb2.SMB2ShareAccess
import com.hierynomus.smbj.SMBClient
import com.hierynomus.smbj.auth.AuthenticationContext
import com.hierynomus.smbj.share.DiskShare
import com.ismartplayer.core.common.dispatchers.IoDispatcher
import com.ismartplayer.core.common.format.Formatters
import com.ismartplayer.core.common.media.MediaFormats
import com.ismartplayer.core.common.media.StreamCredentialRegistry
import com.ismartplayer.core.common.result.AppResult
import com.ismartplayer.core.common.result.runAppCatching
import com.ismartplayer.core.database.dao.MediaDownloadDao
import com.ismartplayer.core.database.dao.StreamDao
import com.ismartplayer.core.database.entity.MediaDownloadEntity
import com.ismartplayer.core.security.EncryptedCredentialStore
import com.ismartplayer.data.mapper.toDomain
import com.ismartplayer.domain.model.DownloadStatus
import com.ismartplayer.domain.model.MediaDownloadItem
import com.ismartplayer.domain.model.MediaType
import com.ismartplayer.domain.model.PlayableItem
import com.ismartplayer.domain.model.StreamQualityOption
import com.ismartplayer.domain.repository.MediaDownloadRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.Credentials
import okhttp3.OkHttpClient
import okhttp3.Request
import org.apache.commons.net.ftp.FTP
import org.apache.commons.net.ftp.FTPClient
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.net.URI
import java.nio.ByteBuffer
import java.util.EnumSet
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.coroutineContext

private data class TransferMetrics(
    val speedBytesPerSec: Long = 0L,
    val etaSeconds: Long? = null
)

@Singleton
class MediaDownloadRepositoryImpl @Inject constructor(
    @ApplicationContext private val context: Context,
    private val downloadDao: MediaDownloadDao,
    private val streamDao: StreamDao,
    private val okHttpClient: OkHttpClient,
    private val credentialStore: EncryptedCredentialStore,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher
) : MediaDownloadRepository {

    private val scope = CoroutineScope(SupervisorJob() + ioDispatcher)
    private val activeJobs = ConcurrentHashMap<String, Job>()
    private val pausedIds = ConcurrentHashMap.newKeySet<String>()
    private val hlsKeyCache = ConcurrentHashMap<String, ByteArray>()
    private val transferMetrics = MutableStateFlow<Map<String, TransferMetrics>>(emptyMap())

    private val stagingDir: File
        get() = File(context.filesDir, "download_staging").apply { mkdirs() }

    init {
        ensureNotificationChannel()
        scope.launch {
            runCatching { downloadDao.markInterruptedDownloadsFailed() }
        }
    }

    override fun observeDownloads(): Flow<List<MediaDownloadItem>> = combine(
        downloadDao.observeDownloads(),
        transferMetrics
    ) { list, metrics ->
        list.map { entity ->
            val m = metrics[entity.id]
            entity.toDomain().copy(
                speedBytesPerSec = m?.speedBytesPerSec ?: 0L,
                etaSeconds = m?.etaSeconds
            )
        }
    }

    override suspend fun inspectStreamQualities(url: String, mimeType: String?): List<StreamQualityOption> =
        withContext(ioDispatcher) {
            runCatching {
                val rawUrl = url.trim()
                val scheme = rawUrl.substringBefore("://", "").lowercase(Locale.ROOT)
                if (scheme !in setOf("http", "https", "webdav", "webdavs")) return@runCatching emptyList()
                val normalized = normalizeWebDav(rawUrl, scheme)
                if (!MediaFormats.isHlsStreamUri(normalized, mimeType)) return@runCatching emptyList()

                val creds = resolveCredentials(rawUrl, normalized)
                val req = Request.Builder().url(normalized).get().header("User-Agent", USER_AGENT).apply {
                    if (creds != null && creds.first.isNotBlank()) {
                        header("Authorization", Credentials.basic(creds.first, creds.second))
                    }
                }.build()
                okHttpClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@runCatching emptyList()
                    val finalUrl = resp.request.url.toString()
                    val bodyText = resp.body?.string().orEmpty()
                    val parsed = HlsPlaylistParser.parse(bodyText, finalUrl)
                    if (!parsed.isMaster) return@runCatching emptyList()
                    parsed.variants.map { v ->
                        StreamQualityOption(
                            label = v.label,
                            url = v.url,
                            bandwidthBps = v.bandwidthBps,
                            resolution = v.resolution,
                            isAudioOnly = v.resolution.isBlank() && v.codecs.lowercase(Locale.ROOT).startsWith("mp4a")
                        )
                    }
                }
            }.getOrDefault(emptyList())
        }

    override suspend fun enqueueDownload(
        item: PlayableItem,
        selectedVariantUrl: String?
    ): AppResult<MediaDownloadItem> = withContext(ioDispatcher) {
        runAppCatching {
            val rawUrl = item.uri.trim()
            require(MediaFormats.isRemoteStreamUri(rawUrl)) {
                "Only remote network streams can be downloaded."
            }
            require(!MediaFormats.isRtspStreamUri(rawUrl)) {
                "Live RTSP streams cannot be downloaded directly."
            }

            val existing = downloadDao.getLatestBySourceUrl(rawUrl)
            if (existing != null && existing.status in setOf(DownloadStatus.QUEUED.name, DownloadStatus.DOWNLOADING.name)) {
                return@runAppCatching existing.toDomain()
            }

            val isAudio = item.mediaType == MediaType.AUDIO || MediaFormats.isAudioFile(rawUrl)
            val ext = inferExtension(rawUrl, item.mimeType, isAudio)
            val fileName = buildUniqueFileName(item.title, rawUrl, ext)
            val mimeType = resolveMimeType(ext, item.mimeType, isAudio)
            val id = UUID.randomUUID().toString()
            if (!selectedVariantUrl.isNullOrBlank()) {
                variantMetaFile(id).writeText(selectedVariantUrl, Charsets.UTF_8)
            }
            val entity = MediaDownloadEntity(
                id = id,
                sourceUrl = rawUrl,
                title = item.title.ifBlank { Formatters.stripExtension(fileName) },
                fileName = fileName,
                mimeType = mimeType,
                mediaType = if (isAudio) MediaType.AUDIO.name else MediaType.VIDEO.name,
                status = DownloadStatus.QUEUED.name
            )
            downloadDao.upsert(entity)
            startJob(entity, resuming = false)
            entity.toDomain()
        }
    }

    override suspend fun pauseDownload(id: String) {
        pausedIds.add(id)
        activeJobs.remove(id)?.cancel()
        withContext(ioDispatcher) {
            val entity = downloadDao.getById(id) ?: return@withContext
            if (entity.status in setOf(DownloadStatus.QUEUED.name, DownloadStatus.DOWNLOADING.name)) {
                downloadDao.updateProgress(
                    id = id,
                    status = DownloadStatus.PAUSED.name,
                    downloadedBytes = entity.downloadedBytes,
                    totalBytes = entity.totalBytes,
                    completedSegments = entity.completedSegments,
                    totalSegments = entity.totalSegments,
                    errorMessage = null
                )
            }
            clearMetrics(id)
            cancelNotification(id)
        }
    }

    override suspend fun resumeDownload(id: String): AppResult<Unit> = withContext(ioDispatcher) {
        runAppCatching {
            val entity = downloadDao.getById(id) ?: error("Download entry not found.")
            pausedIds.remove(id)
            activeJobs.remove(id)?.cancel()
            val updated = entity.copy(
                status = DownloadStatus.QUEUED.name,
                errorMessage = null,
                updatedAt = System.currentTimeMillis()
            )
            downloadDao.upsert(updated)
            startJob(updated, resuming = true)
        }
    }

    override suspend fun retryDownload(id: String): AppResult<Unit> = withContext(ioDispatcher) {
        runAppCatching {
            val entity = downloadDao.getById(id) ?: error("Download entry not found.")
            pausedIds.remove(id)
            activeJobs.remove(id)?.cancel()
            cleanupStagingFiles(id, keepVariantMeta = true)
            val reset = entity.copy(
                status = DownloadStatus.QUEUED.name,
                downloadedBytes = 0L,
                totalBytes = -1L,
                completedSegments = 0,
                totalSegments = 0,
                localUri = null,
                localFilePath = null,
                errorMessage = null,
                updatedAt = System.currentTimeMillis()
            )
            downloadDao.upsert(reset)
            startJob(reset, resuming = false)
        }
    }

    override suspend fun cancelDownload(id: String) {
        pausedIds.remove(id)
        activeJobs.remove(id)?.cancel()
        withContext(ioDispatcher) {
            cleanupStagingFiles(id, keepVariantMeta = false)
            downloadDao.updateProgress(
                id = id,
                status = DownloadStatus.CANCELLED.name,
                downloadedBytes = 0L,
                totalBytes = -1L,
                errorMessage = "Cancelled by user"
            )
            clearMetrics(id)
            cancelNotification(id)
        }
    }

    override suspend fun removeDownload(id: String, deleteFile: Boolean) {
        pausedIds.remove(id)
        activeJobs.remove(id)?.cancel()
        withContext(ioDispatcher) {
            val entity = downloadDao.getById(id)
            cleanupStagingFiles(id, keepVariantMeta = false)
            if (deleteFile && entity != null) {
                deleteStoredOutput(entity.localUri, entity.localFilePath)
            }
            downloadDao.deleteById(id)
            clearMetrics(id)
            cancelNotification(id)
        }
    }

    private fun startJob(entity: MediaDownloadEntity, resuming: Boolean) {
        val job = scope.launch {
            runDownload(entity, resuming)
        }
        activeJobs[entity.id] = job
        job.invokeOnCompletion { activeJobs.remove(entity.id) }
    }

    private suspend fun runDownload(entity: MediaDownloadEntity, resuming: Boolean) {
        val isAudio = entity.mediaType == MediaType.AUDIO.name
        val scheme = entity.sourceUrl.substringBefore("://", "").lowercase(Locale.ROOT)
        val normalizedUrl = normalizeWebDav(entity.sourceUrl, scheme)
        val partFile = partFileFor(entity.id)

        try {
            downloadDao.updateProgress(
                id = entity.id,
                status = DownloadStatus.DOWNLOADING.name,
                downloadedBytes = if (resuming) entity.downloadedBytes else 0L,
                totalBytes = if (resuming) entity.totalBytes else -1L,
                completedSegments = if (resuming) entity.completedSegments else 0,
                totalSegments = if (resuming) entity.totalSegments else 0
            )
            notifyProgress(entity.id, entity.title, if (resuming) "Resuming download…" else "Starting download…", 0, 0, indeterminate = true)

            val creds = resolveCredentials(entity.sourceUrl, normalizedUrl)
            val result = when (scheme) {
                "smb" -> downloadSmb(entity, normalizedUrl, creds, isAudio, partFile, resuming)
                "ftp", "ftps" -> downloadFtp(entity, normalizedUrl, creds, isAudio, partFile)
                else -> downloadHttpHlsOrDash(entity, normalizedUrl, creds, isAudio, partFile, resuming)
            }

            val saved = saveCompletedFile(result.sourceFile, result.fileName, result.mimeType, isAudio)
            cleanupStagingFiles(entity.id, keepVariantMeta = false)
            clearMetrics(entity.id)
            downloadDao.updateProgress(
                id = entity.id,
                status = DownloadStatus.COMPLETED.name,
                downloadedBytes = result.bytesWritten,
                totalBytes = result.bytesWritten,
                completedSegments = result.completedSegments,
                totalSegments = result.totalSegments,
                localUri = saved.first,
                localFilePath = saved.second,
                fileName = result.fileName,
                mimeType = result.mimeType,
                errorMessage = null
            )
            notifyFinished(entity.id, entity.title, "Saved ${Formatters.formatFileSize(result.bytesWritten)} for offline playback")
        } catch (_: CancellationException) {
            clearMetrics(entity.id)
            if (pausedIds.remove(entity.id)) {
                val latest = downloadDao.getById(entity.id)
                downloadDao.updateProgress(
                    id = entity.id,
                    status = DownloadStatus.PAUSED.name,
                    downloadedBytes = latest?.downloadedBytes ?: partFile.takeIf { it.exists() }?.length() ?: 0L,
                    totalBytes = latest?.totalBytes ?: -1L,
                    completedSegments = latest?.completedSegments ?: 0,
                    totalSegments = latest?.totalSegments ?: 0,
                    errorMessage = null
                )
            } else {
                cleanupStagingFiles(entity.id, keepVariantMeta = false)
                downloadDao.updateProgress(
                    id = entity.id,
                    status = DownloadStatus.CANCELLED.name,
                    downloadedBytes = 0L,
                    totalBytes = -1L,
                    errorMessage = "Cancelled by user"
                )
            }
            cancelNotification(entity.id)
        } catch (e: Exception) {
            clearMetrics(entity.id)
            val msg = e.message?.takeIf { it.isNotBlank() } ?: "Download failed"
            downloadDao.updateProgress(
                id = entity.id,
                status = DownloadStatus.FAILED.name,
                downloadedBytes = partFile.takeIf { it.exists() }?.length() ?: 0L,
                totalBytes = entity.totalBytes,
                completedSegments = entity.completedSegments,
                totalSegments = entity.totalSegments,
                errorMessage = msg
            )
            notifyFinished(entity.id, entity.title, "Failed: $msg")
        }
    }

    private suspend fun downloadHttpHlsOrDash(
        entity: MediaDownloadEntity,
        url: String,
        creds: Pair<String, String>?,
        isAudio: Boolean,
        partFile: File,
        resuming: Boolean
    ): StagedDownload {
        val chosenVariantUrl = variantMetaFile(entity.id).takeIf { it.exists() }?.readText()?.trim()?.takeIf { it.isNotBlank() }
        // Always fetch the original URL for HLS so we can match chosenVariantUrl inside the master playlist
        // AND resolve any paired #EXT-X-MEDIA:TYPE=AUDIO rendition.
        val targetUrl = url

        val existingBytes = if (resuming && partFile.exists()) partFile.length() else 0L
        val reqBuilder = Request.Builder()
            .url(targetUrl)
            .get()
            .header("User-Agent", USER_AGENT)
        if (creds != null && creds.first.isNotBlank()) {
            reqBuilder.header("Authorization", Credentials.basic(creds.first, creds.second))
        }
        val canAttemptRange = existingBytes > 0L &&
            !MediaFormats.isHlsStreamUri(targetUrl, entity.mimeType) &&
            !MediaFormats.isDashStreamUri(targetUrl, entity.mimeType)
        if (canAttemptRange) {
            reqBuilder.header("Range", "bytes=$existingBytes-")
        }

        val response = okHttpClient.newCall(reqBuilder.build()).execute()
        response.use { resp ->
            check(resp.isSuccessful) { "Server returned HTTP ${resp.code} (${resp.message})" }
            val body = resp.body ?: throw IOException("Empty response body")
            val contentType = resp.header("Content-Type")
            val mimeLower = contentType?.lowercase(Locale.ROOT).orEmpty()
            val finalUrl = resp.request.url.toString()

            // Detect MPEG-DASH VOD
            if (MediaFormats.isDashStreamUri(finalUrl, contentType)) {
                val manifestText = body.string()
                return downloadDashVod(entity, finalUrl, manifestText, creds, isAudio, partFile)
            }

            // Detect HLS VOD
            val isHlsCandidate = MediaFormats.isHlsStreamUri(targetUrl, contentType) ||
                mimeLower.startsWith("text/plain") ||
                (mimeLower.contains("application/octet-stream") && targetUrl.contains("m3u8", ignoreCase = true))
            if (isHlsCandidate) {
                val looksLikeM3u = body.source().request(32).let {
                    val peek = body.source().buffer.clone().readUtf8(minOf(32L, body.source().buffer.size))
                    peek.removePrefix("\uFEFF").trimStart().startsWith("#EXTM3U")
                }
                if (MediaFormats.isHlsStreamUri(finalUrl, contentType) || looksLikeM3u) {
                    val manifestText = body.string()
                    val startSegment = if (resuming) entity.completedSegments else 0
                    return downloadHlsVod(
                        entity = entity,
                        manifestUrl = finalUrl,
                        initialText = manifestText,
                        creds = creds,
                        isAudio = isAudio,
                        partFile = partFile,
                        startSegmentIndex = startSegment,
                        preferredVariantUrl = chosenVariantUrl,
                        resuming = resuming
                    )
                }
            }

            // Progressive HTTP file with real Range resume support
            val isPartial = resp.code == 206 && existingBytes > 0L
            val dispName = parseContentDispositionFileName(resp.header("Content-Disposition"))
            val extFromMime = MediaFormats.extensionForMimeType(contentType)
            val chosenExt = when {
                !dispName.isNullOrBlank() && Formatters.extensionOf(dispName).isNotBlank() -> Formatters.extensionOf(dispName)
                Formatters.extensionOf(targetUrl).isNotBlank() && Formatters.extensionOf(targetUrl) !in setOf("m3u8", "mpd", "php", "aspx") -> Formatters.extensionOf(targetUrl)
                extFromMime.isNotBlank() -> extFromMime
                isAudio -> "mp3"
                else -> "mp4"
            }
            val finalFileName = dispName?.let { Formatters.sanitizeFileName(it) }
                ?: if (resuming && entity.fileName.isNotBlank()) entity.fileName else buildUniqueFileName(entity.title, targetUrl, chosenExt)
            val finalMime = resolveMimeType(chosenExt, contentType, isAudio)

            val contentRangeTotal = parseContentRangeTotal(resp.header("Content-Range"))
            val totalBytes = when {
                contentRangeTotal != null -> contentRangeTotal
                isPartial && body.contentLength() > 0L -> existingBytes + body.contentLength()
                body.contentLength() > 0L -> body.contentLength()
                else -> -1L
            }

            var written = if (isPartial) existingBytes else 0L
            var sampleBytes = written
            var sampleTimeMs = System.currentTimeMillis()
            var lastNotifyMs = 0L

            FileOutputStream(partFile, isPartial).use { out ->
                body.byteStream().use { input ->
                    val buffer = ByteArray(BUFFER_SIZE)
                    while (true) {
                        coroutineContext.ensureActive()
                        val read = input.read(buffer)
                        if (read == -1) break
                        out.write(buffer, 0, read)
                        written += read
                        val now = System.currentTimeMillis()
                        if (now - lastNotifyMs >= PROGRESS_INTERVAL_MS) {
                            val dt = (now - sampleTimeMs).coerceAtLeast(1L)
                            val speed = ((written - sampleBytes) * 1000L) / dt
                            sampleBytes = written
                            sampleTimeMs = now
                            lastNotifyMs = now
                            updateProgressAndNotify(entity, written, totalBytes, 0, 0, finalFileName, finalMime, speed)
                        }
                    }
                    out.flush()
                }
            }
            if (!isAudio && chosenExt.equals("mp4", ignoreCase = true)) {
                SegmentToMp4Remuxer.repairIfTruncatedDuration(partFile, stagingDir)
            }
            return StagedDownload(partFile, partFile.length(), 0, 0, finalFileName, finalMime)
        }
    }

    private suspend fun downloadHlsVod(
        entity: MediaDownloadEntity,
        manifestUrl: String,
        initialText: String,
        creds: Pair<String, String>?,
        isAudio: Boolean,
        partFile: File,
        startSegmentIndex: Int,
        preferredVariantUrl: String?,
        resuming: Boolean
    ): StagedDownload {
        var mediaUrl = manifestUrl
        var parsed = HlsPlaylistParser.parse(initialText, mediaUrl)
        var selectedAudioUrl: String? = null
        var fallbackAudioUrl: String? = null

        if (parsed.isMaster) {
            if (isAudio) {
                val audioChoice = preferredVariantUrl?.takeIf { pref ->
                    parsed.audioRenditions.any { it.url == pref }
                } ?: parsed.defaultAudioUrl
                    ?: parsed.variants.firstOrNull { it.isAudioOnly }?.url
                    ?: parsed.bestVariantUrl
                    ?: throw IOException("No playable audio variants found in HLS playlist.")
                mediaUrl = audioChoice
                val variantText = fetchText(audioChoice, creds)
                parsed = HlsPlaylistParser.parse(variantText, audioChoice)
            } else {
                val variant = preferredVariantUrl?.let { pref ->
                    parsed.variants.firstOrNull { it.url == pref }
                        ?: parsed.variants.firstOrNull { it.url.substringBefore('?') == pref.substringBefore('?') }
                } ?: parsed.bestVideoVariant()
                    ?: throw IOException("No playable stream variants found in HLS playlist.")
                mediaUrl = variant.url
                selectedAudioUrl = variant.audioUrl
                fallbackAudioUrl = parsed.defaultAudioUrl
                val variantText = fetchText(variant.url, creds)
                parsed = HlsPlaylistParser.parse(variantText, variant.url)
            }
        } else if (!preferredVariantUrl.isNullOrBlank() && preferredVariantUrl != mediaUrl) {
            mediaUrl = preferredVariantUrl
            val variantText = fetchText(preferredVariantUrl, creds)
            parsed = HlsPlaylistParser.parse(variantText, preferredVariantUrl)
        }

        if (parsed.isDrmProtected) {
            throw IOException("DRM-protected HLS streams cannot be downloaded.")
        }
        if (parsed.isLive) {
            throw IOException("Live HLS streams cannot be downloaded because they have no end.")
        }
        if (parsed.segments.isEmpty()) {
            throw IOException("HLS playlist contains no downloadable media segments.")
        }

        suspend fun resolveAudioPlaylist(audioUrl: String): Pair<String, HlsMediaPlaylist> {
            var currentUrl = audioUrl
            var audioParsed = HlsPlaylistParser.parse(fetchText(currentUrl, creds), currentUrl)
            if (audioParsed.isMaster) {
                val nested = audioParsed.defaultAudioUrl
                    ?: audioParsed.variants.firstOrNull { it.isAudioOnly }?.url
                    ?: audioParsed.bestVariantUrl
                    ?: throw IOException("No playable audio playlist found.")
                currentUrl = nested
                audioParsed = HlsPlaylistParser.parse(fetchText(currentUrl, creds), currentUrl)
            }
            if (audioParsed.isDrmProtected) {
                throw IOException("DRM-protected HLS audio stream cannot be downloaded.")
            }
            if (audioParsed.isLive) {
                throw IOException("Live HLS audio streams cannot be downloaded.")
            }
            if (audioParsed.segments.isEmpty()) {
                throw IOException("HLS audio playlist contains no downloadable segments.")
            }
            return currentUrl to audioParsed
        }

        val initialAudioPlan = if (!isAudio && selectedAudioUrl != null) {
            resolveAudioPlaylist(selectedAudioUrl)
        } else null

        val isFmp4 = parsed.initSegmentUrl != null
        val rawExt = if (isFmp4) (if (isAudio) "m4a" else "mp4") else "ts"
        val mp4Ext = if (isAudio) "m4a" else "mp4"
        val mp4Mime = if (isAudio) "audio/mp4" else "video/mp4"
        val rawMime = if (isFmp4) mp4Mime else "video/mp2t"
        val baseTitle = if ((resuming || startSegmentIndex > 0) && entity.fileName.isNotBlank()) {
            Formatters.stripExtension(entity.fileName)
        } else {
            Formatters.stripExtension(buildUniqueFileName(entity.title, mediaUrl, mp4Ext))
        }
        val mp4FileName = "$baseTitle.$mp4Ext"
        val rawFileName = "$baseTitle.$rawExt"

        val segDir = hlsSegmentsDirFor(entity.id).apply { mkdirs() }
        val videoSegmentCount = parsed.segments.size
        var totalSegments = videoSegmentCount + (initialAudioPlan?.second?.segments?.size ?: 0)
        var doneSegments = 0
        var written = 0L
        var sampleBytes = 0L
        var sampleTimeMs = System.currentTimeMillis()
        var lastNotifyMs = 0L

        suspend fun downloadSegmentList(
            playlist: HlsMediaPlaylist,
            initName: String,
            segPrefix: String
        ): Pair<File?, List<File>> {
            val initFile = playlist.initSegmentUrl?.let { initUrl ->
                val f = File(segDir, initName)
                if (!resuming || !f.exists() || f.length() == 0L) {
                    coroutineContext.ensureActive()
                    val initBytes = fetchBytes(initUrl, creds)
                    f.writeBytes(initBytes)
                }
                written += f.length()
                f
            }
            val files = ArrayList<File>(playlist.segments.size)
            for (idx in playlist.segments.indices) {
                val segFile = File(segDir, String.format(Locale.US, "%s_%05d.seg", segPrefix, idx))
                files.add(segFile)
                if (resuming && segFile.exists() && segFile.length() > 0L) {
                    written += segFile.length()
                    doneSegments++
                    continue
                }
                coroutineContext.ensureActive()
                val seg = playlist.segments[idx]
                val raw = fetchBytes(seg.url, creds)
                val payload = if (seg.keyUrl != null) {
                    val key = hlsKeyCache.getOrPut(seg.keyUrl) { fetchBytes(seg.keyUrl, creds) }
                    decryptAes128(raw, key, HlsPlaylistParser.buildIvBytes(seg.keyIvHex, seg.sequenceNumber))
                } else {
                    raw
                }
                segFile.writeBytes(payload)
                written += payload.size
                doneSegments++

                val now = System.currentTimeMillis()
                if (now - lastNotifyMs >= PROGRESS_INTERVAL_MS || doneSegments == totalSegments) {
                    val dt = (now - sampleTimeMs).coerceAtLeast(1L)
                    val speed = ((written - sampleBytes) * 1000L) / dt
                    sampleBytes = written
                    sampleTimeMs = now
                    lastNotifyMs = now
                    updateProgressAndNotify(entity, written, -1L, doneSegments, totalSegments, mp4FileName, mp4Mime, speed)
                }
            }
            return initFile to files
        }

        val (initFile, segmentFiles) = downloadSegmentList(parsed, "init.seg", "seg")

        // Handle quirky master manifests that omit AUDIO="..." on #EXT-X-STREAM-INF but provide a separate audio rendition.
        val resolvedAudioPlan = initialAudioPlan ?: if (
            !isAudio &&
            fallbackAudioUrl != null &&
            !SegmentToMp4Remuxer.hasAudioTrack(initFile, segmentFiles, segDir)
        ) {
            resolveAudioPlaylist(fallbackAudioUrl).also { (_, audioPl) ->
                totalSegments += audioPl.segments.size
            }
        } else null

        if (resolvedAudioPlan != null) {
            val (_, audioPlaylist) = resolvedAudioPlan
            val (audioInitFile, audioSegmentFiles) = downloadSegmentList(audioPlaylist, "a_init.seg", "a_seg")
            notifyProgress(entity.id, entity.title, "Muxing video & audio tracks…", totalSegments, totalSegments, indeterminate = true)
            SegmentToMp4Remuxer.muxSeparateTrackSegments(
                videoInit = initFile,
                videoSegs = segmentFiles,
                audioInit = audioInitFile,
                audioSegs = audioSegmentFiles,
                outputMp4 = partFile,
                scratchDir = segDir
            )
            return StagedDownload(partFile, partFile.length(), totalSegments, totalSegments, mp4FileName, mp4Mime)
        }

        // Remux single interleaved stream into standard indexed MP4 with monotonic timestamps.
        notifyProgress(entity.id, entity.title, "Finalizing MP4 container & seek index…", totalSegments, totalSegments, indeterminate = true)
        val remuxedOk = runCatching {
            SegmentToMp4Remuxer.remuxSegmentsToMp4(
                initFile = initFile,
                segmentFiles = segmentFiles,
                outputMp4 = partFile,
                scratchDir = segDir
            )
        }.isSuccess

        if (remuxedOk && partFile.exists() && partFile.length() > 0L) {
            return StagedDownload(partFile, partFile.length(), totalSegments, totalSegments, mp4FileName, mp4Mime)
        }

        // Fallback if device MediaMuxer does not support a track codec (e.g. AC-3/DTS/MP2): concatenate raw segments
        // so both video and audio remain preserved for NextLib FFmpeg playback.
        var concatBytes = 0L
        FileOutputStream(partFile, false).use { out ->
            initFile?.takeIf { it.exists() }?.inputStream()?.use {
                concatBytes += it.copyTo(out, BUFFER_SIZE)
            }
            for (segFile in segmentFiles) {
                if (segFile.exists()) {
                    segFile.inputStream().use {
                        concatBytes += it.copyTo(out, BUFFER_SIZE)
                    }
                }
            }
            out.flush()
        }
        return StagedDownload(partFile, concatBytes, totalSegments, totalSegments, rawFileName, rawMime)
    }

    private suspend fun downloadDashVod(
        entity: MediaDownloadEntity,
        manifestUrl: String,
        xmlText: String,
        creds: Pair<String, String>?,
        isAudio: Boolean,
        partFile: File
    ): StagedDownload {
        val plan = DashManifestParser.parse(xmlText, manifestUrl)
        if (plan.isLive) throw IOException("Live MPEG-DASH streams cannot be downloaded.")
        if (plan.isDrmProtected) throw IOException("DRM-protected MPEG-DASH streams cannot be downloaded.")

        val primary: DashTrackPlan = (if (isAudio) plan.audioTrack ?: plan.videoTrack else plan.videoTrack ?: plan.audioTrack)
            ?: throw IOException("No downloadable video or audio representations found in DASH manifest.")
        val secondaryAudio = if (!isAudio && plan.videoTrack != null) plan.audioTrack else null

        val totalSteps = primary.mediaUrls.size + (secondaryAudio?.mediaUrls?.size ?: 0)
        var doneSteps = 0
        var written = 0L
        var sampleBytes = 0L
        var sampleTimeMs = System.currentTimeMillis()
        var lastNotifyMs = 0L

        val ext = if (isAudio || primary.mimeType.startsWith("audio/")) "m4a" else "mp4"
        val finalFileName = buildUniqueFileName(entity.title, manifestUrl, ext)
        val finalMime = if (ext == "m4a") "audio/mp4" else "video/mp4"

        val segDir = hlsSegmentsDirFor(entity.id).apply { mkdirs() }

        suspend fun downloadTrackSegments(track: DashTrackPlan, prefix: String): Pair<File?, List<File>> {
            val initFile = track.initUrl?.let { init ->
                coroutineContext.ensureActive()
                val f = File(segDir, "${prefix}_init.seg")
                val initBytes = fetchBytes(init, creds)
                f.writeBytes(initBytes)
                written += initBytes.size
                f
            }
            val segFiles = ArrayList<File>(track.mediaUrls.size)
            track.mediaUrls.forEachIndexed { idx, segUrl ->
                coroutineContext.ensureActive()
                val f = File(segDir, String.format(Locale.US, "%s_%05d.seg", prefix, idx))
                val bytes = fetchBytes(segUrl, creds)
                f.writeBytes(bytes)
                segFiles.add(f)
                written += bytes.size
                doneSteps++
                val now = System.currentTimeMillis()
                if (now - lastNotifyMs >= PROGRESS_INTERVAL_MS || doneSteps == totalSteps) {
                    val dt = (now - sampleTimeMs).coerceAtLeast(1L)
                    val speed = ((written - sampleBytes) * 1000L) / dt
                    sampleBytes = written
                    sampleTimeMs = now
                    lastNotifyMs = now
                    updateProgressAndNotify(entity, written, -1L, doneSteps, totalSteps, finalFileName, finalMime, speed)
                }
            }
            return initFile to segFiles
        }

        val (vInit, vSegs) = downloadTrackSegments(primary, "v")

        if (secondaryAudio != null) {
            val (aInit, aSegs) = downloadTrackSegments(secondaryAudio, "a")
            notifyProgress(entity.id, entity.title, "Muxing video & audio tracks…", totalSteps, totalSteps, indeterminate = true)
            SegmentToMp4Remuxer.muxSeparateTrackSegments(vInit, vSegs, aInit, aSegs, partFile, segDir)
            return StagedDownload(partFile, partFile.length(), totalSteps, totalSteps, finalFileName, finalMime)
        }

        notifyProgress(entity.id, entity.title, "Finalizing MP4 container & seek index…", totalSteps, totalSteps, indeterminate = true)
        val remuxedOk = runCatching {
            SegmentToMp4Remuxer.remuxSegmentsToMp4(vInit, vSegs, partFile, segDir)
        }.isSuccess
        if (remuxedOk && partFile.exists() && partFile.length() > 0L) {
            return StagedDownload(partFile, partFile.length(), totalSteps, totalSteps, finalFileName, finalMime)
        }

        // Raw fallback for unsupported single-track codecs
        var concatBytes = 0L
        FileOutputStream(partFile, false).use { out ->
            vInit?.takeIf { it.exists() }?.inputStream()?.use { concatBytes += it.copyTo(out, BUFFER_SIZE) }
            for (seg in vSegs) {
                if (seg.exists()) seg.inputStream().use { concatBytes += it.copyTo(out, BUFFER_SIZE) }
            }
            out.flush()
        }
        return StagedDownload(partFile, concatBytes, totalSteps, totalSteps, finalFileName, finalMime)
    }

    private suspend fun downloadSmb(
        entity: MediaDownloadEntity,
        smbUrl: String,
        creds: Pair<String, String>?,
        isAudio: Boolean,
        partFile: File,
        resuming: Boolean
    ): StagedDownload {
        val uri = URI(smbUrl)
        val host = uri.host ?: throw IOException("SMB host missing")
        val port = if (uri.port > 0) uri.port else 445
        val pathTrimmed = uri.path.orEmpty().trim('/')
        val shareName = pathTrimmed.substringBefore('/')
        val remotePath = pathTrimmed.substringAfter('/', "").replace('/', '\\')
        if (shareName.isBlank() || remotePath.isBlank()) {
            throw IOException("Invalid SMB path: $smbUrl")
        }
        val ext = inferExtension(smbUrl, entity.mimeType, isAudio)
        val finalFileName = if (resuming && entity.fileName.isNotBlank()) entity.fileName else buildUniqueFileName(entity.title, smbUrl, ext)
        val finalMime = resolveMimeType(ext, entity.mimeType, isAudio)
        val startOffset = if (resuming && partFile.exists()) partFile.length() else 0L

        SMBClient().use { client ->
            client.connect(host, port).use { conn ->
                val auth = if (creds == null || creds.first.isBlank()) {
                    AuthenticationContext.guest()
                } else {
                    AuthenticationContext(creds.first, creds.second.toCharArray(), "")
                }
                conn.authenticate(auth).use { session ->
                    (session.connectShare(shareName) as DiskShare).use { share ->
                        share.openFile(
                            remotePath,
                            EnumSet.of(AccessMask.GENERIC_READ),
                            null,
                            SMB2ShareAccess.ALL,
                            SMB2CreateDisposition.FILE_OPEN,
                            null
                        ).use { file ->
                            val totalBytes = file.fileInformation.standardInformation.endOfFile
                            var offset = startOffset.coerceIn(0L, totalBytes.coerceAtLeast(0L))
                            var sampleBytes = offset
                            var sampleTimeMs = System.currentTimeMillis()
                            var lastNotifyMs = 0L
                            FileOutputStream(partFile, offset > 0L).use { out ->
                                val buffer = ByteArray(BUFFER_SIZE)
                                while (offset < totalBytes || totalBytes <= 0L) {
                                    coroutineContext.ensureActive()
                                    val read = file.read(buffer, offset, 0, buffer.size)
                                    if (read <= 0) break
                                    out.write(buffer, 0, read)
                                    offset += read
                                    val now = System.currentTimeMillis()
                                    if (now - lastNotifyMs >= PROGRESS_INTERVAL_MS) {
                                        val dt = (now - sampleTimeMs).coerceAtLeast(1L)
                                        val speed = ((offset - sampleBytes) * 1000L) / dt
                                        sampleBytes = offset
                                        sampleTimeMs = now
                                        lastNotifyMs = now
                                        updateProgressAndNotify(entity, offset, totalBytes, 0, 0, finalFileName, finalMime, speed)
                                    }
                                }
                                out.flush()
                            }
                            return StagedDownload(partFile, offset, 0, 0, finalFileName, finalMime)
                        }
                    }
                }
            }
        }
    }

    private suspend fun downloadFtp(
        entity: MediaDownloadEntity,
        ftpUrl: String,
        creds: Pair<String, String>?,
        isAudio: Boolean,
        partFile: File
    ): StagedDownload {
        val uri = URI(ftpUrl)
        val host = uri.host ?: throw IOException("FTP host missing")
        val port = if (uri.port > 0) uri.port else 21
        val path = uri.path.orEmpty()
        val user = creds?.first?.takeIf { it.isNotBlank() } ?: "anonymous"
        val pass = if (creds == null || creds.first.isBlank()) "anonymous@local" else creds.second
        val ext = inferExtension(ftpUrl, entity.mimeType, isAudio)
        val finalFileName = buildUniqueFileName(entity.title, ftpUrl, ext)
        val finalMime = resolveMimeType(ext, entity.mimeType, isAudio)

        val ftp = FTPClient()
        try {
            ftp.connectTimeout = 10_000
            ftp.defaultTimeout = 30_000
            ftp.connect(host, port)
            if (!ftp.login(user, pass)) throw IOException("FTP login failed for $user")
            ftp.enterLocalPassiveMode()
            ftp.setFileType(FTP.BINARY_FILE_TYPE)
            val totalBytes = runCatching { ftp.mlistFile(path)?.size ?: -1L }.getOrDefault(-1L)
            val input = ftp.retrieveFileStream(path)
                ?: throw IOException("Unable to retrieve FTP file: $path")
            var written = 0L
            var sampleBytes = 0L
            var sampleTimeMs = System.currentTimeMillis()
            var lastNotifyMs = 0L
            FileOutputStream(partFile, false).use { out ->
                input.use { stream ->
                    val buffer = ByteArray(BUFFER_SIZE)
                    while (true) {
                        coroutineContext.ensureActive()
                        val read = stream.read(buffer)
                        if (read == -1) break
                        out.write(buffer, 0, read)
                        written += read
                        val now = System.currentTimeMillis()
                        if (now - lastNotifyMs >= PROGRESS_INTERVAL_MS) {
                            val dt = (now - sampleTimeMs).coerceAtLeast(1L)
                            val speed = ((written - sampleBytes) * 1000L) / dt
                            sampleBytes = written
                            sampleTimeMs = now
                            lastNotifyMs = now
                            updateProgressAndNotify(entity, written, totalBytes, 0, 0, finalFileName, finalMime, speed)
                        }
                    }
                    out.flush()
                }
            }
            if (!ftp.completePendingCommand()) {
                throw IOException("FTP transfer did not complete cleanly.")
            }
            return StagedDownload(partFile, written, 0, 0, finalFileName, finalMime)
        } finally {
            runCatching {
                if (ftp.isConnected) {
                    ftp.logout()
                    ftp.disconnect()
                }
            }
        }
    }

    private fun saveCompletedFile(source: File, fileName: String, mimeType: String, isAudio: Boolean): Pair<String, String?> {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val collection = if (isAudio) {
                MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            } else {
                MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            }
            val relativePath = if (isAudio) {
                "${Environment.DIRECTORY_MUSIC}/iSmartPlayer"
            } else {
                "${Environment.DIRECTORY_MOVIES}/iSmartPlayer"
            }
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
                put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
                put(MediaStore.MediaColumns.RELATIVE_PATH, relativePath)
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val uri = context.contentResolver.insert(collection, values)
                ?: throw IOException("Unable to create MediaStore entry for $fileName")
            try {
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    FileInputStream(source).use { input ->
                        input.copyTo(out, BUFFER_SIZE)
                    }
                } ?: throw IOException("Unable to open output stream for $fileName")
                val done = ContentValues().apply {
                    put(MediaStore.MediaColumns.IS_PENDING, 0)
                }
                context.contentResolver.update(uri, done, null, null)
                return uri.toString() to null
            } catch (e: Exception) {
                runCatching { context.contentResolver.delete(uri, null, null) }
                throw e
            }
        } else {
            val dirType = if (isAudio) Environment.DIRECTORY_MUSIC else Environment.DIRECTORY_MOVIES
            val dir = File(context.getExternalFilesDir(dirType) ?: context.filesDir, "iSmartPlayer").apply { mkdirs() }
            val dest = File(dir, fileName)
            if (dest.exists()) dest.delete()
            if (!source.renameTo(dest)) {
                source.copyTo(dest, overwrite = true)
            }
            return Uri.fromFile(dest).toString() to dest.absolutePath
        }
    }

    private fun fetchText(url: String, creds: Pair<String, String>?): String {
        val req = Request.Builder().url(url).get().header("User-Agent", USER_AGENT).apply {
            if (creds != null && creds.first.isNotBlank()) {
                header("Authorization", Credentials.basic(creds.first, creds.second))
            }
        }.build()
        return okHttpClient.newCall(req).execute().use { resp ->
            check(resp.isSuccessful) { "HTTP ${resp.code} fetching manifest" }
            resp.body?.string().orEmpty()
        }
    }

    private fun fetchBytes(url: String, creds: Pair<String, String>?): ByteArray {
        val req = Request.Builder().url(url).get().header("User-Agent", USER_AGENT).apply {
            if (creds != null && creds.first.isNotBlank()) {
                header("Authorization", Credentials.basic(creds.first, creds.second))
            }
        }.build()
        return okHttpClient.newCall(req).execute().use { resp ->
            check(resp.isSuccessful) { "HTTP ${resp.code} downloading media segment" }
            resp.body?.bytes() ?: throw IOException("Empty media segment response")
        }
    }

    private fun decryptAes128(data: ByteArray, key: ByteArray, iv: ByteArray): ByteArray {
        val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), IvParameterSpec(iv))
        return cipher.doFinal(data)
    }

    private suspend fun resolveCredentials(rawUrl: String, normalizedUrl: String): Pair<String, String>? {
        StreamCredentialRegistry.resolve(rawUrl)?.let { return it }
        StreamCredentialRegistry.resolve(normalizedUrl)?.let { return it }
        val saved = streamDao.getByUrl(rawUrl) ?: streamDao.getByUrl(normalizedUrl)
        return saved?.credentialKey?.let { credentialStore.getCredential(it) }
    }

    private fun normalizeWebDav(rawUrl: String, scheme: String): String = when (scheme) {
        "webdav" -> "http" + rawUrl.removePrefix("webdav")
        "webdavs" -> "https" + rawUrl.removePrefix("webdavs")
        else -> rawUrl
    }

    private fun partFileFor(id: String) = File(stagingDir, "$id.part")
    private fun audioPartFileFor(id: String) = File(stagingDir, "$id.audio.part")
    private fun variantMetaFile(id: String) = File(stagingDir, "$id.variant")
    private fun hlsSegmentsDirFor(id: String) = File(stagingDir, "${id}_segs")

    private fun cleanupStagingFiles(id: String, keepVariantMeta: Boolean) {
        runCatching { partFileFor(id).delete() }
        runCatching { File(stagingDir, "$id.video.part").delete() }
        runCatching { audioPartFileFor(id).delete() }
        runCatching { hlsSegmentsDirFor(id).deleteRecursively() }
        if (!keepVariantMeta) runCatching { variantMetaFile(id).delete() }
    }

    private fun clearMetrics(id: String) {
        transferMetrics.value = transferMetrics.value - id
    }

    private fun deleteStoredOutput(localUri: String?, localFilePath: String?) {
        if (!localFilePath.isNullOrBlank()) {
            runCatching { File(localFilePath).delete() }
        }
        if (!localUri.isNullOrBlank()) {
            runCatching {
                val uri = Uri.parse(localUri)
                if (uri.scheme == "content") {
                    context.contentResolver.delete(uri, null, null)
                } else if (uri.scheme == "file" && uri.path != null) {
                    File(uri.path!!).delete()
                }
            }
        }
    }

    private suspend fun updateProgressAndNotify(
        entity: MediaDownloadEntity,
        downloadedBytes: Long,
        totalBytes: Long,
        completedSegments: Int,
        totalSegments: Int,
        fileName: String,
        mimeType: String,
        speedBytesPerSec: Long
    ) {
        val safeSpeed = speedBytesPerSec.coerceAtLeast(0L)
        val etaSec = when {
            safeSpeed > 0L && totalBytes > downloadedBytes -> (totalBytes - downloadedBytes) / safeSpeed
            safeSpeed > 0L && totalSegments > completedSegments && completedSegments > 0 -> {
                val avgSeg = downloadedBytes / completedSegments
                val remBytes = (totalSegments - completedSegments) * avgSeg
                remBytes / safeSpeed
            }
            else -> null
        }
        transferMetrics.value = transferMetrics.value + (entity.id to TransferMetrics(safeSpeed, etaSec))

        downloadDao.updateProgress(
            id = entity.id,
            status = DownloadStatus.DOWNLOADING.name,
            downloadedBytes = downloadedBytes,
            totalBytes = totalBytes,
            completedSegments = completedSegments,
            totalSegments = totalSegments,
            fileName = fileName,
            mimeType = mimeType
        )
        val speedLabel = if (safeSpeed > 0L) " • ${Formatters.formatFileSize(safeSpeed)}/s" else ""
        val etaLabel = etaSec?.let { " • ${Formatters.formatDuration(it * 1000L)} left" }.orEmpty()
        val text = when {
            totalSegments > 0 -> "Segment $completedSegments/$totalSegments • ${Formatters.formatFileSize(downloadedBytes)}$speedLabel$etaLabel"
            totalBytes > 0L -> "${Formatters.formatFileSize(downloadedBytes)} / ${Formatters.formatFileSize(totalBytes)}$speedLabel$etaLabel"
            else -> "${Formatters.formatFileSize(downloadedBytes)}$speedLabel"
        }
        val (progress, max, indeterminate) = when {
            totalSegments > 0 -> Triple(completedSegments, totalSegments, false)
            totalBytes > 0L -> Triple(((downloadedBytes * 100L) / totalBytes).toInt().coerceIn(0, 100), 100, false)
            else -> Triple(0, 0, true)
        }
        notifyProgress(entity.id, entity.title, text, progress, max, indeterminate)
    }

    private fun parseContentRangeTotal(header: String?): Long? {
        if (header.isNullOrBlank()) return null
        val totalPart = header.substringAfter('/', "").trim()
        return if (totalPart == "*") null else totalPart.toLongOrNull()
    }

    private fun inferExtension(url: String, mimeType: String?, isAudio: Boolean): String {
        val extFromUrl = Formatters.extensionOf(url)
        if (extFromUrl == "m3u8") return "ts"
        if (extFromUrl == "mpd") return if (isAudio) "m4a" else "mp4"
        if (extFromUrl.isNotBlank() && extFromUrl in (MediaFormats.VIDEO_EXTENSIONS + MediaFormats.AUDIO_EXTENSIONS)) {
            return extFromUrl
        }
        val extFromMime = MediaFormats.extensionForMimeType(mimeType)
        if (extFromMime.isNotBlank()) return extFromMime
        return if (isAudio) "mp3" else "mp4"
    }

    private fun resolveMimeType(ext: String, fallbackMime: String?, isAudio: Boolean): String {
        val cleanFallback = fallbackMime?.substringBefore(';')?.trim()
        if (!cleanFallback.isNullOrBlank() && (cleanFallback.startsWith("video/") || cleanFallback.startsWith("audio/"))) {
            return cleanFallback
        }
        return if (isAudio) MediaFormats.audioMimeType("file.$ext") else MediaFormats.videoMimeType("file.$ext")
    }

    private fun buildUniqueFileName(title: String, url: String, ext: String): String {
        val rawBase = title.ifBlank {
            url.substringBefore('?').substringBefore('#').substringAfterLast('/').ifBlank { "stream_video" }
        }
        val stripped = Formatters.stripExtension(Formatters.sanitizeFileName(rawBase)).take(80)
        val suffix = (System.currentTimeMillis() % 100_000L).toString()
        return "${stripped}_$suffix.$ext"
    }

    private fun parseContentDispositionFileName(header: String?): String? {
        if (header.isNullOrBlank()) return null
        val utf8Match = Regex("""filename\*=UTF-8''([^;\r\n]+)""", RegexOption.IGNORE_CASE).find(header)
        if (utf8Match != null) {
            return runCatching { java.net.URLDecoder.decode(utf8Match.groupValues[1], "UTF-8") }.getOrNull()
        }
        val basicMatch = Regex("""filename="?([^";\r\n]+)"?""", RegexOption.IGNORE_CASE).find(header)
        return basicMatch?.groupValues?.getOrNull(1)?.trim()
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Stream Downloads",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Shows progress for offline video and audio downloads."
                setShowBadge(false)
            }
            manager.createNotificationChannel(channel)
        }
    }

    private fun canPostNotifications(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    private fun notifyProgress(
        id: String,
        title: String,
        text: String,
        progress: Int,
        max: Int,
        indeterminate: Boolean
    ) {
        if (!canPostNotifications()) return
        val notif = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(title)
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setProgress(max, progress, indeterminate)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
        runCatching { NotificationManagerCompat.from(context).notify(id.hashCode(), notif) }
    }

    private fun notifyFinished(id: String, title: String, text: String) {
        if (!canPostNotifications()) return
        val notif = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle(title)
            .setContentText(text)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
        runCatching { NotificationManagerCompat.from(context).notify(id.hashCode(), notif) }
    }

    private fun cancelNotification(id: String) {
        runCatching { NotificationManagerCompat.from(context).cancel(id.hashCode()) }
    }

    private data class StagedDownload(
        val sourceFile: File,
        val bytesWritten: Long,
        val completedSegments: Int,
        val totalSegments: Int,
        val fileName: String,
        val mimeType: String
    )

    companion object {
        private const val CHANNEL_ID = "ismartplayer_downloads"
        private const val USER_AGENT = "iSmartPlayer/1.0 (Android)"
        private const val BUFFER_SIZE = 32 * 1024
        private const val PROGRESS_INTERVAL_MS = 500L
    }
}
