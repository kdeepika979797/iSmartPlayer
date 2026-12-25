package com.ismartplayer.core.security

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import android.util.Base64
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Hardware-backed AES-256-GCM encryption engine using Android Keystore.
 *
 * Vault file format ("ISPV" v1):
 *   Bytes 0..3   : Magic "ISPV"
 *   Byte  4      : Version = 1
 *   Bytes 5..8   : Chunk plaintext size (big-endian int, default 65536)
 *   Bytes 9..16  : Total plaintext size (big-endian long)
 *   Bytes 17..28 : Base 12-byte nonce prefix (chunkNonce = baseNonce XOR bigEndianChunkIndex)
 *   Then N chunks: each chunk = [chunkPlainLen + 16-byte GCM tag] authenticated with AAD = chunkIndex (8 bytes)
 *
 * This enables authenticated streaming encryption AND O(1) random-access byte-range decryption
 * so ExoPlayer can seek inside large encrypted videos without writing plaintext to disk.
 */
@Singleton
class KeystoreCryptoEngine @Inject constructor() {

    private val keyStore: KeyStore by lazy {
        KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
    }
    private val secureRandom = SecureRandom()

    @Synchronized
    fun getOrCreateSecretKey(alias: String = VAULT_KEY_ALIAS): SecretKey {
        val existing = try {
            keyStore.getKey(alias, null) as? SecretKey
        } catch (_: Exception) {
            null
        }
        if (existing != null) return existing

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            alias,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setRandomizedEncryptionRequired(false) // Required for deterministic per-chunk counter nonces
            .build()
        generator.init(spec)
        return generator.generateKey()
    }

    @Synchronized
    fun rotateKey(alias: String = VAULT_KEY_ALIAS): SecretKey {
        if (keyStore.containsAlias(alias)) {
            keyStore.deleteEntry(alias)
        }
        return getOrCreateSecretKey(alias)
    }

