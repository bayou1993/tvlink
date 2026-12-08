package com.tvtools.app.ui.labs

import com.jcraft.jsch.HostKeyRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SftpHostKeyTest {
    private val endpoint = sftpHostKeyAlias("files.example.test", 22)
    private val fingerprint = "SHA256:LPJNul+wow4m6DsqxbninhsWHlwfp0JecwQzYpOLmCQ"
    private val pinnedKey = "hello".encodeToByteArray()

    @Test
    fun onlyPinnedKeyForExactEndpointIsAccepted() {
        val repository = SftpHostKey(endpoint, fingerprint)

        assertEquals(HostKeyRepository.OK, repository.check(endpoint, pinnedKey))
        assertEquals(HostKeyRepository.CHANGED, repository.check(endpoint, "changed".encodeToByteArray()))
        assertEquals(
            HostKeyRepository.CHANGED,
            repository.check(sftpHostKeyAlias("files.example.test", 2222), pinnedKey),
        )
        assertEquals(
            HostKeyRepository.CHANGED,
            repository.check(sftpHostKeyAlias("other.example.test", 22), pinnedKey),
        )
        assertEquals(HostKeyRepository.OK, repository.check(endpoint, pinnedKey))
    }

    @Test
    fun validatesSha256FingerprintFormatWithoutChangingCase() {
        assertEquals(fingerprint, normalizeSftpFingerprint("  ${fingerprint}=\n"))
        assertEquals(fingerprint, normalizeSftpFingerprint(fingerprint))
        assertNull(normalizeSftpFingerprint("MD5:99:88:77"))
        assertNull(normalizeSftpFingerprint(fingerprint.substringBeforeLast(':')))
        assertNull(normalizeSftpFingerprint("$fingerprint=="))
    }

    @Test
    fun aliasNormalizesDnsCaseAndKeepsIpv6ScopeIdentifiersDistinct() {
        assertEquals(endpoint, sftpHostKeyAlias("FILES.Example.Test", 22))
        assertNotEquals(sftpHostKeyAlias("fe80::1%Ethernet", 22), sftpHostKeyAlias("fe80::1%ethernet", 22))
    }

    @Test
    fun rejectsPathsButPreservesValidDisplayNames() {
        assertFalse(isSftpFileName(""))
        assertFalse(isSftpFileName("."))
        assertFalse(isSftpFileName(".."))
        assertFalse(isSftpFileName("../../session"))
        assertFalse(isSftpFileName("music\u0000.mp3"))
        assertTrue(isSftpFileName("album 05?.mp3"))
    }

    @Test
    fun escapesSftpGlobCharactersInLiteralEntries() {
        assertEquals("/albums/05\\?/track\\*\\\\.mp3", literalSftpPath("/albums/05?/track*\\.mp3"))
    }
}
