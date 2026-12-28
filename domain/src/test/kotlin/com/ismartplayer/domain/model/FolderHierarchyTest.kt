package com.ismartplayer.domain.model

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class FolderHierarchyTest {

    private fun folder(
        id: String,
        name: String,
        path: String,
        videos: Int = 0,
        audio: Int = 0,
        size: Long = 0L,
        excluded: Boolean = false
    ) = MediaFolder(
        id = id,
        name = name,
        path = path,
        videoCount = videos,
        audioCount = audio,
        totalSizeBytes = size,
        lastModified = 0L,
        isExcluded = excluded
    )

    private fun video(id: String, relativePath: String) = VideoItem(
        id = id,
        mediaStoreId = id.hashCode().toLong(),
        contentUri = "content://media/$id",
        title = id,
        fileName = "$id.mp4",
        folderId = relativePath,
        folderName = FolderHierarchy.displayName(relativePath),
        relativePath = relativePath,
        mimeType = "video/mp4",
        durationMs = 1000L,
        fileSizeBytes = 100L,
        width = 1280,
        height = 720,
        dateAdded = 0L,
        dateModified = 0L
    )

    @Test
    fun buildsVirtualParentsAndNestedSubfoldersWithRolledUpCounts() {
        val folders = listOf(
            folder("1", "Action", "Movies/Action/", videos = 3, size = 300L),
            folder("2", "2026", "Movies/Action/2026/", videos = 2, size = 200L),
            folder("3", "Movies", "Movies/", videos = 1, size = 100L),
            folder("4", "Clips", "Download/Clips/", videos = 4, audio = 1, size = 400L)
        )

        val root = FolderHierarchy.buildChildrenForPath(folders, "")
        assertThat(root.map { it.name }).containsExactly("Download", "Movies").inOrder()

        val download = root[0]
        assertThat(download.isVirtual).isTrue()
        assertThat(download.subfolderCount).isEqualTo(1)
        assertThat(download.totalVideoCount).isEqualTo(4)
        assertThat(download.totalAudioCount).isEqualTo(1)
        assertThat(download.totalSizeBytes).isEqualTo(400L)

        val movies = root[1]
        assertThat(movies.isVirtual).isFalse()
        assertThat(movies.directVideoCount).isEqualTo(1)
        assertThat(movies.totalVideoCount).isEqualTo(6)
        assertThat(movies.totalSizeBytes).isEqualTo(600L)
        assertThat(movies.subfolderCount).isEqualTo(1)

        val insideMovies = FolderHierarchy.buildChildrenForPath(folders, "Movies")
        assertThat(insideMovies.map { it.name }).containsExactly("Action")
        assertThat(insideMovies[0].subfolderCount).isEqualTo(1)
        assertThat(insideMovies[0].totalVideoCount).isEqualTo(5)

        val insideAction = FolderHierarchy.buildChildrenForPath(folders, "Movies/Action")
        assertThat(insideAction.map { it.name }).containsExactly("2026")
    }

    @Test
    fun buildsBreadcrumbsAndParentNavigationCleanlyIncludingPreQPrefix() {
        val preQ = listOf(
            folder("1", "Movies", "/storage/emulated/0/Movies/", videos = 1),
            folder("2", "SciFi", "/storage/emulated/0/Movies/SciFi/", videos = 2)
        )
        val prefix = FolderHierarchy.commonRootPrefix(preQ)
        assertThat(prefix).isEqualTo("storage/emulated/0")

        val root = FolderHierarchy.buildChildrenForPath(preQ, "", rootPrefix = prefix)
        assertThat(root.map { it.name }).containsExactly("Movies")
        assertThat(root[0].fullPath).isEqualTo("storage/emulated/0/Movies")

        val crumbs = FolderHierarchy.breadcrumbsForPath("storage/emulated/0/Movies/SciFi", prefix)
        assertThat(crumbs.map { it.label }).containsExactly("All Folders", "Movies", "SciFi").inOrder()
        assertThat(FolderHierarchy.parentPath("storage/emulated/0/Movies/SciFi", prefix))
            .isEqualTo("storage/emulated/0/Movies")
        assertThat(FolderHierarchy.parentPath("storage/emulated/0/Movies", prefix)).isEmpty()
    }

    @Test
    fun exclusionMatchingIgnoresCaseAndTrailingSlashWithoutSiblingCollisions() {
        val excluded = listOf("movies/Action/")
        assertThat(FolderHierarchy.isPathExcluded("Movies/Action/", null, excluded)).isTrue()
        assertThat(FolderHierarchy.isPathExcluded("Movies/Action", null, excluded)).isTrue()
        assertThat(FolderHierarchy.isPathExcluded("Movies/Action/2026/", null, excluded)).isTrue()
        assertThat(FolderHierarchy.isPathExcluded("Movies/Action2/", null, excluded)).isFalse()
        assertThat(FolderHierarchy.isPathExcluded("Movies/Actions/", null, excluded)).isFalse()
    }

    @Test
    fun separatesDirectVideosFromNestedVideos() {
        val all = listOf(
            video("top", "Movies/"),
            video("sub", "Movies/Action/"),
            video("deep", "Movies/Action/2026/")
        )
        assertThat(FolderHierarchy.videosDirectlyIn(all, "Movies").map { it.id }).containsExactly("top")
        assertThat(FolderHierarchy.videosUnder(all, "Movies").map { it.id }).containsExactly("top", "sub", "deep")
    }
}
