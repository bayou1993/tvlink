package com.tvtools.app.adb

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.security.KeyStore
import java.util.UUID
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AdbKeyStoreTest {
    @get:Rule
    val files = TemporaryFolder(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir)

    private val aliases = mutableListOf<String>()

    @After
    fun removeTestKeys() {
        val store = androidKeyStore()
        aliases.forEach(store::deleteEntry)
    }

    @Test
    fun migratingAnExistingIdentityKeepsItsKeyAndCertificate() {
        val existing = AdbKeyStore(files.newFolder(), testAlias())
        val legacyFolder = files.newFolder()
        val privateFile = File(legacyFolder, "adb_key.pk8")
        val privateBytes = existing.keyPair.private.encoded
        try {
            privateFile.writeBytes(privateBytes)
            File(legacyFolder, "adb_cert.der").writeBytes(existing.certificate.encoded)
            val alias = testAlias()
            val migrated = AdbKeyStore(legacyFolder, alias)
            val reopened = AdbKeyStore(legacyFolder, alias)

            assertSameIdentity(existing, migrated)
            assertSameIdentity(existing, reopened)
            assertFalse("Plaintext ADB key remains on disk", privateFile.readBytes().contentEquals(privateBytes))
            assertTrue("Wrapping key must stay in Android Keystore", androidKeyStore().getKey(alias, null).encoded == null)
        } finally {
            privateBytes.fill(0)
        }
    }

    @Test
    fun aRestoredCertificateWithoutAnyPrivateKeyDoesNotBlockConnecting() {
        val old = AdbKeyStore(files.newFolder(), testAlias())
        val restored = files.newFolder()
        val orphan = File(restored, "adb_cert.der").apply { writeBytes(old.certificate.encoded) }
        val alias = testAlias()

        val created = AdbKeyStore(restored, alias)

        assertFalse("Old certificate was reused without its private key", old.certificate == created.certificate)
        assertSameIdentity(created, AdbKeyStore(restored, alias))
        assertArrayEquals(old.certificate.encoded, orphan.readBytes())
    }

    @Test
    fun damagedCiphertextDoesNotRegenerateTheIdentity() {
        val folder = files.newFolder()
        val alias = testAlias()
        AdbKeyStore(folder, alias)
        val privateFile = File(folder, "adb_key.pk8")
        val damaged = privateFile.readBytes().apply { this[lastIndex] = (last().toInt() xor 1).toByte() }
        privateFile.writeBytes(damaged)

        assertThrows(AdbIdentityUnavailableException::class.java) { AdbKeyStore(folder, alias) }
        assertTrue(privateFile.readBytes().contentEquals(damaged))
    }

    @Test
    fun missingWrappingKeyDoesNotRegenerateTheIdentity() {
        val folder = files.newFolder()
        val alias = testAlias()
        AdbKeyStore(folder, alias)
        val privateFile = File(folder, "adb_key.pk8")
        val protectedBytes = privateFile.readBytes()
        androidKeyStore().deleteEntry(alias)

        assertThrows(AdbIdentityUnavailableException::class.java) { AdbKeyStore(folder, alias) }
        assertFalse(androidKeyStore().containsAlias(alias))
        assertTrue(privateFile.readBytes().contentEquals(protectedBytes))
    }

    private fun assertSameIdentity(expected: AdbKeyStore, actual: AdbKeyStore) {
        assertArrayEquals(expected.certificate.encoded, actual.certificate.encoded)
        val expectedBytes = expected.keyPair.private.encoded
        val actualBytes = actual.keyPair.private.encoded
        try {
            assertTrue("Private identity changed", expectedBytes.contentEquals(actualBytes))
        } finally {
            expectedBytes.fill(0)
            actualBytes.fill(0)
        }
    }

    private fun testAlias(): String = "tvtools_instrumentation_${UUID.randomUUID()}".also(aliases::add)

    private fun androidKeyStore(): KeyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
}
