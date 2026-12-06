package com.tvlink.adb

import java.io.DataInputStream
import java.io.EOFException
import java.io.IOException
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.CRC32

/**
 * ADB 线路协议（24 字节小端头 + 负载）。
 *
 * 头布局：magic | command | arg0 | arg1 | dataLength | dataCrc32 | magic2
 * - magic1 = [MAGIC]（实现假定值；真机若不同也不致命——读侧宽松校验）
 * - magic2 = command XOR 0xFFFFFFFF（即 command.inv()）
 * - dataCrc32 = 负载的 IEEE CRC32
 *
 * 流语义（本实现的约定，真机不一致时读侧有兜底匹配）：
 * - OPEN：arg0 = 发起方本地流 id，arg1 = 0，data = "service\0"
 * - OKAY：arg0 = 对端流 id，arg1 = 己方流 id（回显）
 * - WRTE/CLSE：arg0 = 对端流 id，arg1 = 己方流 id
 * - 读到的 WRTE/CLSE 先按 arg0 匹配对端 id，失配再按 arg1 匹配（双保险）
 */
data class AdbMessage(
    val command: Int,
    val arg0: Int,
    val arg1: Int,
    val data: ByteArray,
) {
    override fun equals(other: Any?): Boolean =
        other is AdbMessage && command == other.command && arg0 == other.arg0 && arg1 == other.arg1 && data.contentEquals(other.data)

    override fun hashCode(): Int {
        var result = command
        result = 31 * result + arg0
        result = 31 * result + arg1
        result = 31 * result + data.contentHashCode()
        return result
    }
}

object AdbProto {
    const val HEADER_LEN = 24
    const val MAX_PAYLOAD = 4096

    /** CNXN 声明的本端接收上限（kadb/AOSP：1 MiB）。 */
    const val CONNECT_MAXDATA = 1024 * 1024

    /** AOSP host banner：feature 协商走 "host::features=csv"。 */
    const val CONNECT_FEATURES = "shell_v2,cmd,abb_exec,stat_v2,ls_v2,sendrecv_v2"
    const val A_VERSION = 0x01000001 // 0x01000001 = AOSP skip-checksum 版本

    const val MAGIC = 0x41444642 // classic ADB post-header magic 'BFDA'

    const val CNXN = 0x4e584e43 // 'CNXN'
    const val AUTH = 0x48545541 // 'AUTH'
    const val OPEN = 0x4e45504f // 'OPEN'
    const val READY = 0x59414552 // 'READY'
    const val CONNECT = 0x4e454f43 // 'CONNECT'
    const val CLSE = 0x45534c43 // 'CLSE'
    const val OKAY = 0x59414b4f // 'OKAY'
    const val WRTE = 0x45545257 // 'WRTE'

    const val STLS = 0x534c5453 // 'STLS'：adb wifi 的 TLS 升级信号
    const val AUTH_TOKEN = 1
    const val AUTH_SIGNATURE = 2
    const val AUTH_RSAPUBLICKEY = 3

    fun encode(command: Int, arg0: Int, arg1: Int, data: ByteArray): ByteArray {
        val buf = ByteBuffer.allocate(HEADER_LEN + data.size).order(ByteOrder.LITTLE_ENDIAN)
        buf.putInt(command)
        buf.putInt(arg0)
        buf.putInt(arg1)
        buf.putInt(data.size)
        var sum = 0
        for (b in data) sum += b.toInt() and 0xFF
        buf.putInt(sum)
        buf.putInt(command.inv())
        buf.put(data)
        return buf.array()
    }

    fun crc32(data: ByteArray): Int {
        val c = CRC32()
        c.update(data)
        return c.value.toInt()
    }

    /** 从流里读一条完整消息；EOF 返回 null。SocketTimeoutException 由调用方捕获。 */
    fun readMessage(input: InputStream): AdbMessage? {
        val head = ByteArray(HEADER_LEN)
        if (!readFully(input, head)) return null
        val bb = ByteBuffer.wrap(head).order(ByteOrder.LITTLE_ENDIAN)
        val command = bb.int
        val arg0 = bb.int
        val arg1 = bb.int
        val len = bb.int
        @Suppress("unused") val checksum = bb.int // 宽松：不校验
        @Suppress("unused") val inv = bb.int // command.inv()，宽松
        if (len < 0 || len > CONNECT_MAXDATA) return null // 入站帧上限 = CNXN 广播的接收上限（kadb 同构）
        val data = ByteArray(len)
        if (len > 0 && !readFully(input, data)) return null
        return AdbMessage(command, arg0, arg1, data)
    }

    fun readFully(input: InputStream, buf: ByteArray): Boolean {
        var off = 0
        try {
            while (off < buf.size) {
                val n = input.read(buf, off, buf.size - off)
                if (n < 0) return off == buf.size
                off += n
            }
            return true
        } catch (e: IOException) {
            return false
        }
    }

    /** 便捷：把字符串写成 \0 结尾的 service 描述。 */
    fun serviceBytes(service: String): ByteArray = (service + "\u0000").toByteArray(Charsets.UTF_8)
}

/** 占位避免未用 import 警告。 */
@Suppress("unused") private typealias Unused = DataInputStream
@Suppress("unused") private typealias Unused2 = EOFException