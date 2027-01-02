package com.ismartplayer.core.asr

/**
 * Buffers small PCM tap callbacks (e.g. 20–40 ms from ExoPlayer) into steady 320 ms chunks
 * (`5,120` samples at 16 kHz) so TinyASR's live session runs fewer redundant re-decode passes.
 */
class PcmChunkCoalescer(
    private val targetChunkSamples: Int = 5_120 // 320 ms @ 16 kHz
) {
    private val buffer = FloatArray(targetChunkSamples.coerceAtLeast(160))
    private var filled: Int = 0

    @Synchronized
    fun push(chunk: FloatArray, count: Int = chunk.size, onReady: (FloatArray) -> Unit) {
        val safeCount = count.coerceIn(0, chunk.size)
        var offset = 0
        while (offset < safeCount) {
            val space = buffer.size - filled
            val copy = minOf(space, safeCount - offset)
            System.arraycopy(chunk, offset, buffer, filled, copy)
            filled += copy
            offset += copy
            if (filled == buffer.size) {
                onReady(buffer.copyOf())
                filled = 0
            }
        }
    }

    @Synchronized
    fun reset() {
        filled = 0
    }
}

/**
 * Pure helper locating the active subtitle segment covering [positionMs] for rolling lookahead.
 */
object LookaheadCueLookup {
    fun findActiveSegment(
        segments: List<AsrSubtitleSegment>,
        positionMs: Long
    ): AsrSubtitleSegment? {
        if (segments.isEmpty()) return null
        var lo = 0
        var hi = segments.lastIndex
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            val seg = segments[mid]
            when {
                positionMs < seg.startMs -> hi = mid - 1
                positionMs > seg.endMs -> lo = mid + 1
                else -> return seg
            }
        }
        return null
    }
}