    fun isKeyHealthy(alias: String = VAULT_KEY_ALIAS): Boolean = try {
        val key = getOrCreateSecretKey(alias)
        val cipher = Cipher.getInstance(GCM_TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, ByteArray(GCM_IV_BYTES)))
        true
    } catch (_: KeyPermanentlyInvalidatedException) {
        false
    } catch (_: Exception) {
        false
    }

    fun encryptBytes(plaintext: ByteArray, alias: String = CRED_KEY_ALIAS): String {
        val iv = ByteArray(GCM_IV_BYTES).also { secureRandom.nextBytes(it) }
        val cipher = Cipher.getInstance(GCM_TRANSFORMATION)
        val key = getOrCreateSecretKey(alias)
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
        val ciphertext = cipher.doFinal(plaintext)
        val packed = ByteArray(iv.size + ciphertext.size)
        System.arraycopy(iv, 0, packed, 0, iv.size)
        System.arraycopy(ciphertext, 0, packed, iv.size, ciphertext.size)
        return Base64.encodeToString(packed, Base64.NO_WRAP)
    }

    fun decryptBytes(encoded: String, alias: String = CRED_KEY_ALIAS): ByteArray {
        val packed = Base64.decode(encoded, Base64.NO_WRAP)
        require(packed.size > GCM_IV_BYTES + GCM_TAG_BYTES) { "Encrypted payload is truncated" }
        val iv = packed.copyOfRange(0, GCM_IV_BYTES)
        val ciphertext = packed.copyOfRange(GCM_IV_BYTES, packed.size)
        val cipher = Cipher.getInstance(GCM_TRANSFORMATION)
        val key = getOrCreateSecretKey(alias)
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
        return cipher.doFinal(ciphertext)
    }

    fun encryptString(value: String, alias: String = CRED_KEY_ALIAS): String =
        encryptBytes(value.toByteArray(Charsets.UTF_8), alias)

    fun decryptString(encoded: String, alias: String = CRED_KEY_ALIAS): String =
        String(decryptBytes(encoded, alias), Charsets.UTF_8)

    fun encryptStreamToFile(
        input: InputStream,
        destFile: File,
        knownPlaintextSize: Long = -1L,
        chunkSize: Int = DEFAULT_CHUNK_SIZE
    ): Long {
        destFile.parentFile?.mkdirs()
        val key = getOrCreateSecretKey(VAULT_KEY_ALIAS)
        val baseNonce = ByteArray(GCM_IV_BYTES).also { secureRandom.nextBytes(it) }
        val buffer = ByteArray(chunkSize)
        var totalPlainBytes = 0L
        var chunkIndex = 0L

        RandomAccessFile(destFile, "rw").use { raf ->
            raf.setLength(0L)
            // Write placeholder header
            val header = ByteBuffer.allocate(HEADER_SIZE)
                .put(MAGIC)
                .put(FORMAT_VERSION)
                .putInt(chunkSize)
                .putLong(knownPlaintextSize.coerceAtLeast(0L))
                .put(baseNonce)
                .array()
            raf.write(header)

            while (true) {
                val read = readFullyChunk(input, buffer)
                if (read <= 0) break
                val iv = deriveChunkNonce(baseNonce, chunkIndex)
                val cipher = Cipher.getInstance(GCM_TRANSFORMATION)
                cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
                cipher.updateAAD(longToBytes(chunkIndex))
                val encryptedChunk = cipher.doFinal(buffer, 0, read)
                raf.write(encryptedChunk)
                totalPlainBytes += read
                chunkIndex++
            }

            // Back-fill exact plaintext size in header
            raf.seek(9L)
            raf.writeLong(totalPlainBytes)
        }
        return totalPlainBytes
    }

    fun decryptFileToStream(encryptedFile: File, output: OutputStream): Long {
        val header = readHeader(encryptedFile)
        val key = getOrCreateSecretKey(VAULT_KEY_ALIAS)
        val encryptedChunkCapacity = header.chunkSize + GCM_TAG_BYTES
        val encBuffer = ByteArray(encryptedChunkCapacity)
        var remaining = header.plaintextSize
        var chunkIndex = 0L
        var written = 0L

        RandomAccessFile(encryptedFile, "r").use { raf ->
            raf.seek(HEADER_SIZE.toLong())
            while (remaining > 0L) {
                val plainExpected = minOf(remaining, header.chunkSize.toLong()).toInt()
                val encExpected = plainExpected + GCM_TAG_BYTES
                raf.readFully(encBuffer, 0, encExpected)
                val plain = decryptChunk(key, header.baseNonce, chunkIndex, encBuffer, encExpected)
                output.write(plain)
                written += plain.size
                remaining -= plain.size
                chunkIndex++
            }
        }
        return written
    }

    fun readHeader(encryptedFile: File): VaultHeader {
        RandomAccessFile(encryptedFile, "r").use { raf ->
            require(raf.length() >= HEADER_SIZE) { "Encrypted file header is invalid" }
            val magic = ByteArray(4)
            raf.readFully(magic)
            require(magic.contentEquals(MAGIC)) { "Unsupported vault file format" }
            val version = raf.readByte()
            require(version == FORMAT_VERSION) { "Unsupported vault format version: $version" }
            val chunkSize = raf.readInt()
            require(chunkSize in 4096..(4 * 1024 * 1024)) { "Invalid chunk size: $chunkSize" }
            val plaintextSize = raf.readLong()
            val baseNonce = ByteArray(GCM_IV_BYTES)
            raf.readFully(baseNonce)
            return VaultHeader(chunkSize = chunkSize, plaintextSize = plaintextSize, baseNonce = baseNonce)
        }
    }

    /**
     * Random-access authenticated decryption for range [offset, offset + length).
     * Used directly by Media3 EncryptedVaultDataSource for zero-plaintext-disk seeking.
     */
    fun readDecryptedRange(
        encryptedFile: File,
        header: VaultHeader,
        offset: Long,
        length: Int
    ): ByteArray {
        if (offset >= header.plaintextSize || length <= 0) return ByteArray(0)
        val clampedLength = minOf(length.toLong(), header.plaintextSize - offset).toInt()
        val key = getOrCreateSecretKey(VAULT_KEY_ALIAS)
        val out = ByteArray(clampedLength)
        var outPos = 0
        var curPlainPos = offset

        RandomAccessFile(encryptedFile, "r").use { raf ->
            while (outPos < clampedLength) {
                val chunkIndex = curPlainPos / header.chunkSize
                val offsetInChunk = (curPlainPos % header.chunkSize).toInt()
                val chunkPlainLen = minOf(
                    header.chunkSize.toLong(),
                    header.plaintextSize - (chunkIndex * header.chunkSize)
                ).toInt()
                val chunkEncLen = chunkPlainLen + GCM_TAG_BYTES
                val encChunkOffset = HEADER_SIZE.toLong() + chunkIndex * (header.chunkSize.toLong() + GCM_TAG_BYTES)

                val encBuf = ByteArray(chunkEncLen)
                raf.seek(encChunkOffset)
                raf.readFully(encBuf, 0, chunkEncLen)

                val plainChunk = decryptChunk(key, header.baseNonce, chunkIndex, encBuf, chunkEncLen)
                val copyLen = minOf(chunkPlainLen - offsetInChunk, clampedLength - outPos)
                System.arraycopy(plainChunk, offsetInChunk, out, outPos, copyLen)
                outPos += copyLen
                curPlainPos += copyLen
            }
        }
        return out
    }

    private fun decryptChunk(
        key: SecretKey,
        baseNonce: ByteArray,
        chunkIndex: Long,
        encBuffer: ByteArray,
        encLength: Int
    ): ByteArray {
        val iv = deriveChunkNonce(baseNonce, chunkIndex)
        val cipher = Cipher.getInstance(GCM_TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
        cipher.updateAAD(longToBytes(chunkIndex))
        return cipher.doFinal(encBuffer, 0, encLength)
    }

    private fun deriveChunkNonce(baseNonce: ByteArray, chunkIndex: Long): ByteArray {
        val nonce = baseNonce.copyOf()
        val idxBytes = longToBytes(chunkIndex)
        for (i in 0 until 8) {
            nonce[4 + i] = (nonce[4 + i].toInt() xor idxBytes[i].toInt()).toByte()
        }
        return nonce
    }

    private fun longToBytes(value: Long): ByteArray =
        ByteBuffer.allocate(8).putLong(value).array()

    private fun readFullyChunk(input: InputStream, buffer: ByteArray): Int {
        var total = 0
        while (total < buffer.size) {
            val read = input.read(buffer, total, buffer.size - total)
            if (read == -1) break
            total += read
        }
        return total
    }

    data class VaultHeader(
        val chunkSize: Int,
        val plaintextSize: Long,
        val baseNonce: ByteArray
    )

    companion object {
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val GCM_TRANSFORMATION = "AES/GCM/NoPadding"
        private const val GCM_IV_BYTES = 12
        private const val GCM_TAG_BITS = 128
        private const val GCM_TAG_BYTES = 16
        const val DEFAULT_CHUNK_SIZE = 64 * 1024
        private val MAGIC = byteArrayOf('I'.code.toByte(), 'S'.code.toByte(), 'P'.code.toByte(), 'V'.code.toByte())
        private const val FORMAT_VERSION: Byte = 1
        private const val HEADER_SIZE = 4 + 1 + 4 + 8 + GCM_IV_BYTES // 29 bytes
        const val VAULT_KEY_ALIAS = "ismartplayer_vault_master_key_v1"
        const val CRED_KEY_ALIAS = "ismartplayer_cred_master_key_v1"
    }
}
