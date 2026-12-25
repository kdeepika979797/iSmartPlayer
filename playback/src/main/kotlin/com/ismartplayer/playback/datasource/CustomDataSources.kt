package com.ismartplayer.playback.datasource

import android.content.Context
import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import com.hierynomus.msdtyp.AccessMask
import com.hierynomus.mssmb2.SMB2CreateDisposition
import com.hierynomus.mssmb2.SMB2ShareAccess
import com.hierynomus.smbj.SMBClient
import com.hierynomus.smbj.auth.AuthenticationContext
import com.hierynomus.smbj.share.DiskShare
import com.ismartplayer.core.security.KeystoreCryptoEngine
import com.ismartplayer.domain.repository.NetworkRepository
import com.ismartplayer.domain.repository.PrivateFolderRepository
import kotlinx.coroutines.runBlocking
import okhttp3.Credentials
import okhttp3.OkHttpClient
import org.apache.commons.net.ftp.FTP
import org.apache.commons.net.ftp.FTPClient
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.EnumSet
import java.util.concurrent.ConcurrentHashMap

/**
 * Credential lookup map populated securely from EncryptedCredentialStore prior to playback.
 * Keyed by normalized URL or host so Basic/SMB/FTP auth is never leaked to third parties.
 */
object StreamCredentialRegistry {
    private val map = ConcurrentHashMap<String, Pair<String, String>>()

    fun register(uriOrHost: String, username: String, password: String) {
        map[uriOrHost] = username to password
        runCatching {
            val host = Uri.parse(uriOrHost).host
            if (!host.isNullOrBlank()) map[host] = username to password
        }
    }

    fun resolve(uri: Uri): Pair<String, String>? {
        val raw = uri.toString()
        map[raw]?.let { return it }
        uri.host?.let { host -> map[host]?.let { return it } }
        val userInfo = uri.userInfo
        if (!userInfo.isNullOrBlank()) {
            val user = userInfo.substringBefore(':')
            val pass = userInfo.substringAfter(':', "")
            return user to pass
        }
        return null
    }

    fun clear() {
        map.clear()
    }
}

/**
 * Zero-plaintext-disk Media3 DataSource for AES-256-GCM encrypted vault files (`vault://<id>`).
 * Decrypts only the exact 64 KB chunks overlapping ExoPlayer's read request.
 */
@UnstableApi
class EncryptedVaultDataSource(
    private val privateFolderRepository: PrivateFolderRepository,
    private val cryptoEngine: KeystoreCryptoEngine
) : BaseDataSource(/* isNetwork = */ false) {

    private var currentUri: Uri? = null
    private var encFile: File? = null
    private var header: KeystoreCryptoEngine.VaultHeader? = null
    private var position: Long = 0L
    private var bytesRemaining: Long = 0L
    private var opened = false

    override fun open(dataSpec: DataSpec): Long {
        transferInitializing(dataSpec)
        val uri = dataSpec.uri
        currentUri = uri
        val id = uri.host ?: uri.lastPathSegment
            ?: throw IOException("Invalid vault URI: $uri")
        val item = runBlocking { privateFolderRepository.getPrivateMedia(id) }
            ?: throw IOException("Encrypted media item not found: $id")
        val file = File(item.encryptedFilePath)
        if (!file.exists()) throw IOException("Encrypted file missing on disk")
        val hdr = cryptoEngine.readHeader(file)
        encFile = file
        header = hdr
        position = dataSpec.position.coerceAtLeast(0L)
        if (position > hdr.plaintextSize) {
            throw IOException("Seek position $position exceeds plaintext size ${hdr.plaintextSize}")
        }
        bytesRemaining = if (dataSpec.length != C.LENGTH_UNSET.toLong()) {
            minOf(dataSpec.length, hdr.plaintextSize - position)
        } else {
            hdr.plaintextSize - position
        }
        opened = true
        transferStarted(dataSpec)
        return bytesRemaining
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        if (bytesRemaining == 0L) return C.RESULT_END_OF_INPUT
        val file = encFile ?: return C.RESULT_END_OF_INPUT
        val hdr = header ?: return C.RESULT_END_OF_INPUT
        val toRead = minOf(length.toLong(), bytesRemaining).toInt()
        val decrypted = try {
            cryptoEngine.readDecryptedRange(file, hdr, position, toRead)
        } catch (e: Exception) {
            throw IOException("Failed to decrypt vault stream: ${e.message}", e)
        }
        if (decrypted.isEmpty()) return C.RESULT_END_OF_INPUT
        System.arraycopy(decrypted, 0, buffer, offset, decrypted.size)
        position += decrypted.size
        bytesRemaining -= decrypted.size
        bytesTransferred(decrypted.size)
        return decrypted.size
    }

    override fun getUri(): Uri? = currentUri

    override fun close() {
        encFile = null
        header = null
        currentUri = null
        if (opened) {
            opened = false
            transferEnded()
        }
    }
}

