package com.tvtools.app.adb

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.sun.security.x509.AlgorithmId
import android.sun.security.x509.CertificateAlgorithmId
import android.sun.security.x509.CertificateExtensions
import android.sun.security.x509.CertificateIssuerName
import android.sun.security.x509.CertificateSerialNumber
import android.sun.security.x509.CertificateSubjectName
import android.sun.security.x509.CertificateValidity
import android.sun.security.x509.CertificateVersion
import android.sun.security.x509.CertificateX509Key
import android.sun.security.x509.KeyIdentifier
import android.sun.security.x509.PrivateKeyUsageExtension
import android.sun.security.x509.SubjectKeyIdentifierExtension
import android.sun.security.x509.X500Name
import android.sun.security.x509.X509CertImpl
import android.sun.security.x509.X509CertInfo
import androidx.core.util.AtomicFile
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.nio.ByteBuffer
import java.security.GeneralSecurityException
import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.cert.Certificate
import java.security.cert.CertificateFactory
import java.security.interfaces.RSAPrivateCrtKey
import java.security.interfaces.RSAPublicKey
import java.security.spec.PKCS8EncodedKeySpec
import java.util.Date
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

internal class AdbIdentityUnavailableException(cause: Exception) :
    IOException("Unable to load the ADB identity", cause)

/**
 * Keeps the ADB identity encrypted at rest. libadb requires a software RSA key for its
 * legacy signing operation, and the connection manager clones that key for each connection.
 */
class AdbKeyStore internal constructor(keyDir: File, private val keyAlias: String) {
    constructor(context: Context) : this(File(context.filesDir, "adbkeys"), "tvtools_adb_identity_aes_v1")

    // Replace the original private-key file atomically so migration leaves no plaintext copy.
    private val identityFile = AtomicFile(File(keyDir, "adb_key.pk8"))
    private val legacyCertFile = File(keyDir, "adb_cert.der")

    val keyPair: KeyPair
    val certificate: Certificate

    init {
        val identity = try {
            synchronized(storeLock) { loadOrCreate() }
        } catch (failure: Exception) {
            throw AdbIdentityUnavailableException(failure)
        }
        keyPair = identity.first
        certificate = identity.second
    }

