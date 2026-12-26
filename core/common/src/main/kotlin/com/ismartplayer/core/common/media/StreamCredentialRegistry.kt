package com.ismartplayer.core.common.media

import java.net.URI
import java.util.concurrent.ConcurrentHashMap

/**
 * Process-local credential lookup map populated from EncryptedCredentialStore prior to playback
 * or downloading. Keyed by normalized URL or host so Basic/SMB/FTP auth is never leaked to
 * unrelated third-party hosts.
 */
object StreamCredentialRegistry {
    private val map = ConcurrentHashMap<String, Pair<String, String>>()

    fun register(uriOrHost: String, username: String, password: String) {
        map[uriOrHost] = username to password
        runCatching {
            val host = URI(uriOrHost).host
            if (!host.isNullOrBlank()) map[host] = username to password
        }
    }

    fun resolve(uriString: String): Pair<String, String>? {
        map[uriString]?.let { return it }
        return runCatching {
            val uri = URI(uriString)
            uri.host?.let { host -> map[host]?.let { return it } }
            val userInfo = uri.userInfo
            if (!userInfo.isNullOrBlank()) {
                val user = userInfo.substringBefore(':')
                val pass = userInfo.substringAfter(':', "")
                return user to pass
            }
            null
        }.getOrNull()
    }

    fun clear() {
        map.clear()
    }
}
