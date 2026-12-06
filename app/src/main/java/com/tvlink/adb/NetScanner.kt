package com.tvlink.adb

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket

/**
 * 局域网发现：
 * 1. 并发 TCP 探测 /24:5555（350ms 连接 + 发 CNXN 等首包，模拟 adb 握手第一步）；
 * 2. SSDP M-SEARCH 拿品牌线索（老电视大多不回，属 best-effort）。
 */
object NetScanner {

    /** 探测一批主机，命中的逐个回调（边发现边刷新 UI），返回全部命中 IP。 */
    suspend fun probeSubnet(
        hosts: List<String>,
        port: Int = 5555,
        concurrency: Int = 48,
        onFound: (String) -> Unit,
    ): List<String> = coroutineScope {
        val sem = Semaphore(concurrency)
        hosts
            .map { host ->
                async(Dispatchers.IO) {
                    sem.withPermit { probeOne(host, port) }
                }
            }
            .awaitAll()
            .filterNotNull()
            .also { found -> found.forEach(onFound) }
    }

    private suspend fun probeOne(ip: String, port: Int): String? = withContext(Dispatchers.IO) {
        runCatching {
            Socket().use { s ->
                s.connect(InetSocketAddress(ip, port), 350)
                s.soTimeout = 450
                val versionBytes = java.nio.ByteBuffer.allocate(4).order(java.nio.ByteOrder.LITTLE_ENDIAN).putInt(AdbProto.A_VERSION).array()
                s.outputStream.write(AdbProto.encode(AdbProto.CNXN, 0, AdbProto.MAX_PAYLOAD, versionBytes + AdbProto.serviceBytes("host::tvlink-scanner")))
                s.outputStream.flush()
                // 期望对端回 CNXN/AUTH/CONNECT 任一 24 字节头
                val head = ByteArray(AdbProto.HEADER_LEN)
                var off = 0
                while (off < head.size) {
                    val n = s.inputStream.read(head, off, head.size - off)
                    if (n < 0) break
                    off += n
                }
                off == head.size
            }
        }.getOrNull()?.let { ip }
    }

    /**
     * SSDP：M-SEARCH → 收集 2.5s 内的响应，按 Server/USN 头猜品牌。
     * 返回 ip → 品牌关键词。
     */
    suspend fun ssdpBrands(timeoutMs: Long = 2_500): Map<String, String> = withContext(Dispatchers.IO) {
        runCatching {
            val out = HashMap<String, String>()
            DatagramSocket().use { socket ->
                socket.reuseAddress = true
                socket.broadcast = true
                socket.soTimeout = 600
                val msg = ("M-SEARCH * HTTP/1.1\r\n" +
                    "HOST: 239.255.255.250:1900\r\n" +
                    "MAN: \"ssdp:discover\"\r\n" +
                    "MX: 2\r\n" +
                    "ST: ssdp:all\r\n\r\n").toByteArray(Charsets.US_ASCII)
                socket.send(DatagramPacket(msg, msg.size, InetAddress.getByName("239.255.255.250"), 1900))
                val deadline = System.currentTimeMillis() + timeoutMs
                val buf = ByteArray(1400)
                while (System.currentTimeMillis() < deadline) {
                    val dp = DatagramPacket(buf, buf.size)
                    try {
                        socket.receive(dp)
                    } catch (e: java.net.SocketTimeoutException) {
                        break
                    }
                    val text = String(dp.data, dp.offset, dp.length, Charsets.ISO_8859_1)
                    val ip = dp.address.hostAddress ?: continue
                    val serverLine = text.lineSequence().firstOrNull { it.startsWith("SERVER:", true) } ?: continue
                    val hint = brandFromServerHeader(serverLine.substringAfter(':'))
                    if (hint != null) out[ip] = hint
                }
            }
            out
        }.getOrDefault(emptyMap())
    }

    private fun brandFromServerHeader(value: String): String? {
        val v = value.lowercase()
        return when {
            "bravia" in v || "sony" in v -> "索尼"
            "hisense" in v -> "海信"
            "changhong" in v -> "长虹"
            "tcl" in v || "thunder" in v || "雷鸟" in v -> "TCL"
            "skyworth" in v || "coocaa" in v -> "创维"
            "xiaomi" in v || "mi box" in v || "miui" in v -> "小米"
            "dangbei" in v || "当贝" in v -> "当贝"
            "huawei" in v || "honor" in v -> "华为"
            "androidtv" in v || "android tv" in v -> "AndroidTV"
            else -> null
        }
    }
}