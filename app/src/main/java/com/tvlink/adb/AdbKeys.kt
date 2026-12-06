package com.tvlink.adb

import android.content.Context
import android.util.Base64
import java.io.File
import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.PrivateKey
import java.security.PublicKey
import java.security.Signature
import java.security.spec.PKCS8EncodedKeySpec
import java.security.spec.X509EncodedKeySpec

/**
 * ADB RSA 密钥对：filesDir/adb/adbkey(.pub)，首次连接电视时生成并持久化。
 * 电视授权弹窗认的就是这把公钥——重装 TVLink 后同一台电视不用再授权（只要文件还在）。
 *
 * 签名算法先试 SHA1withRSA（经典 adb），握手被拒时由 [AdbSession] 切 SHA256withRSA 重试。
 */
object AdbKeys {

    data class KeypairFile(val privateKey: PrivateKey, val publicKey: PublicKey)

    fun loadOrCreate(context: Context): KeypairFile {
        val dir = File(context.applicationContext.filesDir, "adb").apply { mkdirs() }
        val privFile = File(dir, "adbkey")
        val pubFile = File(dir, "adbkey.pub")
        val kf = KeyFactory.getInstance("RSA")
        if (privFile.exists() && pubFile.exists()) {
            runCatching {
                val priv = kf.generatePrivate(PKCS8EncodedKeySpec(privFile.readBytes()))
                val pub = kf.generatePublic(X509EncodedKeySpec(Base64.decode(pubFile.readText().trim(), Base64.NO_WRAP)))
                return KeypairFile(priv, pub)
            }
        }
        val kpg = KeyPairGenerator.getInstance("RSA")
        kpg.initialize(2048)
        val kp = kpg.generateKeyPair()
        pubFile.writeText(Base64.encodeToString(kp.public.encoded, Base64.NO_WRAP).trim() + "\n")
        privFile.writeBytes(kp.private.encoded)
        return KeypairFile(kp.private, kp.public)
    }

    /** 用指定算法签名（SHA1withRSA / SHA256withRSA）。 */
    fun sign(priv: PrivateKey, data: ByteArray, algorithm: String = "SHA1withRSA"): ByteArray {
        val sig = Signature.getInstance(algorithm)
        sig.initSign(priv)
        sig.update(data)
        return sig.sign()
    }

    /** 解析对端公钥（X509 DER）。 */
    fun parsePublicKey(der: ByteArray): PublicKey =
        KeyFactory.getInstance("RSA").generatePublic(X509EncodedKeySpec(der))

    /** 验证对端签名（AUTH_SIGNATURE 时用）。 */
    fun verify(pub: PublicKey, data: ByteArray, signature: ByteArray, algorithm: String = "SHA1withRSA"): Boolean =
        runCatching {
            val sig = Signature.getInstance(algorithm)
            sig.initVerify(pub)
            sig.update(data)
            sig.verify(signature)
        }.getOrDefault(false)
}