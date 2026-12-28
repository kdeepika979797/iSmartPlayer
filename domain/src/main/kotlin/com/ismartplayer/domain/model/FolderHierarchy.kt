package com.ismartplayer.domain.model

data class FolderBrowserEntry(
    val name: String,
    val fullPath: String,
    val directFolder: MediaFolder?,
    val directVideoCount: Int,
    val directAudioCount: Int,
    val totalVideoCount: Int,
    val totalAudioCount: Int,
    val totalSizeBytes: Long,
    val subfolderCount: Int,
    val isExcluded: Boolean,
    val isVirtual: Boolean
)

data class FolderBreadcrumb(
    val path: String,
    val label: String
)

object FolderHierarchy {

    fun normalizePath(rawPath: String): String {
        val unified = rawPath.replace('\\', '/').trim()
        val collapsed = unified.replace(Regex("/+"), "/")
        return collapsed.trim('/')
    }

    fun isPathExcluded(
        candidatePath: String,
        candidateId: String?,
        excludedPaths: Collection<String>
    ): Boolean {
        if (excludedPaths.isEmpty()) return false
        val normCandidate = normalizePath(candidatePath)
        return excludedPaths.any { raw ->
            if (!candidateId.isNullOrBlank() && raw == candidateId) return@any true
            val normEx = normalizePath(raw)
            if (normEx.isEmpty()) return@any false
            normCandidate.equals(normEx, ignoreCase = true) ||
                normCandidate.startsWith("$normEx/", ignoreCase = true)
        }
    }

    /**
     * Detects a shared pre-Android-10 absolute storage prefix such as `storage/emulated/0`
     * so the root browser jumps straight to `Movies`, `Download`, `DCIM`, etc.
     */
    fun commonRootPrefix(allFolders: List<MediaFolder>): String {
        if (allFolders.isEmpty()) return ""
        val firstNorm = normalizePath(allFolders.first().path)
        if (!firstNorm.startsWith("storage/emulated/", ignoreCase = true)) return ""
        val parts = firstNorm.split('/')
        if (parts.size < 3) return ""
        val candidate = parts.take(3).joinToString("/")
        return if (allFolders.all {
                val n = normalizePath(it.path)
                n.equals(candidate, ignoreCase = true) || n.startsWith("$candidate/", ignoreCase = true)
            }
        ) candidate else ""
    }

    fun parentPath(path: String, rootPrefix: String = ""): String {
        val norm = normalizePath(path)
        val normRoot = normalizePath(rootPrefix)
        if (norm.isEmpty() || (normRoot.isNotEmpty() && norm.equals(normRoot, ignoreCase = true))) {
            return ""
        }
        val idx = norm.lastIndexOf('/')
        if (idx < 0) return ""
        val parent = norm.substring(0, idx)
        return if (normRoot.isNotEmpty() && parent.equals(normRoot, ignoreCase = true)) "" else parent
    }

    fun displayName(path: String): String {
        val norm = normalizePath(path)
        return norm.substringAfterLast('/', norm).ifBlank { "All Folders" }
    }

    fun breadcrumbsForPath(currentPath: String, rootPrefix: String = ""): List<FolderBreadcrumb> {
        val norm = normalizePath(currentPath)
        val normRoot = normalizePath(rootPrefix)
        if (norm.isEmpty() || (normRoot.isNotEmpty() && norm.equals(normRoot, ignoreCase = true))) {
            return listOf(FolderBreadcrumb("", "All Folders"))
        }
        val crumbs = mutableListOf(FolderBreadcrumb("", "All Folders"))
        val relativePart = if (normRoot.isNotEmpty() && norm.startsWith("$normRoot/", ignoreCase = true)) {
            norm.substring(normRoot.length + 1)
        } else {
            norm
        }
        var acc = if (normRoot.isNotEmpty() && norm.startsWith("$normRoot/", ignoreCase = true)) normRoot else ""
        for (segment in relativePart.split('/').filter { it.isNotEmpty() }) {
            acc = if (acc.isEmpty()) segment else "$acc/$segment"
            crumbs += FolderBreadcrumb(acc, segment)
        }
        return crumbs
    }

