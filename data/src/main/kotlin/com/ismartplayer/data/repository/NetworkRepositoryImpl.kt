package com.ismartplayer.data.repository

import android.util.Xml
import com.hierynomus.msfscc.FileAttributes
import com.hierynomus.smbj.SMBClient
import com.hierynomus.smbj.auth.AuthenticationContext
import com.hierynomus.smbj.share.DiskShare
import com.ismartplayer.core.common.dispatchers.IoDispatcher
import com.ismartplayer.core.common.media.M3uParser
import com.ismartplayer.core.common.media.MediaFormats
import com.ismartplayer.core.common.result.AppResult
import com.ismartplayer.core.common.result.runAppCatching
import com.ismartplayer.core.database.dao.StreamDao
import com.ismartplayer.core.database.entity.NetworkServerEntity
import com.ismartplayer.core.database.entity.StreamEntity
import com.ismartplayer.core.security.EncryptedCredentialStore
import com.ismartplayer.data.mapper.toDomain
import com.ismartplayer.domain.model.BrowsedFileItem
import com.ismartplayer.domain.model.NetworkServer
import com.ismartplayer.domain.model.NetworkStream
import com.ismartplayer.domain.repository.NetworkRepository
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import okhttp3.Credentials
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.apache.commons.net.ftp.FTP
import org.apache.commons.net.ftp.FTPClient
import org.xmlpull.v1.XmlPullParser
import java.io.StringReader
import java.net.URI
import java.net.URLDecoder
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class NetworkRepositoryImpl @Inject constructor(
    private val streamDao: StreamDao,
    private val okHttpClient: OkHttpClient,
    private val credentialStore: EncryptedCredentialStore,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher
) : NetworkRepository {

    override fun observeStreams(): Flow<List<NetworkStream>> =
        streamDao.observeStreams().map { list -> list.map { it.toDomain() } }

    override fun observeRecentStreams(): Flow<List<NetworkStream>> =
        streamDao.observeRecentStreams().map { list -> list.map { it.toDomain() } }

    override fun observeFavoriteStreams(): Flow<List<NetworkStream>> =
        streamDao.observeFavoriteStreams().map { list -> list.map { it.toDomain() } }

    override fun observeServers(): Flow<List<NetworkServer>> =
        streamDao.observeServers().map { list -> list.map { it.toDomain() } }

    override suspend fun saveStream(
        title: String,
        url: String,
        protocol: String,
        groupTitle: String,
        logoUrl: String?,
        username: String?,
        password: String?
    ): AppResult<Long> = withContext(ioDispatcher) {
        runAppCatching {
            val validation = MediaFormats.validateStreamUrl(url)
            require(validation is MediaFormats.UrlValidationResult.Valid) {
                (validation as MediaFormats.UrlValidationResult.Invalid).reason
            }
            val existing = streamDao.getByUrl(validation.normalizedUrl)
            val credKey = if (!username.isNullOrBlank() || !password.isNullOrBlank()) {
                credentialStore.deleteCredential(existing?.credentialKey)
                credentialStore.saveCredential(username.orEmpty(), password.orEmpty())
            } else {
                existing?.credentialKey
            }
            streamDao.upsertStream(
                StreamEntity(
                    id = existing?.id ?: 0L,
                    title = title.ifBlank { url.substringAfterLast('/').substringBefore('?').ifBlank { "Network Stream" } },
                    url = validation.normalizedUrl,
                    protocol = protocol.ifBlank { validation.protocol },
                    groupTitle = groupTitle,
                    logoUrl = logoUrl,
                    isFavorite = existing?.isFavorite ?: false,
                    requiresAuth = credKey != null,
                    credentialKey = credKey,
                    lastPlayedAt = existing?.lastPlayedAt ?: 0L
                )
            )
        }
    }

    override suspend fun toggleStreamFavorite(id: Long, favorite: Boolean) = withContext(ioDispatcher) {
        streamDao.setFavorite(id, favorite)
    }

    override suspend fun markStreamPlayed(url: String) = withContext(ioDispatcher) {
        streamDao.markPlayed(url)
    }

    override suspend fun deleteStream(id: Long) = withContext(ioDispatcher) {
        streamDao.deleteStream(id)
    }

    override suspend fun fetchM3uPlaylist(
        url: String,
        username: String?,
        password: String?
    ): AppResult<Int> = withContext(ioDispatcher) {
        runAppCatching {
            val reqBuilder = Request.Builder().url(url).get()
            if (!username.isNullOrBlank()) {
                reqBuilder.header("Authorization", Credentials.basic(username, password.orEmpty()))
            }
            okHttpClient.newCall(reqBuilder.build()).execute().use { response ->
                check(response.isSuccessful) { "HTTP ${response.code}: ${response.message}" }
                val body = response.body?.string().orEmpty()
                val entries = M3uParser.parse(body)
                require(entries.isNotEmpty()) { "No stream entries found in playlist" }
                var saved = 0
                entries.forEach { entry ->
                    val res = saveStream(
                        title = entry.title,
                        url = entry.url,
                        protocol = "",
                        groupTitle = entry.group.orEmpty(),
                        logoUrl = entry.logoUrl,
                        username = username,
                        password = password
                    )
                    if (res is AppResult.Success) saved++
                }
                saved
            }
        }
    }

    override suspend fun saveServer(server: NetworkServer, password: String?): AppResult<Long> =
        withContext(ioDispatcher) {
            runAppCatching {
                require(server.host.isNotBlank()) { "Server host is required" }
                val credKey = if (server.username.isNotBlank() || !password.isNullOrBlank()) {
                    credentialStore.deleteCredential(server.credentialKey)
                    credentialStore.saveCredential(server.username, password.orEmpty())
                } else {
                    server.credentialKey
                }
                streamDao.upsertServer(
                    NetworkServerEntity(
                        id = server.id,
                        name = server.name.ifBlank { server.host },
                        protocol = server.protocol.uppercase(),
                        host = server.host.trim(),
                        port = server.port,
                        sharePath = server.sharePath.trim().trim('/'),
                        username = server.username.trim(),
                        credentialKey = credKey,
                        useTls = server.useTls
                    )
                )
            }
        }

    override suspend fun deleteServer(id: Long) = withContext(ioDispatcher) {
        streamDao.deleteServer(id)
    }

    override suspend fun browseServer(server: NetworkServer, subPath: String): AppResult<List<BrowsedFileItem>> =
        withContext(ioDispatcher) {
            runAppCatching {
                val creds = credentialStore.getCredential(server.credentialKey)
                val username = creds?.first ?: server.username
                val password = creds?.second ?: ""
                when (server.protocol.uppercase()) {
                    "SMB" -> browseSmb(server, subPath, username, password)
                    "WEBDAV" -> browseWebDav(server, subPath, username, password)
                    "FTP" -> browseFtp(server, subPath, username, password)
                    else -> error("Unsupported server protocol: ${server.protocol}")
                }
            }
        }

    override fun resolveCredential(credentialKey: String?): Pair<String, String>? =
        credentialStore.getCredential(credentialKey)

    private fun browseSmb(
        server: NetworkServer,
        subPath: String,
        username: String,
        password: String
    ): List<BrowsedFileItem> {
        val shareName = server.sharePath.substringBefore('/').trim()
        require(shareName.isNotBlank()) { "SMB share name is required (e.g., Movies)" }
        val baseSub = server.sharePath.substringAfter('/', "").trim('/')
        val combinedPath = listOf(baseSub, subPath.trim('/')).filter { it.isNotBlank() }.joinToString("\\")

        val client = SMBClient()
        client.use { smb ->
            smb.connect(server.host, server.port.takeIf { it > 0 } ?: 445).use { connection ->
                val auth = if (username.isBlank()) {
                    AuthenticationContext.guest()
                } else {
                    AuthenticationContext(username, password.toCharArray(), "")
                }
                connection.authenticate(auth).use { session ->
                    (session.connectShare(shareName) as DiskShare).use { share ->
                        val items = share.list(combinedPath)
                            .filter { it.fileName != "." && it.fileName != ".." }
                            .map { info ->
                                val isDir = (info.fileAttributes and FileAttributes.FILE_ATTRIBUTE_DIRECTORY.value) != 0L
                                val childSub = listOf(subPath.trim('/'), info.fileName)
                                    .filter { it.isNotBlank() }
                                    .joinToString("/")
                                val fullSharePath = listOf(shareName, baseSub, childSub)
                                    .filter { it.isNotBlank() }
                                    .joinToString("/")
                                BrowsedFileItem(
                                    uri = "smb://${server.host}:${server.port.takeIf { it > 0 } ?: 445}/$fullSharePath",
                                    name = info.fileName,
                                    isDirectory = isDir,
                                    sizeBytes = info.endOfFile,
                                    lastModified = info.lastWriteTime.toEpochMillis(),
                                    mimeType = if (isDir) null else MediaFormats.videoMimeType(info.fileName)
                                )
                            }
                            .sortedWith(compareByDescending<BrowsedFileItem> { it.isDirectory }.thenBy(String.CASE_INSENSITIVE_ORDER) { it.name })
                        return items
                    }
                }
            }
        }
    }

    private fun browseWebDav(
        server: NetworkServer,
        subPath: String,
        username: String,
        password: String
    ): List<BrowsedFileItem> {
        val scheme = if (server.useTls) "https" else "http"
        val defaultPort = if (server.useTls) 443 else 80
        val portPart = if (server.port > 0 && server.port != defaultPort) ":${server.port}" else ""
        val pathPart = listOf(server.sharePath.trim('/'), subPath.trim('/'))
            .filter { it.isNotBlank() }
            .joinToString("/")
        val requestUrl = if (pathPart.isEmpty()) {
            "$scheme://${server.host}$portPart/"
        } else {
            "$scheme://${server.host}$portPart/$pathPart/"
        }

        val propfindBody = """
            <?xml version="1.0" encoding="utf-8" ?>
            <d:propfind xmlns:d="DAV:">
              <d:prop>
                <d:displayname/>
                <d:getcontentlength/>
                <d:getcontenttype/>
                <d:resourcetype/>
              </d:prop>
            </d:propfind>
        """.trimIndent().toRequestBody("application/xml; charset=utf-8".toMediaType())

        val reqBuilder = Request.Builder()
            .url(requestUrl)
            .method("PROPFIND", propfindBody)
            .header("Depth", "1")
        if (username.isNotBlank()) {
            reqBuilder.header("Authorization", Credentials.basic(username, password))
        }

        okHttpClient.newCall(reqBuilder.build()).execute().use { response ->
            check(response.isSuccessful || response.code == 207) {
                "WebDAV HTTP ${response.code}: ${response.message}"
            }
            val xml = response.body?.string().orEmpty()
            return parseWebDavXml(xml, requestUrl)
        }
    }

    private fun parseWebDavXml(xml: String, baseUrl: String): List<BrowsedFileItem> {
        val baseUri = URI(baseUrl)
        val normalizedBasePath = baseUri.path.trimEnd('/')
        val results = mutableListOf<BrowsedFileItem>()
        val parser = Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true)
        parser.setInput(StringReader(xml))

        var inResponse = false
        var currentTag = ""
        var href = ""
        var displayName = ""
        var contentLength = 0L
        var contentType: String? = null
        var isDir = false

        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    val name = parser.name.lowercase()
                    currentTag = name
                    if (name == "response") {
                        inResponse = true
                        href = ""
                        displayName = ""
                        contentLength = 0L
                        contentType = null
                        isDir = false
                    } else if (inResponse && name == "collection") {
                        isDir = true
                    }
                }
                XmlPullParser.TEXT -> if (inResponse) {
                    val text = parser.text.trim()
                    if (text.isNotEmpty()) {
                        when (currentTag) {
                            "href" -> href += text
                            "displayname" -> displayName += text
                            "getcontentlength" -> contentLength = text.toLongOrNull() ?: 0L
                            "getcontenttype" -> contentType = text
                        }
                    }
                }
                XmlPullParser.END_TAG -> {
                    val name = parser.name.lowercase()
                    if (name == "response" && inResponse) {
                        inResponse = false
                        val resolved = runCatching { baseUri.resolve(href) }.getOrNull()
                        val itemPath = resolved?.path?.trimEnd('/').orEmpty()
                        if (resolved != null && itemPath != normalizedBasePath) {
                            val fallbackName = URLDecoder.decode(
                                itemPath.substringAfterLast('/').ifBlank { itemPath },
                                "UTF-8"
                            )
                            results.add(
                                BrowsedFileItem(
                                    uri = resolved.toString(),
                                    name = displayName.ifBlank { fallbackName },
                                    isDirectory = isDir,
                                    sizeBytes = contentLength,
                                    lastModified = 0L,
                                    mimeType = contentType
                                )
                            )
                        }
                    }
                    currentTag = ""
                }
            }
            event = parser.next()
        }
        return results.sortedWith(compareByDescending<BrowsedFileItem> { it.isDirectory }.thenBy(String.CASE_INSENSITIVE_ORDER) { it.name })
    }

    private fun browseFtp(
        server: NetworkServer,
        subPath: String,
        username: String,
        password: String
    ): List<BrowsedFileItem> {
        val ftp = FTPClient()
        try {
            val port = server.port.takeIf { it > 0 } ?: 21
            ftp.connectTimeout = 10_000
            ftp.defaultTimeout = 10_000
            ftp.connect(server.host, port)
            val user = username.ifBlank { "anonymous" }
            val pass = if (username.isBlank()) "anonymous@local" else password
            check(ftp.login(user, pass)) { "FTP authentication failed for $user" }
            ftp.enterLocalPassiveMode()
            ftp.setFileType(FTP.BINARY_FILE_TYPE)

            val path = "/" + listOf(server.sharePath.trim('/'), subPath.trim('/'))
                .filter { it.isNotBlank() }
                .joinToString("/")
            val files = ftp.listFiles(path)
            return files
                .filter { it.name != "." && it.name != ".." }
                .map { f ->
                    val childPath = "${path.trimEnd('/')}/${f.name}"
                    BrowsedFileItem(
                        uri = "ftp://${server.host}:$port$childPath",
                        name = f.name,
                        isDirectory = f.isDirectory,
                        sizeBytes = f.size.coerceAtLeast(0L),
                        lastModified = f.timestamp?.timeInMillis ?: 0L,
                        mimeType = if (f.isDirectory) null else MediaFormats.videoMimeType(f.name)
                    )
                }
                .sortedWith(compareByDescending<BrowsedFileItem> { it.isDirectory }.thenBy(String.CASE_INSENSITIVE_ORDER) { it.name })
        } finally {
            runCatching {
                if (ftp.isConnected) {
                    ftp.logout()
                    ftp.disconnect()
                }
            }
        }
    }
}
