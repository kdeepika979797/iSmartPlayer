package com.ismartplayer.domain

import com.google.common.truth.Truth.assertThat
import com.ismartplayer.domain.model.EqualizerPresets
import com.ismartplayer.domain.model.SortOrder
import com.ismartplayer.domain.model.VideoFilter
import com.ismartplayer.domain.model.VideoItem
import com.ismartplayer.domain.usecase.ComputeResumePolicyTestHelper
import com.ismartplayer.domain.usecase.FilterAndSortVideosUseCase
import org.junit.Test

class DomainUseCaseTest {

    private val sampleVideos = listOf(
        VideoItem("1", 1, "content://1", "Alpha", "alpha.mp4", "f1", "Movies", "Movies/", "video/mp4", 600_000, 1000, 1920, 1080, 10, 10, playCount = 5, positionMs = 120_000, isCompleted = false),
        VideoItem("2", 2, "content://2", "Beta", "beta.mkv", "f1", "Movies", "Movies/", "video/x-matroska", 300_000, 5000, 3840, 2160, 20, 20, playCount = 1, positionMs = 0, isCompleted = false),
        VideoItem("3", 3, "content://3", "Gamma", "gamma.mp4", "f2", "Clips", "Clips/", "video/mp4", 120_000, 500, 640, 360, 30, 30, playCount = 9, positionMs = 120_000, isCompleted = true)
    )

    @Test
    fun resumePolicy_respectsStartAndEndThresholds() {
        assertThat(ComputeResumePolicyTestHelper.shouldResume(true, 2_000, 600_000, false, 5, 15)).isFalse()
        assertThat(ComputeResumePolicyTestHelper.shouldResume(true, 50_000, 600_000, false, 5, 15)).isTrue()
        assertThat(ComputeResumePolicyTestHelper.shouldResume(true, 590_000, 600_000, false, 5, 15)).isFalse()
        assertThat(ComputeResumePolicyTestHelper.shouldResume(false, 50_000, 600_000, false, 5, 15)).isFalse()
        assertThat(ComputeResumePolicyTestHelper.shouldResume(true, 50_000, 600_000, true, 5, 15)).isFalse()
    }

    @Test
    fun filterAndSortVideos_filtersAndSortsAccurately() {
        val useCase = FilterAndSortVideosUseCase()
        assertThat(useCase(sampleVideos, "", VideoFilter.IN_PROGRESS, SortOrder.TITLE, true).map { it.id })
            .containsExactly("1")
        assertThat(useCase(sampleVideos, "", VideoFilter.HD_PLUS, SortOrder.RESOLUTION, false).map { it.id })
            .containsExactly("2", "1").inOrder()
        assertThat(useCase(sampleVideos, "beta", VideoFilter.ALL, SortOrder.TITLE, true).map { it.id })
            .containsExactly("2")
        assertThat(useCase(sampleVideos, "", VideoFilter.WATCHED, SortOrder.PLAY_COUNT, false).map { it.id })
            .containsExactly("3")
    }

    @Test
    fun equalizerPresets_scalesAcross5And10Bands() {
        val five = EqualizerPresets.gainsForPreset("Rock", 5, -1500, 1500)
        val ten = EqualizerPresets.gainsForPreset("Rock", 10, -1500, 1500)
        assertThat(five).hasSize(5)
        assertThat(ten).hasSize(10)
        assertThat(five.all { it in -1500..1500 }).isTrue()
        assertThat(ten.all { it in -1500..1500 }).isTrue()
    }
}
