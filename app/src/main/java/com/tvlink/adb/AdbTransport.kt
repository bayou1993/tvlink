package com.tvlink.adb

import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbDeviceConnection
import android.hardware.usb.UsbEndpoint
import android.hardware.usb.UsbInterface
import java.io.Closeable
import java.io.DataInputStream
import java.io.IOException
import java.net.Socket

/** ADB 传输抽象：TCP(5555) 与 USB bulk 两种实现。 */
interface AdbTransport : Closeable {
    /** true = readMessage 返回 null 表示「超时」可继续轮询（socket）；false = null 即流结束（USB 5s 静默）。 */
    val timeoutAware: Boolean
    fun write(bytes: ByteArray)
    /** 读满 buf；EOF/超时返回 false。 */
    fun readFully(buf: ByteArray): Boolean
    /** 读一条完整消息；EOF/超时返回 null。 */
    fun readMessage(): AdbMessage?
}

/** 网络传输：阻塞 socket，soTimeout 由连接方设置。 */
class SocketTransport(private val socket: Socket) : AdbTransport {
    private val input = DataInputStream(socket.getInputStream().buffered())
    private val output = socket.getOutputStream()

    override val timeoutAware: Boolean = true

    override fun write(bytes: ByteArray) {
        output.write(bytes)
        output.flush()
    }

    override fun readFully(buf: ByteArray): Boolean {
        var off = 0
        return try {
            while (off < buf.size) {
                val n = input.read(buf, off, buf.size - off)
                if (n < 0) return off == buf.size
                off += n
            }
            true
        } catch (e: IOException) {
            false
        }
    }

    override fun readMessage(): AdbMessage? = AdbProto.readMessage(input)

    override fun close() {
        runCatching { socket.close() }
    }
}

/** USB 传输：adb 接口的 bulk IN/OUT 端点。 */
class UsbTransport(
    private val conn: UsbDeviceConnection,
    private val inEp: UsbEndpoint,
    private val outEp: UsbEndpoint,
) : AdbTransport {

    override val timeoutAware: Boolean = false

    override fun write(bytes: ByteArray) {
        var off = 0
        while (off < bytes.size) {
            val n = conn.bulkTransfer(outEp, bytes, off, bytes.size - off, 5_000)
            if (n <= 0) throw IOException("usb write stalled ($n)")
            off += n
        }
    }

    override fun readFully(buf: ByteArray): Boolean {
        var off = 0
        while (off < buf.size) {
            val n = conn.bulkTransfer(inEp, buf, off, buf.size - off, 5_000)
            if (n <= 0) return false
            off += n
        }
        return true
    }

    override fun readMessage(): AdbMessage? {
        val head = ByteArray(AdbProto.HEADER_LEN)
        if (!readFully(head)) return null
        val bb = java.nio.ByteBuffer.wrap(head).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        bb.int // magic1（宽松）
        val command = bb.int
        val arg0 = bb.int
        val arg1 = bb.int
        val len = bb.int
        bb.int // crc32
        bb.int // magic2
        if (len < 0 || len > AdbProto.MAX_PAYLOAD * 8) return null
        val data = ByteArray(len)
        if (len > 0 && !readFully(data)) return null
        return AdbMessage(command, arg0, arg1, data)
    }

    override fun close() {
        runCatching { conn.close() }
    }

    companion object {
        /**
         * 在设备的接口里找 adb 接口：优先「class=0xFF subclass=0x42」特征，
         * 找不到就退而求其次取第一个有成对 bulk IN/OUT 端点的接口。
         */
        fun open(device: UsbDevice, conn: UsbDeviceConnection): UsbTransport? {
            var fallback: Pair<UsbInterface, Pair<UsbEndpoint, UsbEndpoint>>? = null
            for (i in 0 until device.interfaceCount) {
                val iface = device.getInterface(i)
                var bulkIn: UsbEndpoint? = null
                var bulkOut: UsbEndpoint? = null
                for (e in 0 until iface.endpointCount) {
                    val ep = iface.getEndpoint(e)
                    if (ep.type != UsbConstants.USB_ENDPOINT_XFER_BULK) continue
                    if (ep.direction == UsbConstants.USB_DIR_IN && bulkIn == null) bulkIn = ep
                    if (ep.direction == UsbConstants.USB_DIR_OUT && bulkOut == null) bulkOut = ep
                }
                val pair = bulkIn?.let { bi -> bulkOut?.let { bo -> Pair(bi, bo) } } ?: continue
                val isAdbIface = iface.interfaceClass == 0xFF && iface.interfaceSubclass == 0x42
                if (isAdbIface) {
                    if (!conn.claimInterface(iface, true)) return null
                    return UsbTransport(conn, pair.first, pair.second)
                }
                if (fallback == null) fallback = iface to pair
            }
            val fb = fallback ?: return null
            if (!conn.claimInterface(fb.first, true)) return null
            return UsbTransport(conn, fb.second.first, fb.second.second)
        }
    }
}