/**
 * SMB2/SMB3 streaming Media3 DataSource backed by smbj (`smb://host:port/share/path`).
 */
@UnstableApi
class SmbDataSource : BaseDataSource(/* isNetwork = */ true) {
    private var currentUri: Uri? = null
    private var smbClient: SMBClient? = null
    private var connection: com.hierynomus.smbj.connection.Connection? = null
    private var session: com.hierynomus.smbj.session.Session? = null
    private var share: DiskShare? = null
    private var remoteFile: com.hierynomus.smbj.share.File? = null
    private var position: Long = 0L
    private var bytesRemaining: Long = C.LENGTH_UNSET.toLong()
    private var opened = false

    override fun open(dataSpec: DataSpec): Long {
        transferInitializing(dataSpec)
        val uri = dataSpec.uri
        currentUri = uri
        val host = uri.host ?: throw IOException("SMB host missing")
        val port = if (uri.port > 0) uri.port else 445
        val pathTrimmed = uri.path.orEmpty().trim('/')
        val shareName = pathTrimmed.substringBefore('/')
        val remotePath = pathTrimmed.substringAfter('/', "").replace('/', '\\')
        if (shareName.isBlank() || remotePath.isBlank()) {
            throw IOException("Invalid SMB path: $uri")
        }

        val creds = StreamCredentialRegistry.resolve(uri)
        val client = SMBClient().also { smbClient = it }
        val conn = client.connect(host, port).also { connection = it }
        val auth = if (creds == null || creds.first.isBlank()) {
            AuthenticationContext.guest()
        } else {
            AuthenticationContext(creds.first, creds.second.toCharArray(), "")
        }
        val sess = conn.authenticate(auth).also { session = it }
        val diskShare = (sess.connectShare(shareName) as DiskShare).also { share = it }
        val file = diskShare.openFile(
            remotePath,
            EnumSet.of(AccessMask.GENERIC_READ),
            null,
            SMB2ShareAccess.ALL,
            SMB2CreateDisposition.FILE_OPEN,
            null
        ).also { remoteFile = it }

        val totalSize = file.fileInformation.standardInformation.endOfFile
        position = dataSpec.position.coerceAtLeast(0L)
        bytesRemaining = if (dataSpec.length != C.LENGTH_UNSET.toLong()) {
            minOf(dataSpec.length, totalSize - position)
        } else {
            (totalSize - position).coerceAtLeast(0L)
        }
        opened = true
        transferStarted(dataSpec)
        return bytesRemaining
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        if (bytesRemaining == 0L) return C.RESULT_END_OF_INPUT
        val file = remoteFile ?: return C.RESULT_END_OF_INPUT
        val maxRead = if (bytesRemaining == C.LENGTH_UNSET.toLong()) length else minOf(length.toLong(), bytesRemaining).toInt()
        val read = file.read(buffer, position, offset, maxRead)
        if (read <= 0) return C.RESULT_END_OF_INPUT
        position += read
        if (bytesRemaining != C.LENGTH_UNSET.toLong()) bytesRemaining -= read
        bytesTransferred(read)
        return read
    }

    override fun getUri(): Uri? = currentUri

    override fun close() {
        runCatching { remoteFile?.close() }
        runCatching { share?.close() }
        runCatching { session?.close() }
        runCatching { connection?.close() }
        runCatching { smbClient?.close() }
        remoteFile = null; share = null; session = null; connection = null; smbClient = null
        currentUri = null
        if (opened) {
            opened = false
            transferEnded()
        }
    }
}

/**
 * FTP passive binary streaming Media3 DataSource backed by Apache Commons Net (`ftp://host:port/path`).
 */
@UnstableApi
class FtpDataSource : BaseDataSource(/* isNetwork = */ true) {
    private var currentUri: Uri? = null
    private var ftpClient: FTPClient? = null
    private var inputStream: InputStream? = null
    private var bytesRemaining: Long = C.LENGTH_UNSET.toLong()
    private var opened = false