    /**
     * Builds immediate child folder entries beneath [currentPath] (empty string = root, resolved
     * against [rootPrefix] on pre-Q absolute paths). Synthesizes virtual parent entries whenever
     * media only exists inside deeper subfolders.
     */
    fun buildChildrenForPath(
        allFolders: List<MediaFolder>,
        currentPath: String,
        excludedPaths: Collection<String> = emptyList(),
        rootPrefix: String = ""
    ): List<FolderBrowserEntry> {
        val normCurrent = normalizePath(currentPath).ifEmpty { normalizePath(rootPrefix) }
        val prefix = if (normCurrent.isEmpty()) "" else "$normCurrent/"

        class MutableChild(
            val name: String,
            val fullPath: String,
            var directFolder: MediaFolder? = null,
            var directVideoCount: Int = 0,
            var directAudioCount: Int = 0,
            var totalVideoCount: Int = 0,
            var totalAudioCount: Int = 0,
            var totalSizeBytes: Long = 0L,
            val childFolderKeys: MutableSet<String> = linkedSetOf()
        )

        val children = linkedMapOf<String, MutableChild>()
        for (folder in allFolders) {
            val normFolder = normalizePath(folder.path)
            if (normFolder.isEmpty()) continue
            val remainder = when {
                prefix.isEmpty() -> normFolder
                normFolder.startsWith(prefix, ignoreCase = true) -> normFolder.substring(prefix.length)
                else -> continue
            }
            if (remainder.isEmpty()) continue

            val firstSeg = remainder.substringBefore('/')
            val childFullPath = if (prefix.isEmpty()) firstSeg else "$prefix$firstSeg"
            val childKey = childFullPath.lowercase()
            val entry = children.getOrPut(childKey) {
                MutableChild(name = firstSeg, fullPath = childFullPath)
            }
            entry.totalVideoCount += folder.videoCount
            entry.totalAudioCount += folder.audioCount
            entry.totalSizeBytes += folder.totalSizeBytes

            if (remainder.contains('/')) {
                val nextSub = remainder.substringAfter('/').substringBefore('/')
                if (nextSub.isNotEmpty()) {
                    entry.childFolderKeys += "$childFullPath/$nextSub".lowercase()
                }
            } else {
                entry.directFolder = folder
                entry.directVideoCount += folder.videoCount
                entry.directAudioCount += folder.audioCount
            }
        }

        return children.values.map { c ->
            val excluded = c.directFolder?.isExcluded == true ||
                isPathExcluded(c.fullPath, c.directFolder?.id, excludedPaths)
            FolderBrowserEntry(
                name = c.name,
                fullPath = c.fullPath,
                directFolder = c.directFolder,
                directVideoCount = c.directVideoCount,
                directAudioCount = c.directAudioCount,
                totalVideoCount = c.totalVideoCount,
                totalAudioCount = c.totalAudioCount,
                totalSizeBytes = c.totalSizeBytes,
                subfolderCount = c.childFolderKeys.size,
                isExcluded = excluded,
                isVirtual = c.directFolder == null
            )
        }.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.name })
    }

    fun videosDirectlyIn(videos: List<VideoItem>, folderPath: String): List<VideoItem> {
        val normTarget = normalizePath(folderPath)
        if (normTarget.isEmpty()) return emptyList()
        return videos.filter { normalizePath(it.relativePath).equals(normTarget, ignoreCase = true) }
    }

    fun videosUnder(videos: List<VideoItem>, folderPath: String): List<VideoItem> {
        val normTarget = normalizePath(folderPath)
        if (normTarget.isEmpty()) return videos
        return videos.filter { v ->
            val normV = normalizePath(v.relativePath)
            normV.equals(normTarget, ignoreCase = true) ||
                normV.startsWith("$normTarget/", ignoreCase = true)
        }
    }
}
