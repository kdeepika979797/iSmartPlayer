package com.ismartplayer.feature.player

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.util.LruCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Lightweight LRU-cached video frame extractor for live seek-bar thumbnail previews.
 * Only activates for local content:// and file:// URIs to avoid network stalls or leaks.
 */
class SeekThumbnailProvider(private val context: Context) {

    private var currentUri: String? = null
    private val cache = object : LruCache<Long, Bitmap>(24) {}

    suspend fun getFrameAt(uriString: String?, positionMs: Long): Bitmap? {
        if (uriString.isNullOrBlank()) return null
        val scheme = Uri.parse(uriString).scheme?.lowercase().orEmpty()
        if (scheme != "content" && scheme != "file" && !uriString.startsWith("/")) return null

        val bucketMs = (positionMs.coerceAtLeast(0L) / BUCKET_MS) * BUCKET_MS
        synchronized(cache) {
            if (currentUri != uriString) {
                cache.evictAll()
                currentUri = uriString
            }
            cache.get(bucketMs)?.let { if (!it.isRecycled) return it }
        }

        return withContext(Dispatchers.IO) {
            val retriever = MediaMetadataRetriever()
            try {
                if (scheme == "content") {
                    retriever.setDataSource(context, Uri.parse(uriString))
                } else {
                    val path = Uri.parse(uriString).path ?: uriString
                    retriever.setDataSource(path)
                }
                val timeUs = bucketMs * 1000L
                val frame = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                    retriever.getScaledFrameAtTime(
                        timeUs,
                        MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                        PREVIEW_WIDTH,
                        PREVIEW_HEIGHT
                    )
                } else {
                    retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)?.let { raw ->
                        val scaled = Bitmap.createScaledBitmap(raw, PREVIEW_WIDTH, PREVIEW_HEIGHT, true)
                        if (scaled !== raw) raw.recycle()
                        scaled
                    }
                }
                if (frame != null) {
                    synchronized(cache) {
                        if (currentUri == uriString) cache.put(bucketMs, frame)
                    }
                }
                frame
            } catch (_: Exception) {
                null
            } finally {
                runCatching { retriever.release() }
            }
        }
    }

    fun clear() {
        synchronized(cache) {
            cache.evictAll()
            currentUri = null
        }
    }

    companion object {
        private const val BUCKET_MS = 2000L
        private const val PREVIEW_WIDTH = 224
        private const val PREVIEW_HEIGHT = 126
    }
}
