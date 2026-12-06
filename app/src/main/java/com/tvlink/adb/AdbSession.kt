package com.tvlink.adb

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.File
import java.io.FileInputStream
import java.net.SocketTimeoutException

/**
 * 一条 ADB 连接（TCP 5555 或 USB）：握手（CNXN/AUTH）、shell、sync push/pull。
 *
 * 所有线路读写都在 [Mutex] 下串行；调用方在 IO 线程里跑（withContext 已包好）。
 *
 * 握手约定（见 AdbProtocol 注释）：
 * - 我方先发 CNXN；对端可能回 AUTH(RSAPUBLICKEY) 或直接 CONNECT。
 * - AUTH(TOKEN) → 回 AUTH(RSAPUBLICKEY)；之后 AUTH(SIGNATURE?) 按轮次回签名。
 * - 签名算法 SHA1withRSA 起手，被拒（再次 TOKEN）自动切 SHA256withRSA 重试。
 * - 9s 内没等到 CONNECT：发过签名 → UNAUTHORIZED（电视弹 RSA 窗），否则 FAILED。
 */
class AdbSession(
    device: TvDevice,
    private val transport: AdbTransport,
    private val keys: AdbKeys.KeypairFile,
) : Closeable {
    /** 握手完成后由仓库补齐品牌/型号（label/brand/model/androidVersion）。 */
    var device: TvDevice = device

    enum class HandshakeResult { CONNECTED, UNAUTHORIZED, FAILED }

    private class StreamState(val ourId: Int) {
        var peerId: Int = 0
        val buffer: ByteArrayOutputStream = ByteArrayOutputStream()
        var closed: Boolean = false
    }

    private val streams = HashMap<Int, StreamState>()
    private var localIdSeq = 1

    private var sigAlgo = "SHA1withRSA"

    // ═══════════════════════ 握手 ═══════════════════════

    suspend fun handshake(): HandshakeResult = withContext(Dispatchers.IO) {
        val deadline = System.currentTimeMillis() + 9_000
        var sentCnxn = false
        var sentPubKey = false
        var sentSig = false
        var authRounds = 0
        while (System.currentTimeMillis() < deadline) {
            if (!sentCnxn) {
                val versionBytes = java.nio.ByteBuffer.allocate(4).order(java.nio.ByteOrder.LITTLE_ENDIAN).putInt(AdbProto.A_VERSION).array()
                transport.write(AdbProto.encode(AdbProto.CNXN, 0, AdbProto.MAX_PAYLOAD, versionBytes + AdbProto.serviceBytes("host::tvlink")))
                sentCnxn = true
            }
            val m = transport.readMessage() ?: if (transport.timeoutAware) continue else break
            when (m.command) {
                AdbProto.AUTH -> {
                    authRounds++
                    when (m.arg0) {
                        AdbProto.AUTH_RSAPUBLICKEY -> {
                            sentPubKey = true
                            sendSignature(m.data)
                        }
                        AdbProto.AUTH_TOKEN -> {
                            if (!sentPubKey) {
                                transport.write(AdbProto.encode(AdbProto.AUTH, 0, AdbProto.AUTH_RSAPUBLICKEY, keys.publicKey.encoded))
                                sentPubKey = true
                            } else {
                                // 对端不要我们的公钥却继续要 token → 换签名算法重试
                                if (sigAlgo == "SHA1withRSA") sigAlgo = "SHA256withRSA"
                                sendSignature(m.data)
                            }
                        }
                        AdbProto.AUTH_SIGNATURE -> { /* 对端签名，忽略，等 CONNECT */ }
                    }
                }
                AdbProto.CNXN -> { /* 对端 CNXN：已回过，继续等 CONNECT */ }
                AdbProto.CONNECT -> return@withContext HandshakeResult.CONNECTED
                AdbProto.CLSE -> return@withContext if (sentSig || sentPubKey) HandshakeResult.UNAUTHORIZED else HandshakeResult.FAILED
                AdbProto.READY -> { /* 忽略 */ }
                else -> { /* 忽略 */ }
            }
        }
        if (sentSig || sentPubKey) HandshakeResult.UNAUTHORIZED else HandshakeResult.FAILED
    }

    private fun sendSignature(token: ByteArray) {
        runCatching {
            val sig = AdbKeys.sign(keys.privateKey, token, sigAlgo)
            transport.write(AdbProto.encode(AdbProto.AUTH, 0, AdbProto.AUTH_SIGNATURE, sig))
        }
    }

    // ═══════════════════════ shell ═══════════════════════

    /** 跑一条 shell 命令，收全部输出（超时截断）。命令内不要带换行。 */
    suspend fun shell(cmd: String, timeoutMs: Long = 15_000): String = withContext(Dispatchers.IO) {
        val st = openStream("shell:$cmd")
        pump(st, System.currentTimeMillis() + timeoutMs)
        st.buffer.toString("UTF-8")
    }

    private fun openStream(service: String): StreamState {
        val id = localIdSeq++
        val st = StreamState(id)
        streams[id] = st
        transport.write(AdbProto.encode(AdbProto.OPEN, id, 0, AdbProto.serviceBytes(service)))
        return st
    }

    /** 读消息并分发给流，直到该流 CLSE 或超时。socket 的 null=超时继续轮询。 */
    private fun pump(st: StreamState, deadline: Long) {
        while (!st.closed && System.currentTimeMillis() < deadline) {
            val m = transport.readMessage()
            if (m == null) {
                if (!transport.timeoutAware) break
                continue
            }
            dispatch(m)
        }
    }

    private fun dispatch(m: AdbMessage) {
        when (m.command) {
            AdbProto.OKAY -> {
                val st = streams.values.firstOrNull { it.peerId == 0 } ?: return
                st.peerId = if (m.arg0 == st.ourId) m.arg1 else m.arg0
            }
            AdbProto.WRTE -> {
                val st = streams[m.arg0] ?: streams[m.arg1] ?: return
                st.buffer.write(m.data)
            }
            AdbProto.CLSE -> {
                val st = streams[m.arg0] ?: streams[m.arg1] ?: return
                st.closed = true
            }
            else -> { /* 握手期的迟到消息，忽略 */ }
        }
    }

    /** 等 OKAY 拿到对端流 id（push/pull 前置）。 */
    private fun awaitOkay(st: StreamState, deadline: Long): Boolean {
        while (st.peerId == 0 && System.currentTimeMillis() < deadline) {
            val m = transport.readMessage()
            if (m == null) {
                if (!transport.timeoutAware) return false
                continue
            }
            dispatch(m)
        }
        return st.peerId != 0
    }

    // ═══════════════════════ sync push / pull ═══════════════════════

    /**
     * 静默推送：SEND → DATA×N → DONE →（安静 1.5s 后）QUIT → 等 CLSE。
     * 成功判据 = 收到 CLSE，或全部字节写完且 3s 内无错误。
     */
    suspend fun push(file: File, remotePath: String, onProgress: ((Float) -> Unit)? = null): Boolean =
        withContext(Dispatchers.IO) {
            val st = openStream("sync:")
            if (!awaitOkay(st, System.currentTimeMillis() + 3_000)) return@withContext false

            val total = file.length()
            // SEND 包：'SEND\0' + path\0 + mode(u32 BE) + size(u64 BE)
            val sendPkt = ByteArrayOutputStream().apply {
                write("SEND\u0000".toByteArray(Charsets.UTF_8))
                write(remotePath.toByteArray(Charsets.UTF_8))
                write(0)
                val bb = java.nio.ByteBuffer.allocate(12).order(java.nio.ByteOrder.BIG_ENDIAN)
                bb.putInt(0x81A4) // 0644
                bb.putLong(total)
                write(bb.array())
            }.toByteArray()
            transport.write(AdbProto.encode(AdbProto.WRTE, st.peerId, st.ourId, sendPkt))

            val ok = runCatching {
                FileInputStream(file).use { input ->
                    val chunk = ByteArray(4096)
                    var done = 0L
                    var lastTick = System.currentTimeMillis()
                    while (true) {
                        val n = input.read(chunk)
                        if (n <= 0) break
                        transport.write(AdbProto.encode(AdbProto.WRTE, st.peerId, st.ourId, chunk.copyOf(n)))
                        done += n
                        onProgress?.invoke(if (total > 0) done.toFloat() / total else 1f)
                        if (System.currentTimeMillis() - lastTick > 1_500) {
                            // 电视不回包（部分老固件 sync 不回 CLSE）→ 主动收尾
                            transport.write(AdbProto.encode(AdbProto.WRTE, st.peerId, st.ourId, "DONE".toByteArray()))
                            transport.write(AdbProto.encode(AdbProto.WRTE, st.peerId, st.ourId, "QUIT".toByteArray()))
                            lastTick = System.currentTimeMillis() + 100_000
                        }
                    }
                    transport.write(AdbProto.encode(AdbProto.WRTE, st.peerId, st.ourId, "DONE".toByteArray()))
                    transport.write(AdbProto.encode(AdbProto.WRTE, st.peerId, st.ourId, "QUIT".toByteArray()))
                }
                true
            }.getOrDefault(false)
            if (!ok) return@withContext false

            // 收尾：等 CLSE（最多 3s）
            val quietDeadline = System.currentTimeMillis() + 3_000
            while (!st.closed && System.currentTimeMillis() < quietDeadline) {
                val m = transport.readMessage()
                if (m == null) {
                    if (!transport.timeoutAware) break
                    continue
                }
                dispatch(m)
            }
            true
        }

    /** 拉取远端文件到本地（图标解析用）。RECV → DATA×N → DONE/CLSE。 */
    suspend fun pull(remotePath: String, target: File, timeoutMs: Long = 20_000): Boolean =
        withContext(Dispatchers.IO) {
            val st = openStream("sync:")
            if (!awaitOkay(st, System.currentTimeMillis() + 3_000)) return@withContext false
            transport.write(
                AdbProto.encode(
                    AdbProto.WRTE, st.peerId, st.ourId,
                    ("RECV\u0000" + remotePath + "\u0000").toByteArray(Charsets.UTF_8),
                )
            )
            val out = ByteArrayOutputStream()
            val deadline = System.currentTimeMillis() + timeoutMs
            var sawDone = false
            while (!st.closed && !sawDone && System.currentTimeMillis() < deadline) {
                val m = transport.readMessage()
                if (m == null) {
                    if (!transport.timeoutAware) break
                    continue
                }
                when (m.command) {
                    AdbProto.WRTE -> {
                        val payload = m.data
                        if (payload.size >= 4 && payload[0] == 'D'.code.toByte() && payload[1] == 'O'.code.toByte() && payload[2] == 'N'.code.toByte() && payload[3] == 'E'.code.toByte()) {
                            sawDone = true
                        } else if (payload.size >= 4 && payload[0] == 'S'.code.toByte() && payload[1] == 'T'.code.toByte() && payload[2] == 'A'.code.toByte() && payload[3] == 'T'.code.toByte()) {
                            // STAT 包：跳过
                        } else {
                            out.write(payload)
                        }
                    }
                    AdbProto.CLSE -> st.closed = true
                    else -> dispatch(m)
                }
            }
            runCatching {
                target.parentFile?.mkdirs()
                target.writeBytes(out.toByteArray())
                true
            }.getOrDefault(false) && out.size() > 0
        }

    override fun close() {
        runCatching { transport.close() }
        streams.clear()
    }
}