    override fun open(dataSpec: DataSpec): Long {
        transferInitializing(dataSpec)
        val uri = dataSpec.uri
        currentUri = uri
        val host = uri.host ?: throw IOException("FTP host missing")
        val port = if (uri.port > 0) uri.port else 21
        val path = uri.path.orEmpty()
        val creds = StreamCredentialRegistry.resolve(uri)
        val user = creds?.first?.takeIf { it.isNotBlank() } ?: "anonymous"
        val pass = if (creds == null || creds.first.isBlank()) "anonymous@local" else creds.second

        val ftp = FTPClient().also { ftpClient = it }
        ftp.connectTimeout = 10_000
        ftp.defaultTimeout = 15_000
        ftp.connect(host, port)
        if (!ftp.login(user, pass)) throw IOException("FTP login failed for $user")
        ftp.enterLocalPassiveMode()
        ftp.setFileType(FTP.BINARY_FILE_TYPE)
        val size = ftp.mlistFile(path)?.size ?: -1L
        if (dataSpec.position > 0) {
            ftp.restartOffset = dataSpec.position
        }
        inputStream = ftp.retrieveFileStream(path)
            ?: throw IOException("Unable to retrieve FTP file: $path")
        bytesRemaining = when {
            dataSpec.length != C.LENGTH_UNSET.toLong() -> dataSpec.length
            size >= 0L -> (size - dataSpec.position).coerceAtLeast(0L)
            else -> C.LENGTH_UNSET.toLong()
        }
        opened = true
        transferStarted(dataSpec)
        return bytesRemaining
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        if (bytesRemaining == 0L) return C.RESULT_END_OF_INPUT
        val stream = inputStream ?: return C.RESULT_END_OF_INPUT
        val maxRead = if (bytesRemaining == C.LENGTH_UNSET.toLong()) length else minOf(length.toLong(), bytesRemaining).toInt()
        val read = stream.read(buffer, offset, maxRead)
        if (read == -1) return C.RESULT_END_OF_INPUT
        if (bytesRemaining != C.LENGTH_UNSET.toLong()) bytesRemaining -= read
        bytesTransferred(read)
        return read
    }

    override fun getUri(): Uri? = currentUri

    override fun close() {
        runCatching { inputStream?.close() }
        runCatching {
            ftpClient?.let {
                if (it.isConnected) {
                    it.logout()
                    it.disconnect()
                }
            }
        }
        inputStream = null
        ftpClient = null
        currentUri = null
        if (opened) {
            opened = false
            transferEnded()
        }
    }
}

@UnstableApi
class CompositeDataSourceFactory(
    private val context: Context,
    private val okHttpClient: OkHttpClient,
    private val privateFolderRepository: PrivateFolderRepository,
    private val cryptoEngine: KeystoreCryptoEngine,
    private val networkRepository: NetworkRepository
) : DataSource.Factory {

    override fun createDataSource(): DataSource {
        val okHttpWithAuth = okHttpClient.newBuilder()
            .addInterceptor { chain ->
                val req = chain.request()
                val creds = StreamCredentialRegistry.resolve(Uri.parse(req.url.toString()))
                val nextReq = if (creds != null && req.header("Authorization") == null) {
                    req.newBuilder()
                        .header("Authorization", Credentials.basic(creds.first, creds.second))
                        .build()
                } else {
                    req
                }
                chain.proceed(nextReq)
            }
            .build()

        val httpFactory = OkHttpDataSource.Factory(okHttpWithAuth)
            .setUserAgent("iSmartPlayer/1.0 (Android)")
        val defaultFactory = DefaultDataSource.Factory(context, httpFactory)

        return SchemeRoutingDataSource(
            defaultDataSource = defaultFactory.createDataSource(),
            vaultFactory = { EncryptedVaultDataSource(privateFolderRepository, cryptoEngine) },
            smbFactory = { SmbDataSource() },
            ftpFactory = { FtpDataSource() }
        )
    }
}

@UnstableApi
private class SchemeRoutingDataSource(
    private val defaultDataSource: DataSource,
    private val vaultFactory: () -> DataSource,
    private val smbFactory: () -> DataSource,
    private val ftpFactory: () -> DataSource
) : DataSource {
    private var active: DataSource? = null

    override fun addTransferListener(transferListener: androidx.media3.datasource.TransferListener) {
        defaultDataSource.addTransferListener(transferListener)
    }

    override fun open(dataSpec: DataSpec): Long {
        val scheme = dataSpec.uri.scheme?.lowercase()
        val chosen = when (scheme) {
            "vault" -> vaultFactory()
            "smb" -> smbFactory()
            "ftp", "ftps" -> ftpFactory()
            else -> defaultDataSource
        }
        active = chosen
        return chosen.open(dataSpec)
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int =
        active?.read(buffer, offset, length) ?: C.RESULT_END_OF_INPUT

    override fun getUri(): Uri? = active?.uri

    override fun close() {
        try {
            active?.close()
        } finally {
            active = null
        }
    }
}
