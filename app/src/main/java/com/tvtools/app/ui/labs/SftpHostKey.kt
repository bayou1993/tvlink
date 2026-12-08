package com.tvtools.app.ui.labs

import com.jcraft.jsch.HostKey
import com.jcraft.jsch.HostKeyRepository
import com.jcraft.jsch.UserInfo
import java.security.MessageDigest
import java.util.Base64
import java.util.Locale

private val openSshFingerprint = Regex("SHA256:[A-Za-z0-9+/]{43}")

internal fun normalizeSftpFingerprint(value: String): String? =
    value.trim().removeSuffix("=").takeIf(openSshFingerprint::matches)

internal fun sftpHostKeyAlias(host: String, port: Int): String {
    val normalizedHost = if (':' in host) host else host.lowercase(Locale.ROOT)
    return "[$normalizedHost]:$port"
}

/** Used with StrictHostKeyChecking=yes for one endpoint and one verified pin. */
internal class SftpHostKey(
    private val endpoint: String,
    private val fingerprint: String,
) : HostKeyRepository {
    override fun check(host: String, key: ByteArray): Int {
        val hash = MessageDigest.getInstance("SHA-256").digest(key)
        val presented = "SHA256:${Base64.getEncoder().withoutPadding().encodeToString(hash)}"
        return if (host == endpoint && presented == fingerprint) {
            HostKeyRepository.OK
        } else {
            HostKeyRepository.CHANGED
        }
    }

    // JSch's strict policy never adds or removes a pin, including during key exchange.
    override fun add(hostKey: HostKey, userInfo: UserInfo?) = Unit
    override fun remove(host: String, type: String?) = Unit
    override fun remove(host: String, type: String?, key: ByteArray?) = Unit
    override fun getKnownHostsRepositoryID(): String? = null
    override fun getHostKey(): Array<HostKey> = emptyArray()
    override fun getHostKey(host: String?, type: String?): Array<HostKey> = emptyArray()
}

internal fun isSftpFileName(name: String): Boolean =
    name.isNotEmpty() && name != "." && name != ".." && '/' !in name && '\u0000' !in name

// JSch's list and download methods accept glob expressions.
internal fun literalSftpPath(path: String): String = buildString {
    path.forEach { character ->
        if (character == '\\' || character == '?' || character == '*') append('\\')
        append(character)
    }
}
