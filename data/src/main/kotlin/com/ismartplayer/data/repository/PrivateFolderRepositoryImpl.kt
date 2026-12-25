package com.ismartplayer.data.repository

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import com.ismartplayer.core.common.dispatchers.IoDispatcher
import com.ismartplayer.core.common.result.AppResult
import com.ismartplayer.core.common.result.runAppCatching
import com.ismartplayer.core.database.dao.PrivateAndSubtitleDao
import com.ismartplayer.core.database.entity.PrivateMediaEntity
import com.ismartplayer.core.security.KeystoreCryptoEngine
import com.ismartplayer.core.security.PinManager
import com.ismartplayer.core.security.PinVerifyResult
import com.ismartplayer.data.mapper.toDomain
import com.ismartplayer.domain.model.MediaType
import com.ismartplayer.domain.model.PrivateMediaItem
import com.ismartplayer.domain.repository.PrivateFolderRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class PrivateFolderRepositoryImpl @Inject constructor(
    @ApplicationContext private val context: Context,
    private val dao: PrivateAndSubtitleDao,
    private val cryptoEngine: KeystoreCryptoEngine,
    private val pinManager: PinManager,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher
) : PrivateFolderRepository {

    private val vaultDir: File by lazy {
        File(context.filesDir, "private_vault").apply {
            mkdirs()
            // Prevent indexing even if inspected by legacy tools
            File(this, ".nomedia").apply { if (!exists()) createNewFile() }
        }
    }

    override fun observePrivateMedia(): Flow<List<PrivateMediaItem>> =
        dao.observePrivateMedia().map { list -> list.map { it.toDomain() } }

    override suspend fun getPrivateMedia(id: String): PrivateMediaItem? = withContext(ioDispatcher) {
        dao.getPrivateMedia(id)?.toDomain()
    }

    override suspend fun importIntoVault(
        sourceUri: String,
        displayName: String?,
        mediaType: MediaType
    ): AppResult<PrivateMediaItem> = withContext(ioDispatcher) {
        runAppCatching {
            val uri = Uri.parse(sourceUri)
            val resolvedName = displayName?.takeIf { it.isNotBlank() } ?: queryDisplayName(uri) ?: "private_media"
            val mimeType = context.contentResolver.getType(uri)
                ?: if (mediaType == MediaType.AUDIO) "audio/*" else "video/*"

            var durationMs = 0L
            var width = 0
            var height = 0
            var thumbBytes: ByteArray? = null

            runCatching {
                val retriever = MediaMetadataRetriever()
                try {
                    retriever.setDataSource(context, uri)
                    durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
                    width = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
                    height = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
                    if (mediaType == MediaType.VIDEO) {
                        val bmp = retriever.getFrameAtTime(1_000_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                        if (bmp != null) {
                            val out = ByteArrayOutputStream()
                            bmp.compress(Bitmap.CompressFormat.JPEG, 75, out)
                            bmp.recycle()
                            thumbBytes = out.toByteArray()
                        }
                    }
                } finally {
                    retriever.release()
                }
            }

            val id = UUID.randomUUID().toString()
            val encFile = File(vaultDir, "$id.ispv")
            val encThumbFile = thumbBytes?.let { bytes ->
                File(vaultDir, "${id}_thumb.ispv").also { file ->
                    cryptoEngine.encryptStreamToFile(ByteArrayInputStream(bytes), file, bytes.size.toLong())
                }
            }

            val originalSize = context.contentResolver.openInputStream(uri)?.use { input ->
                cryptoEngine.encryptStreamToFile(input, encFile)
            } ?: error("Unable to read source media stream")

            val entity = PrivateMediaEntity(
                id = id,
                originalName = resolvedName,
                originalUri = sourceUri,
                encryptedFilePath = encFile.absolutePath,
                encryptedThumbPath = encThumbFile?.absolutePath,
                mimeType = mimeType,
                mediaType = mediaType.name,
                durationMs = durationMs,
                width = width,
                height = height,
                originalSizeBytes = originalSize,
                encryptedSizeBytes = encFile.length()
            )
            dao.insertPrivateMedia(entity)
            entity.toDomain()
        }
    }

    override suspend fun restoreFromVault(id: String): AppResult<String> = withContext(ioDispatcher) {
        runAppCatching {
            val entity = dao.getPrivateMedia(id) ?: error("Encrypted item not found")
            val encFile = File(entity.encryptedFilePath)
            require(encFile.exists()) { "Encrypted vault file is missing" }

            val isAudio = entity.mediaType == MediaType.AUDIO.name
            val collection = when {
                isAudio && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q ->
                    MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
                isAudio -> MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q ->
                    MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
                else -> MediaStore.Video.Media.EXTERNAL_CONTENT_URI
            }

            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, entity.originalName)
                put(MediaStore.MediaColumns.MIME_TYPE, entity.mimeType)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    put(
                        MediaStore.MediaColumns.RELATIVE_PATH,
                        if (isAudio) Environment.DIRECTORY_MUSIC else Environment.DIRECTORY_MOVIES
                    )
                    put(MediaStore.MediaColumns.IS_PENDING, 1)
                }
            }

            val destUri = context.contentResolver.insert(collection, values)
                ?: error("Failed to create restored file in MediaStore")

            try {
                context.contentResolver.openOutputStream(destUri)?.use { out ->
                    cryptoEngine.decryptFileToStream(encFile, out)
                } ?: error("Failed to open output stream for restored file")

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    values.clear()
                    values.put(MediaStore.MediaColumns.IS_PENDING, 0)
                    context.contentResolver.update(destUri, values, null, null)
                }
            } catch (e: Exception) {
                context.contentResolver.delete(destUri, null, null)
                throw e
            }

            // Remove vault copy once restored safely
            encFile.delete()
            entity.encryptedThumbPath?.let { File(it).delete() }
            dao.deletePrivateMedia(id)
            destUri.toString()
        }
    }

    override suspend fun deleteFromVault(id: String): AppResult<Unit> = withContext(ioDispatcher) {
        runAppCatching {
            val entity = dao.getPrivateMedia(id) ?: return@runAppCatching
            secureDelete(File(entity.encryptedFilePath))
            entity.encryptedThumbPath?.let { secureDelete(File(it)) }
            dao.deletePrivateMedia(id)
        }
    }

    override fun isKeyHealthy(): Boolean = cryptoEngine.isKeyHealthy()

    override fun resetVaultAfterKeyInvalidation() {
        vaultDir.listFiles()?.forEach { file ->
            if (file.name != ".nomedia") secureDelete(file)
        }
        cryptoEngine.rotateKey()
        pinManager.clearPin()
    }

    override fun isPinConfigured(): Boolean = pinManager.isPinConfigured()

    override fun setPin(pin: String): Boolean = pinManager.setPin(pin)

    override fun verifyPin(pin: String): Int = when (val res = pinManager.verifyPin(pin)) {
        PinVerifyResult.Success -> 0
        is PinVerifyResult.Invalid -> res.attemptsRemaining
        is PinVerifyResult.LockedOut -> -(res.remainingMs.coerceAtLeast(1L).toInt())
        PinVerifyResult.NotConfigured -> -1
    }

    override fun getLockoutRemainingMs(): Long = pinManager.getLockoutRemainingMs()

    override fun changePin(currentPin: String, newPin: String): Boolean =
        pinManager.changePin(currentPin, newPin)

    private fun queryDisplayName(uri: Uri): String? = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull()

    private fun secureDelete(file: File) {
        runCatching {
            if (file.exists()) {
                // Overwrite header/ciphertext start so even partial fragments cannot be read
                java.io.RandomAccessFile(file, "rw").use { raf ->
                    val len = minOf(raf.length(), 1024L * 1024L).toInt()
                    if (len > 0) raf.write(ByteArray(len))
                }
                file.delete()
            }
        }
    }
}
