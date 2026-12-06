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

    /** adb 线上公钥格式：524 字节（words|n0inv|N-LE|RR-LE|e）+ 名字，adbd 弹窗认这个。 */
    fun adbPublicKeyWire(pub: java.security.PublicKey): ByteArray {
        val rsa = pub as java.security.interfaces.RSAPublicKey
        val n = rsa.modulus
        val r32 = java.math.BigInteger.ONE.shiftLeft(32)
        var n0inv = n.mod(r32).modInverse(r32)
        n0inv = r32.subtract(n0inv)
        val rr = java.math.BigInteger.ONE.shiftLeft(2048).modPow(java.math.BigInteger.valueOf(2), n)
        val name = " TVLink\u0000".toByteArray(Charsets.UTF_8)
        val buf = java.nio.ByteBuffer.allocate(524 + name.size).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        buf.putInt(64)
        buf.putInt(n0inv.toInt())
        buf.put(le(256, n))
        buf.put(le(256, rr))
        buf.putInt(rsa.publicExponent.toInt())
        buf.put(name)
        return buf.array()
    }

    private fun le(size: Int, v: java.math.BigInteger): ByteArray {
        val be = v.toByteArray() // 大端（可能带符号位 0x00）
        val out = ByteArray(size)
        val src = if (be.size > size) be.copyOfRange(be.size - size, be.size) else be
        // 反转大端 → 小端
        for (i in src.indices) out[i] = src[src.size - 1 - i]
        return out
    }

    /**
     * AUTH_RSAPUBLICKEY 的线上 payload：base64(wire 结构) + 空格 + 名字 + NUL
     * —— 即 adbkey.pub 的行格式。adbd/AdbDebuggingManager 按 base64 文本解析；
     * 直接塞 524 字节二进制会被解成坏条目（日志里的 "Invalid base64 key @"），
     * 电视存不住 key → 每次连接都弹窗。参考 APP（TV_Tools）用的就是这个格式。
     */
    fun adbPublicKeyAuthPayload(pub: PublicKey): ByteArray {
        val b64 = Base64.encodeToString(adbPublicKeyWire(pub), Base64.NO_WRAP).trim()
        val name = " TVLink\u0000".toByteArray(Charsets.UTF_8)
        return b64.toByteArray(Charsets.US_ASCII) + name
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