package com.ismartplayer.data.repository

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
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
import com.ismartplayer.domain.repository.MediaDownloadRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.Credentials
import okhttp3.OkHttpClient
import okhttp3.Request
import org.apache.commons.net.ftp.FTP
import org.apache.commons.net.ftp.FTPClient
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.OutputStream
import java.net.URI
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
    private val hlsKeyCache = ConcurrentHashMap<String, ByteArray>()

    init {
        ensureNotificationChannel()
        scope.launch {
            runCatching { downloadDao.markInterruptedDownloadsFailed() }
        }
    }

    override fun observeDownloads(): Flow<List<MediaDownloadItem>> =
        downloadDao.observeDownloads().map { list -> list.map { it.toDomain() } }

    override suspend fun enqueueDownload(item: PlayableItem): AppResult<MediaDownloadItem> = withContext(ioDispatcher) {
        runAppCatching {
            val rawUrl = item.uri.trim()
            require(MediaFormats.isRemoteStreamUri(rawUrl)) {
                "Only remote network streams can be downloaded."
            }
            require(!MediaFormats.isRtspStreamUri(rawUrl)) {
                "Live RTSP streams cannot be downloaded directly."
            }
            require(!MediaFormats.isDashStreamUri(rawUrl, item.mimeType)) {
                "MPEG-DASH (.mpd) downloading is not yet supported. Direct HTTP/HTTPS, HLS VOD (.m3u8), SMB, and FTP streams can be downloaded."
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
            startJob(entity)
            entity.toDomain()
        }
    }

    override suspend fun retryDownload(id: String): AppResult<Unit> = withContext(ioDispatcher) {
        runAppCatching {
            val entity = downloadDao.getById(id) ?: error("Download entry not found.")
            activeJobs.remove(id)?.cancel()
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
            startJob(reset)
        }
    }

    override suspend fun cancelDownload(id: String) {
        activeJobs.remove(id)?.cancel()
        withContext(ioDispatcher) {
            downloadDao.updateProgress(
                id = id,
                status = DownloadStatus.CANCELLED.name,
                downloadedBytes = 0L,
                totalBytes = -1L,
                errorMessage = "Cancelled by user"
            )
            cancelNotification(id)
        }
    }

    override suspend fun removeDownload(id: String, deleteFile: Boolean) {
        activeJobs.remove(id)?.cancel()
        withContext(ioDispatcher) {
            val entity = downloadDao.getById(id)
            if (deleteFile && entity != null) {
                deleteStoredOutput(entity.localUri, entity.localFilePath)
            }
            downloadDao.deleteById(id)
            cancelNotification(id)
        }
    }

    private fun startJob(entity: MediaDownloadEntity) {
        val job = scope.launch {
            runDownload(entity)
        }
        activeJobs[entity.id] = job
        job.invokeOnCompletion { activeJobs.remove(entity.id) }
    }

    private suspend fun runDownload(entity: MediaDownloadEntity) {
        val isAudio = entity.mediaType == MediaType.AUDIO.name
        val scheme = entity.sourceUrl.substringBefore("://", "").lowercase(Locale.ROOT)
        val normalizedUrl = when (scheme) {
            "webdav" -> "http" + entity.sourceUrl.removePrefix("webdav")
            "webdavs" -> "https" + entity.sourceUrl.removePrefix("webdavs")
            else -> entity.sourceUrl
        }
        var target: OutputTarget? = null
        try {
            downloadDao.updateProgress(
                id = entity.id,
                status = DownloadStatus.DOWNLOADING.name,
                downloadedBytes = 0L,
                totalBytes = -1L
            )
            notifyProgress(entity.id, entity.title, "Starting download…", 0, 0, indeterminate = true)

            val creds = resolveCredentials(entity.sourceUrl, normalizedUrl)
            val result = when (scheme) {
                "smb" -> downloadSmb(entity, normalizedUrl, creds, isAudio) { t -> target = t }
                "ftp", "ftps" -> downloadFtp(entity, normalizedUrl, creds, isAudio) { t -> target = t }
                else -> downloadHttpOrHls(entity, normalizedUrl, creds, isAudio) { t -> target = t }
            }

            result.finalize()
            downloadDao.updateProgress(
                id = entity.id,
                status = DownloadStatus.COMPLETED.name,
                downloadedBytes = result.bytesWritten,
                totalBytes = result.bytesWritten,
                completedSegments = result.completedSegments,
                totalSegments = result.totalSegments,
                localUri = result.localUri,
                localFilePath = result.localFilePath,
                fileName = result.fileName,
                mimeType = result.mimeType,
                errorMessage = null
            )
            notifyFinished(entity.id, entity.title, "Saved ${Formatters.formatFileSize(result.bytesWritten)} for offline playback")
        } catch (_: CancellationException) {
            target?.discard()
            downloadDao.updateProgress(
                id = entity.id,
                status = DownloadStatus.CANCELLED.name,
                downloadedBytes = 0L,
                totalBytes = -1L,
                errorMessage = "Cancelled by user"
            )
            cancelNotification(entity.id)
        } catch (e: Exception) {
            target?.discard()
            val msg = e.message?.takeIf { it.isNotBlank() } ?: "Download failed"
            downloadDao.updateProgress(
                id = entity.id,
                status = DownloadStatus.FAILED.name,
                downloadedBytes = 0L,
                totalBytes = -1L,
                errorMessage = msg
            )
            notifyFinished(entity.id, entity.title, "Failed: $msg")
        }
    }

    private suspend fun downloadHttpOrHls(
        entity: MediaDownloadEntity,
        url: String,
        creds: Pair<String, String>?,
        isAudio: Boolean,
        onTargetCreated: (OutputTarget) -> Unit
    ): CompletedDownload {
        val reqBuilder = Request.Builder()
            .url(url)
            .get()
            .header("User-Agent", USER_AGENT)
        if (creds != null && creds.first.isNotBlank()) {
            reqBuilder.header("Authorization", Credentials.basic(creds.first, creds.second))
        }

        val response = okHttpClient.newCall(reqBuilder.build()).execute()
        response.use { resp ->
            check(resp.isSuccessful) { "Server returned HTTP ${resp.code} (${resp.message})" }
            val body = resp.body ?: throw IOException("Empty response body")
            val contentType = resp.header("Content-Type")
            val mimeLower = contentType?.lowercase(Locale.ROOT).orEmpty()
            val isHlsCandidate = MediaFormats.isHlsStreamUri(url, contentType) ||
                mimeLower.startsWith("text/plain") ||
                mimeLower.contains("application/octet-stream") && url.contains("m3u8", ignoreCase = true)

            val finalUrl = resp.request.url.toString()
            if (isHlsCandidate) {
                val maxManifestPeek = body.source().request(8).let {
                    val peek = body.source().buffer.clone().readUtf8(minOf(8L, body.source().buffer.size))
                    peek.trimStart().startsWith("#EXTM3U")
                }
                if (MediaFormats.isHlsStreamUri(finalUrl, contentType) || maxManifestPeek) {
                    val manifestText = body.string()
                    return downloadHlsVod(entity, finalUrl, manifestText, creds, isAudio, onTargetCreated)
                }
            }

            val dispName = parseContentDispositionFileName(resp.header("Content-Disposition"))
            val extFromMime = MediaFormats.extensionForMimeType(contentType)
            val chosenExt = when {
                !dispName.isNullOrBlank() && Formatters.extensionOf(dispName).isNotBlank() -> Formatters.extensionOf(dispName)
                Formatters.extensionOf(url).isNotBlank() && Formatters.extensionOf(url) !in setOf("m3u8", "php", "aspx") -> Formatters.extensionOf(url)
                extFromMime.isNotBlank() -> extFromMime
                isAudio -> "mp3"
                else -> "mp4"
            }
            val finalFileName = dispName?.let { Formatters.sanitizeFileName(it) }
                ?: buildUniqueFileName(entity.title, url, chosenExt)
            val finalMime = resolveMimeType(chosenExt, contentType, isAudio)
            val totalBytes = body.contentLength()

            val target = createOutputTarget(finalFileName, finalMime, isAudio)
            onTargetCreated(target)
            var written = 0L
            var lastNotifyMs = 0L
            target.outputStream.use { out ->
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
                            lastNotifyMs = now
                            updateProgressAndNotify(entity, written, totalBytes, 0, 0, finalFileName, finalMime)
                        }
                    }
                    out.flush()
                }
            }
            return CompletedDownload(
                bytesWritten = written,
                completedSegments = 0,
                totalSegments = 0,
                localUri = target.uriString,
                localFilePath = target.filePath,
                fileName = finalFileName,
                mimeType = finalMime,
                finalize = { target.commit() }
            )
        }
    }

    private suspend fun downloadHlsVod(
        entity: MediaDownloadEntity,
        manifestUrl: String,
        initialText: String,
        creds: Pair<String, String>?,
        isAudio: Boolean,
        onTargetCreated: (OutputTarget) -> Unit
    ): CompletedDownload {
        var mediaUrl = manifestUrl
        var parsed = HlsPlaylistParser.parse(initialText, mediaUrl)
        if (parsed.isMaster) {
            val variant = parsed.bestVariantUrl
                ?: throw IOException("No playable stream variants found in HLS playlist.")
            mediaUrl = variant
            val variantText = fetchText(variant, creds)
            parsed = HlsPlaylistParser.parse(variantText, variant)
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

        val isFmp4 = parsed.initSegmentUrl != null
        val ext = if (isFmp4) (if (isAudio) "m4a" else "mp4") else "ts"
        val finalFileName = buildUniqueFileName(entity.title, mediaUrl, ext)
        val finalMime = if (isFmp4) (if (isAudio) "audio/mp4" else "video/mp4") else "video/mp2t"

        val target = createOutputTarget(finalFileName, finalMime, isAudio)
        onTargetCreated(target)

        val totalSegments = parsed.segments.size
        var written = 0L
        var lastNotifyMs = 0L
        target.outputStream.use { out ->
            parsed.initSegmentUrl?.let { initUrl ->
                coroutineContext.ensureActive()
                val initBytes = fetchBytes(initUrl, creds)
                out.write(initBytes)
                written += initBytes.size
            }

            parsed.segments.forEachIndexed { idx, seg ->
                coroutineContext.ensureActive()
                val raw = fetchBytes(seg.url, creds)
                val payload = if (seg.keyUrl != null) {
                    val key = hlsKeyCache.getOrPut(seg.keyUrl) { fetchBytes(seg.keyUrl, creds) }
                    decryptAes128(raw, key, HlsPlaylistParser.buildIvBytes(seg.keyIvHex, seg.sequenceNumber))
                } else {
                    raw
                }
                out.write(payload)
                written += payload.size

                val doneCount = idx + 1
                val now = System.currentTimeMillis()
                if (now - lastNotifyMs >= PROGRESS_INTERVAL_MS || doneCount == totalSegments) {
                    lastNotifyMs = now
                    updateProgressAndNotify(entity, written, -1L, doneCount, totalSegments, finalFileName, finalMime)
                }
            }
            out.flush()
        }

        return CompletedDownload(
            bytesWritten = written,
            completedSegments = totalSegments,
            totalSegments = totalSegments,
            localUri = target.uriString,
            localFilePath = target.filePath,
            fileName = finalFileName,
            mimeType = finalMime,
            finalize = { target.commit() }
        )
    }

    private suspend fun downloadSmb(
        entity: MediaDownloadEntity,
        smbUrl: String,
        creds: Pair<String, String>?,
        isAudio: Boolean,
        onTargetCreated: (OutputTarget) -> Unit
    ): CompletedDownload {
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
        val finalFileName = buildUniqueFileName(entity.title, smbUrl, ext)
        val finalMime = resolveMimeType(ext, entity.mimeType, isAudio)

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
                            val target = createOutputTarget(finalFileName, finalMime, isAudio)
                            onTargetCreated(target)
                            var offset = 0L
                            var lastNotifyMs = 0L
                            target.outputStream.use { out ->
                                val buffer = ByteArray(BUFFER_SIZE)
                                while (offset < totalBytes || totalBytes <= 0L) {
                                    coroutineContext.ensureActive()
                                    val read = file.read(buffer, offset, 0, buffer.size)
                                    if (read <= 0) break
                                    out.write(buffer, 0, read)
                                    offset += read
                                    val now = System.currentTimeMillis()
                                    if (now - lastNotifyMs >= PROGRESS_INTERVAL_MS) {
                                        lastNotifyMs = now
                                        updateProgressAndNotify(entity, offset, totalBytes, 0, 0, finalFileName, finalMime)
                                    }
                                }
                                out.flush()
                            }
                            return CompletedDownload(
                                bytesWritten = offset,
                                completedSegments = 0,
                                totalSegments = 0,
                                localUri = target.uriString,
                                localFilePath = target.filePath,
                                fileName = finalFileName,
                                mimeType = finalMime,
                                finalize = { target.commit() }
                            )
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
        onTargetCreated: (OutputTarget) -> Unit
    ): CompletedDownload {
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
            val target = createOutputTarget(finalFileName, finalMime, isAudio)
            onTargetCreated(target)
            var written = 0L
            var lastNotifyMs = 0L
            target.outputStream.use { out ->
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
                            lastNotifyMs = now
                            updateProgressAndNotify(entity, written, totalBytes, 0, 0, finalFileName, finalMime)
                        }
                    }
                    out.flush()
                }
            }
            if (!ftp.completePendingCommand()) {
                throw IOException("FTP transfer did not complete cleanly.")
            }
            return CompletedDownload(
                bytesWritten = written,
                completedSegments = 0,
                totalSegments = 0,
                localUri = target.uriString,
                localFilePath = target.filePath,
                fileName = finalFileName,
                mimeType = finalMime,
                finalize = { target.commit() }
            )
        } finally {
            runCatching {
                if (ftp.isConnected) {
                    ftp.logout()
                    ftp.disconnect()
                }
            }
        }
    }

    private fun fetchText(url: String, creds: Pair<String, String>?): String {
        val req = Request.Builder().url(url).get().header("User-Agent", USER_AGENT).apply {
            if (creds != null && creds.first.isNotBlank()) {
                header("Authorization", Credentials.basic(creds.first, creds.second))
            }
        }.build()
        return okHttpClient.newCall(req).execute().use { resp ->
            check(resp.isSuccessful) { "HTTP ${resp.code} fetching HLS playlist" }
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

    private fun createOutputTarget(fileName: String, mimeType: String, isAudio: Boolean): OutputTarget {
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
            val stream = context.contentResolver.openOutputStream(uri)
                ?: run {
                    context.contentResolver.delete(uri, null, null)
                    throw IOException("Unable to open output stream for $fileName")
                }
            return object : OutputTarget {
                override val outputStream: OutputStream = stream
                override val uriString: String = uri.toString()
                override val filePath: String? = null
                override fun commit() {
                    val done = ContentValues().apply {
                        put(MediaStore.MediaColumns.IS_PENDING, 0)
                    }
                    context.contentResolver.update(uri, done, null, null)
                }
                override fun discard() {
                    runCatching { stream.close() }
                    runCatching { context.contentResolver.delete(uri, null, null) }
                }
            }
        } else {
            val dirType = if (isAudio) Environment.DIRECTORY_MUSIC else Environment.DIRECTORY_MOVIES
            val dir = File(context.getExternalFilesDir(dirType) ?: context.filesDir, "iSmartPlayer").apply { mkdirs() }
            val finalFile = File(dir, fileName)
            val partFile = File(dir, "$fileName.part")
            val stream = FileOutputStream(partFile)
            return object : OutputTarget {
                override val outputStream: OutputStream = stream
                override val uriString: String = Uri.fromFile(finalFile).toString()
                override val filePath: String = finalFile.absolutePath
                override fun commit() {
                    if (finalFile.exists()) finalFile.delete()
                    if (!partFile.renameTo(finalFile)) {
                        partFile.copyTo(finalFile, overwrite = true)
                        partFile.delete()
                    }
                }
                override fun discard() {
                    runCatching { stream.close() }
                    runCatching { partFile.delete() }
                }
            }
        }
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
        mimeType: String
    ) {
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
        val text = when {
            totalSegments > 0 -> "Segment $completedSegments/$totalSegments • ${Formatters.formatFileSize(downloadedBytes)}"
            totalBytes > 0L -> "${Formatters.formatFileSize(downloadedBytes)} / ${Formatters.formatFileSize(totalBytes)}"
            else -> Formatters.formatFileSize(downloadedBytes)
        }
        val (progress, max, indeterminate) = when {
            totalSegments > 0 -> Triple(completedSegments, totalSegments, false)
            totalBytes > 0L -> Triple(((downloadedBytes * 100L) / totalBytes).toInt().coerceIn(0, 100), 100, false)
            else -> Triple(0, 0, true)
        }
        notifyProgress(entity.id, entity.title, text, progress, max, indeterminate)
    }

    private fun inferExtension(url: String, mimeType: String?, isAudio: Boolean): String {
        val extFromUrl = Formatters.extensionOf(url)
        if (extFromUrl == "m3u8") return "ts"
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

    private interface OutputTarget {
        val outputStream: OutputStream
        val uriString: String
        val filePath: String?
        fun commit()
        fun discard()
    }

    private data class CompletedDownload(
        val bytesWritten: Long,
        val completedSegments: Int,
        val totalSegments: Int,
        val localUri: String,
        val localFilePath: String?,
        val fileName: String,
        val mimeType: String,
        val finalize: () -> Unit
    )

    companion object {
        private const val CHANNEL_ID = "ismartplayer_downloads"
        private const val USER_AGENT = "iSmartPlayer/1.0 (Android)"
        private const val BUFFER_SIZE = 64 * 1024
        private const val PROGRESS_INTERVAL_MS = 400L
    }
}
