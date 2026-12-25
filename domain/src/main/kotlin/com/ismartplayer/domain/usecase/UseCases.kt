package com.ismartplayer.domain.usecase

import com.ismartplayer.domain.model.MediaType
import com.ismartplayer.domain.model.PlaybackProgress
import com.ismartplayer.domain.model.SortOrder
import com.ismartplayer.domain.model.VideoFilter
import com.ismartplayer.domain.model.VideoItem
import com.ismartplayer.domain.repository.LibraryStateRepository
import com.ismartplayer.domain.repository.SettingsRepository
import kotlinx.coroutines.flow.first
import javax.inject.Inject

class SavePlaybackProgressUseCase @Inject constructor(
    private val libraryStateRepository: LibraryStateRepository,
    private val settingsRepository: SettingsRepository
) {
    suspend operator fun invoke(progress: PlaybackProgress) {
        val prefs = settingsRepository.preferences.first()
        if (prefs.incognitoHistoryEnabled) return
        val startThresholdMs = prefs.resumeThresholdStartSec * 1000L
        val endThresholdMs = prefs.resumeThresholdEndSec * 1000L
        val isCompleted = progress.durationMs > 0L &&
            (progress.durationMs - progress.positionMs) <= endThresholdMs &&
            progress.positionMs > startThresholdMs

        val adjustedPosition = when {
            isCompleted -> progress.durationMs
            progress.positionMs < startThresholdMs -> 0L
            else -> progress.positionMs
        }

        libraryStateRepository.saveProgress(
            progress.copy(
                positionMs = adjustedPosition,
                isCompleted = isCompleted,
                updatedAt = System.currentTimeMillis()
            )
        )
    }
}

class GetResumePositionUseCase @Inject constructor(
    private val libraryStateRepository: LibraryStateRepository,
    private val settingsRepository: SettingsRepository
) {
    suspend operator fun invoke(mediaUri: String): Long {
        val prefs = settingsRepository.preferences.first()
        if (!prefs.autoResume) return 0L
        val progress = libraryStateRepository.getProgress(mediaUri) ?: return 0L
        if (progress.isCompleted) return 0L
        val startThresholdMs = prefs.resumeThresholdStartSec * 1000L
        val endThresholdMs = prefs.resumeThresholdEndSec * 1000L
        return if (progress.positionMs >= startThresholdMs &&
            (progress.durationMs <= 0L || progress.durationMs - progress.positionMs > endThresholdMs)
        ) {
            progress.positionMs
        } else {
            0L
        }
    }
}

class FilterAndSortVideosUseCase @Inject constructor() {
    operator fun invoke(
        videos: List<VideoItem>,
        query: String,
        filter: VideoFilter,
        sortOrder: SortOrder,
        ascending: Boolean
    ): List<VideoItem> {
        val trimmed = query.trim().lowercase()
        val filtered = videos.filter { video ->
            val matchesQuery = trimmed.isEmpty() ||
                video.title.lowercase().contains(trimmed) ||
                video.folderName.lowercase().contains(trimmed) ||
                video.fileName.lowercase().contains(trimmed)
            val matchesFilter = when (filter) {
                VideoFilter.ALL -> true
                VideoFilter.UNWATCHED -> video.positionMs <= 0L && !video.isCompleted
                VideoFilter.IN_PROGRESS -> video.positionMs > 0L && !video.isCompleted
                VideoFilter.WATCHED -> video.isCompleted
                VideoFilter.HD_PLUS -> maxOf(video.width, video.height) >= 1280 || minOf(video.width, video.height) >= 720
            }
            matchesQuery && matchesFilter
        }
        val comparator: Comparator<VideoItem> = when (sortOrder) {
            SortOrder.TITLE -> compareBy(String.CASE_INSENSITIVE_ORDER) { it.title }
            SortOrder.DATE_ADDED -> compareBy { it.dateAdded }
            SortOrder.DATE_MODIFIED -> compareBy { it.dateModified }
            SortOrder.DURATION -> compareBy { it.durationMs }
            SortOrder.SIZE -> compareBy { it.fileSizeBytes }
            SortOrder.RESOLUTION -> compareBy { it.width.toLong() * it.height.toLong() }
            SortOrder.PLAY_COUNT -> compareBy { it.playCount }
        }
        return if (ascending) filtered.sortedWith(comparator) else filtered.sortedWith(comparator.reversed())
    }
}

class ComputeResumePolicyTestHelper {
    companion object {
        fun shouldResume(
            autoResume: Boolean,
            positionMs: Long,
            durationMs: Long,
            isCompleted: Boolean,
            startThresholdSec: Int,
            endThresholdSec: Int
        ): Boolean {
            if (!autoResume || isCompleted || positionMs < startThresholdSec * 1000L) return false
            if (durationMs > 0L && (durationMs - positionMs) <= endThresholdSec * 1000L) return false
            return true
        }
    }
}

object MediaTypeParser {
    fun parse(raw: String): MediaType = runCatching { MediaType.valueOf(raw.uppercase()) }.getOrDefault(MediaType.VIDEO)
}