    /** SHA-256 of the certificate's public key, as uppercase colon-separated hex. */
    internal fun fingerprint(): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(certificate.publicKey.encoded)
        val hex = "0123456789ABCDEF"
        return digest.joinToString(":") { byte ->
            val value = byte.toInt() and 0xFF
            "${hex[value ushr 4]}${hex[value and 0x0F]}"
        }
    }

    private fun loadOrCreate(): Pair<KeyPair, Certificate> {
        val store = KeyStore.getInstance(ANDROID_KEY_STORE).apply { load(null) }
        val bytes = readStoredIdentity()
        try {
            if (bytes == null) {
                // A restored legacy certificate is public and cannot authorize ADB on its own.
                // If a wrapping key still exists, preserve the potentially recoverable identity state.
                check(!store.containsAlias(keyAlias)) { "ADB identity is missing" }
                // Write a durable marker before creating the wrapping key. If first-run creation
                // is interrupted, the next attempt can resume without treating it as data loss.
                writeStoredIdentity(INITIALIZING)
            } else if (bytes.startsWithEnvelopeHeader()) {
                val key = wrappingKey(store) ?: throw GeneralSecurityException("ADB wrapping key is missing")
                return readEnvelope(bytes, key)
            }

            val initializing = bytes == null || bytes.contentEquals(INITIALIZING)
            val identity = if (initializing) {
                generate()
            } else {
                checkNotNull(bytes)
                val legacyCertificate = legacyCertFile.inputStream().use { input ->
                    CertificateFactory.getInstance("X.509").generateCertificate(input)
                }
                decodeIdentity(bytes, legacyCertificate)
            }
            val key = wrappingKey(store) ?: createWrappingKey()
            val envelope = createEnvelope(identity, key)
            // Check that Android Keystore can decrypt before replacing the old private key.
            return readEnvelope(envelope, key).also { writeStoredIdentity(envelope) }
        } finally {
            bytes?.fill(0)
        }
    }

    private fun wrappingKey(store: KeyStore): SecretKey? {
        val key = store.getKey(keyAlias, null) ?: return null
        return key as? SecretKey ?: throw GeneralSecurityException("Invalid ADB wrapping key")
    }

    private fun createWrappingKey(): SecretKey = KeyGenerator.getInstance(
        KeyProperties.KEY_ALGORITHM_AES,
        ANDROID_KEY_STORE,
    ).apply {
        init(KeyGenParameterSpec.Builder(keyAlias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build())
    }.generateKey()

    private fun createEnvelope(identity: Pair<KeyPair, Certificate>, key: SecretKey): ByteArray {
        val privateBytes = identity.first.private.encoded
        try {
            val certBytes = identity.second.encoded
            val payload = ByteBuffer.allocate(Int.SIZE_BYTES + privateBytes.size + certBytes.size)
                .putInt(privateBytes.size).put(privateBytes).put(certBytes).array()
            try {
                val cipher = Cipher.getInstance(ENCRYPTION_TRANSFORMATION)
                cipher.init(Cipher.ENCRYPT_MODE, key)
                check(cipher.iv.size == GCM_IV_BYTES) { "Unexpected ADB wrapping IV size" }
                cipher.updateAAD(ENVELOPE_HEADER)
                return ENVELOPE_HEADER + cipher.iv + cipher.doFinal(payload)
            } finally {
                payload.fill(0)
            }
        } finally {
            privateBytes.fill(0)
        }
    }

    private fun readEnvelope(bytes: ByteArray, key: SecretKey): Pair<KeyPair, Certificate> {
        val cipherStart = ENVELOPE_HEADER.size + GCM_IV_BYTES
        check(bytes.size > cipherStart + GCM_TAG_BITS / Byte.SIZE_BITS) { "Incomplete ADB identity envelope" }
        val cipher = Cipher.getInstance(ENCRYPTION_TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, bytes, ENVELOPE_HEADER.size, GCM_IV_BYTES))
        cipher.updateAAD(ENVELOPE_HEADER)
        val plaintext = cipher.doFinal(bytes, cipherStart, bytes.size - cipherStart)
        try {
            val payload = ByteBuffer.wrap(plaintext)
            val keyLength = payload.int
            check(keyLength in 1 until payload.remaining()) { "Invalid ADB private key length" }
            val cert = CertificateFactory.getInstance("X.509").generateCertificate(
                plaintext.inputStream(Int.SIZE_BYTES + keyLength, payload.remaining() - keyLength),
            )
            val privateBytes = ByteArray(keyLength).also { payload.get(it) }
            try {
                return decodeIdentity(privateBytes, cert)
            } finally {
                privateBytes.fill(0)
            }
        } finally {
            plaintext.fill(0)
        }
    }

    private fun decodeIdentity(bytes: ByteArray, certificate: Certificate): Pair<KeyPair, Certificate> {
        val privateKey = KeyFactory.getInstance("RSA").generatePrivate(PKCS8EncodedKeySpec(bytes)) as java.security.interfaces.RSAPrivateKey
        val publicKey = certificate.publicKey as RSAPublicKey
        check(privateKey.modulus == publicKey.modulus) {
            "ADB private key and certificate do not match"
        }
        return KeyPair(publicKey, privateKey) to certificate
    }

    private fun readStoredIdentity(): ByteArray? = try {
        identityFile.openRead().use { input ->
            check(input.channel.size() in 1L..MAX_IDENTITY_BYTES) { "Invalid ADB identity file size" }
            input.readBytes()
        }
    } catch (failure: FileNotFoundException) {
        val base = identityFile.baseFile
        if (base.exists() || File("${base.path}.bak").exists()) throw failure
        null
    }

    private fun writeStoredIdentity(bytes: ByteArray) {
        val output = identityFile.startWrite()
        try {
            output.write(bytes)
            output.fd.sync()
        } catch (failure: Exception) {
            identityFile.failWrite(output)
            throw failure
        }
        identityFile.finishWrite(output)
        val written = readStoredIdentity() ?: throw IOException("ADB identity write did not complete")
        try {
            check(written.contentEquals(bytes)) { "ADB identity write did not complete" }
        } finally {
            written.fill(0)
        }
    }

    private fun generate(): Pair<KeyPair, Certificate> {
        val keyPairGenerator = KeyPairGenerator.getInstance("RSA")
        val random = SecureRandom()
        keyPairGenerator.initialize(2048, random)
        val kp = keyPairGenerator.generateKeyPair()

        val algorithmName = "SHA512withRSA"
        val expiryDate = System.currentTimeMillis() + 30L * 365 * 24 * 60 * 60 * 1000

        val extensions = CertificateExtensions()
        extensions.set(
            "SubjectKeyIdentifier",
            SubjectKeyIdentifierExtension(KeyIdentifier(kp.public).identifier)
        )
        val x500Name = X500Name("CN=TV Tools")
        val notBefore = Date()
        val notAfter = Date(expiryDate)
        extensions.set("PrivateKeyUsage", PrivateKeyUsageExtension(notBefore, notAfter))
        val validity = CertificateValidity(notBefore, notAfter)

        val info = X509CertInfo()
        info.set("version", CertificateVersion(2))
        info.set("serialNumber", CertificateSerialNumber(random.nextInt(Int.MAX_VALUE - 1) + 1))
        info.set("algorithmID", CertificateAlgorithmId(AlgorithmId.get(algorithmName)))
        info.set("subject", CertificateSubjectName(x500Name))
        info.set("key", CertificateX509Key(kp.public))
        info.set("validity", validity)
        info.set("issuer", CertificateIssuerName(x500Name))
        info.set("extensions", extensions)

        val cert = X509CertImpl(info)
        cert.sign(kp.private, algorithmName)

        return KeyPair(kp.public, kp.private) to cert
    }

    private fun ByteArray.startsWithEnvelopeHeader(): Boolean =
        size >= ENVELOPE_HEADER.size && ENVELOPE_HEADER.indices.all { this[it] == ENVELOPE_HEADER[it] }

    private companion object {
        val storeLock = Any()
        val ENVELOPE_HEADER = "TVTOOLS-ADB\u0000\u0001".encodeToByteArray()
        val INITIALIZING = "TVTOOLS-ADB-INITIALIZING".encodeToByteArray()
        const val ANDROID_KEY_STORE = "AndroidKeyStore"
        const val ENCRYPTION_TRANSFORMATION = "AES/GCM/NoPadding"
        const val GCM_IV_BYTES = 12
        const val GCM_TAG_BITS = 128
        const val MAX_IDENTITY_BYTES = 16_384L
    }
}
