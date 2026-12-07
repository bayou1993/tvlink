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

    internal class StreamState(val ourId: Int) {
        var peerId: Int = 0
        var data: ByteArray = ByteArray(0)
        var size: Int = 0
        var closed: Boolean = false
        private fun grow(cap: Int) {
            if (data.size >= cap) return
            val nd = ByteArray(maxOf(data.size * 2, cap))
            System.arraycopy(data, 0, nd, 0, size)
            data = nd
        }
        fun append(b: ByteArray) {
            grow(size + b.size)
            System.arraycopy(b, 0, data, size, b.size)
            size += b.size
        }
        fun take(n: Int): ByteArray? {
            if (size < n) return null
            val out = data.copyOfRange(0, n)
            System.arraycopy(data, n, data, 0, size - n)
            size -= n
            return out
        }
    }

    private val streams = HashMap<Int, StreamState>()
    private var localIdSeq = 1

    private var sigAlgo = "SHA1withRSA"
    private val writeLock = Any()

    internal fun writeSync(bytes: ByteArray) = synchronized(writeLock) { transport.write(bytes) }

    // ═══════════════════════ 握手 ═══════════════════════

    suspend fun handshake(): HandshakeResult = withContext(Dispatchers.IO) {
        val deadline = System.currentTimeMillis() + 60_000
        var sentCnxn = false
        var sentPubKey = false
        var sentSig = false
        var authRounds = 0
        while (System.currentTimeMillis() < deadline) {
            if (!sentCnxn) {
                writeSync(AdbProto.encode(AdbProto.CNXN, AdbProto.A_VERSION, AdbProto.CONNECT_MAXDATA, AdbProto.serviceBytes("host::features=" + AdbProto.CONNECT_FEATURES)))
                sentCnxn = true
            }
            val m = transport.readMessage() ?: if (transport.timeoutAware) continue else break
            android.util.Log.w("tvlink", "hs msg cmd=${m.command} arg0=${m.arg0} len=${m.data.size}")
            when (m.command) {
                AdbProto.STLS -> {
                    transport.upgradeToTls()
                    sentCnxn = false // TLS 里重发 CNXN
                }
                AdbProto.AUTH -> {
                    authRounds++
                    when (m.arg0) {
                        AdbProto.AUTH_RSAPUBLICKEY -> {
                            sentPubKey = true
                            sendSignature(m.data)
                            sentSig = true
                        }
                        AdbProto.AUTH_TOKEN -> {
                            // 电视连发 TOKEN = 上一签被拒：SHA1 → SHA256 → 公钥弹窗
                            if (authRounds == 1) {
                                sendSignature(m.data)
                                sentSig = true
                            } else if (authRounds == 2) {
                                sigAlgo = "SHA256withRSA"
                                sendSignature(m.data)
                                sentSig = true
                            } else if (!sentPubKey) {
                                writeSync(AdbProto.encode(AdbProto.AUTH, AdbProto.AUTH_RSAPUBLICKEY, 0, AdbKeys.adbPublicKeyAuthPayload(keys.publicKey)))
                                sentPubKey = true
                            } else {
                                sendSignature(m.data)
                            }
                        }
                        AdbProto.AUTH_SIGNATURE -> { /* 对端签名，忽略，等 CONNECT */ }
                    }
                }
                AdbProto.CNXN -> {
                    // 认证成功后设备回 CNXN（设备 banner），不是 CONNECT
                    android.util.Log.w("tvlink", "hs CONNECTED (peer CNXN)")
                    return@withContext HandshakeResult.CONNECTED
                }
                AdbProto.CONNECT -> {
                    android.util.Log.w("tvlink", "hs CONNECTED")
                    return@withContext HandshakeResult.CONNECTED
                }
                AdbProto.CLSE -> {
                    val r = if (sentSig || sentPubKey) HandshakeResult.UNAUTHORIZED else HandshakeResult.FAILED
                    android.util.Log.w("tvlink", "hs CLSE result=$r")
                    return@withContext r
                }
                AdbProto.READY -> { /* 忽略 */ }
                else -> { /* 忽略 */ }
            }
        }
        val r = if (sentSig || sentPubKey) HandshakeResult.UNAUTHORIZED else HandshakeResult.FAILED
        android.util.Log.w("tvlink", "hs timeout result=$r sentPub=$sentPubKey sentSig=$sentSig rounds=$authRounds")
        r
    }

    private fun sendSignature(token: ByteArray) {
        runCatching {
            val sig = AdbKeys.sign(keys.privateKey, token, sigAlgo)
            writeSync(AdbProto.encode(AdbProto.AUTH, AdbProto.AUTH_SIGNATURE, 0, sig))
        }
    }

    // ═══════════════════════ shell ═══════════════════════

    /** 跑一条 shell 命令，收全部输出（超时截断）。命令内不要带换行。 */
    suspend fun shell(cmd: String, timeoutMs: Long = 15_000): String = withContext(Dispatchers.IO) {
        val st = openStream("shell:$cmd")
        pump(st, System.currentTimeMillis() + timeoutMs)
        String(st.data, 0, st.size, Charsets.UTF_8)
    }

    private fun openStream(service: String): StreamState {
        val id = localIdSeq++
        val st = StreamState(id)
        streams[id] = st
        writeSync(AdbProto.encode(AdbProto.OPEN, id, 0, AdbProto.serviceBytes(service)))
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
                android.util.Log.w("tvlink", "okay cmd arg0=${m.arg0} arg1=${m.arg1} ourId=${st.ourId}")
                st.peerId = if (m.arg0 == st.ourId) m.arg1 else m.arg0
            }
            AdbProto.WRTE -> {
                val st = streams[m.arg0] ?: streams[m.arg1] ?: return
                synchronized(st) { st.append(m.data) }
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
            if (!awaitOkay(st, System.currentTimeMillis() + 3_000)) {
                android.util.Log.w("tvlink", "push awaitOkay failed ourId=${st.ourId}")
                return@withContext false
            }

            val total = file.length()
            // AOSP sync.cpp send_packet：id(4B) + u32(nameLen) + u32(dataLen) + name + data
            val path = remotePath.toByteArray(Charsets.UTF_8)
            writeSync(AdbProto.encode(AdbProto.WRTE, st.ourId, st.peerId, syncFrame("SEND", path, u32le(33188))))

            var wrote = 0L
            val ok = runCatching {
                FileInputStream(file).use { input ->
                    val chunk = ByteArray(4096)
                    while (true) {
                        val n = input.read(chunk)
                        if (n <= 0) break
                        writeSync(AdbProto.encode(AdbProto.WRTE, st.ourId, st.peerId, syncFrame("DATA", null, chunk.copyOf(n))))
                        wrote += n
                    }
                }
                writeSync(AdbProto.encode(AdbProto.WRTE, st.ourId, st.peerId, syncFrame("DONE", null, u32le((file.lastModified() / 1000).toInt()))))
                true
            }.getOrElse {
                android.util.Log.w("tvlink", "push io err=${it.javaClass.simpleName}:${it.message}")
                false
            }
            if (!ok) return@withContext false

            // 等 sync 服务的 OKAY / FAIL 帧（最多 5s）
            var gotOkay = false
            var syncErr: String? = null
            var off = 0
            val stDeadline = System.currentTimeMillis() + 5_000
            while (!gotOkay && syncErr == null && System.currentTimeMillis() < stDeadline) {
                val m = transport.readMessage()
                if (m != null) {
                    if (m.command == AdbProto.WRTE && m.data.size >= 4) {
                        android.util.Log.w("tvlink", "sync wrte id=" + String(m.data, 0, 4, Charsets.US_ASCII) + " len=" + m.data.size)
                    }
                    dispatch(m)
                } else if (!transport.timeoutAware) break
                synchronized(st) {
                    val buf = st.data
                    while (off + 12 <= st.size) {
                        val id = String(buf, off, 4, Charsets.US_ASCII)
                        val nl = u32at(buf, off + 4)
                        val dl = u32at(buf, off + 8)
                        if (id == "OKAY") gotOkay = true
                        else if (id == "FAIL" && dl > 0) syncErr = String(buf, off + 12 + nl, dl, Charsets.UTF_8)
                        off += 12 + nl + dl
                        if (gotOkay || syncErr != null) break
                    }
                }
            }
            writeSync(AdbProto.encode(AdbProto.WRTE, st.ourId, st.peerId, syncFrame("QUIT")))

            // 自校验：stat 远端文件
            val stat = runCatching { shell("stat -c %s '$remotePath' 2>/dev/null || echo MISS") }.getOrNull().orEmpty().trim()
            android.util.Log.w("tvlink", "push stat want=$total wrote=$wrote got=$stat okay=$gotOkay err=$syncErr stBytes=${st.size}")
            gotOkay
        }

    /** sync 帧（AOSP sync.cpp send_packet）：id(4B) + u32(nameLen) + u32(dataLen) + name + data */
    private fun syncFrame(id: String, name: ByteArray? = null, data: ByteArray? = null): ByteArray {
        val fn = name ?: ByteArray(0)
        val d = data ?: ByteArray(0)
        val out = ByteArrayOutputStream()
        out.write(id.toByteArray(Charsets.US_ASCII))
        val bb = java.nio.ByteBuffer.allocate(8).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        bb.putInt(fn.size)
        bb.putInt(d.size)
        out.write(bb.array())
        out.write(fn)
        out.write(d)
        return out.toByteArray()
    }

    private fun u32le(v: Int): ByteArray =
        java.nio.ByteBuffer.allocate(4).order(java.nio.ByteOrder.LITTLE_ENDIAN).putInt(v).array()

    private fun u32at(b: ByteArray, i: Int): Int =
        (b[i].toInt() and 0xFF) or ((b[i + 1].toInt() and 0xFF) shl 8) or
            ((b[i + 2].toInt() and 0xFF) shl 16) or ((b[i + 3].toInt() and 0xFF) shl 24)

    /** 拉取远端文件到本地（图标解析用）：RECV 帧 → DATA 帧×N → DONE 帧。 */
    suspend fun pull(remotePath: String, target: File, timeoutMs: Long = 20_000): Boolean =
        withContext(Dispatchers.IO) {
            val st = openStream("sync:")
            if (!awaitOkay(st, System.currentTimeMillis() + 3_000)) return@withContext false
            val path = remotePath.toByteArray(Charsets.UTF_8)
            writeSync(AdbProto.encode(AdbProto.WRTE, st.ourId, st.peerId, syncFrame("RECV", path, u32le(33188))))
            val out = ByteArrayOutputStream()
            val deadline = System.currentTimeMillis() + timeoutMs
            var off = 0
            var sawDone = false
            var syncErr: String? = null
            while (!sawDone && syncErr == null && System.currentTimeMillis() < deadline) {
                val m = transport.readMessage()
                if (m != null) dispatch(m) else if (!transport.timeoutAware) break
                synchronized(st) {
                    val buf = st.data
                    while (off + 12 <= st.size) {
                        val id = String(buf, off, 4, Charsets.US_ASCII)
                        val nl = u32at(buf, off + 4)
                        val dl = u32at(buf, off + 8)
                        if (id == "DATA") {
                            out.write(buf, off + 12 + nl, dl)
                        } else if (id == "DONE") {
                            sawDone = true
                        } else if (id == "FAIL" && dl > 0) {
                            syncErr = String(buf, off + 12 + nl, dl, Charsets.UTF_8)
                        }
                        off += 12 + nl + dl
                        if (sawDone || syncErr != null) break
                    }
                }
            }
            android.util.Log.w("tvlink", "pull got=${out.size()} done=$sawDone err=$syncErr")
            runCatching {
                target.parentFile?.mkdirs()
                target.writeBytes(out.toByteArray())
                true
            }.getOrDefault(false) && out.size() > 0
        }

    // ═══════════════════════ 原始流（scrcpy 镜像用） ═══════════════════════

    /** 打开一条服务流并等到 OKAY；返回可长读长写的 [RawStream]。 */
    suspend fun openRaw(service: String): RawStream? = withContext(Dispatchers.IO) {
        val st = openStream(service)
        if (!awaitOkay(st, System.currentTimeMillis() + 8_000)) {
            closeStream(st)
            return@withContext null
        }
        RawStream(this@AdbSession, st)
    }

    private fun closeStream(st: StreamState) {
        streams.remove(st.ourId)
        runCatching { writeSync(AdbProto.encode(AdbProto.CLSE, st.peerId, st.ourId, ByteArray(0))) }
    }

    /** 独占读循环：把 WRTE 派发进各 stream 缓冲，直到 [active] 为假。镜像期间由它喂流。 */
    suspend fun readLoop(active: () -> Boolean) = withContext(Dispatchers.IO) {
        while (active()) {
            val m = transport.readMessage()
                ?: if (transport.timeoutAware) continue else break
            dispatch(m)
        }
    }

    /** 一条长连接服务流：视频/控制/日志三路 scrcpy socket 都建在它上面。 */
    class RawStream internal constructor(
        private val session: AdbSession,
        private val st: StreamState,
    ) : Closeable {
        private fun awaitSize(n: Int, timeoutMs: Long): Boolean {
            val deadline = System.currentTimeMillis() + timeoutMs
            while (st.size < n && !st.closed && System.currentTimeMillis() < deadline) {
                Thread.sleep(20)
            }
            return st.size >= n || st.closed
        }

        /** 读满 n 字节；流关闭或超时返回 null。 */
        suspend fun readBytes(n: Int, timeoutMs: Long = 30_000): ByteArray? =
            withContext(Dispatchers.IO) {
                if (!awaitSize(n, timeoutMs)) return@withContext null
                synchronized(st) { st.take(n) }
            }

        suspend fun readInt(timeoutMs: Long = 30_000): Int {
            val b = readBytes(4, timeoutMs) ?: throw java.io.EOFException("stream closed")
            return java.nio.ByteBuffer.wrap(b).int
        }

        /** 读一行（去尾部换行）；流关闭返回 null。scrcpy server 日志用。 */
        suspend fun readUtf8Line(timeoutMs: Long = 30_000): String? {
            val sb = StringBuilder()
            while (true) {
                val b = readBytes(1, timeoutMs) ?: return sb.toString().takeIf { it.isNotEmpty() }
                val c = b[0].toInt()
                if (c == 10) return sb.toString().trimEnd('\r')
                sb.append(c.toChar())
            }
        }

        fun write(bytes: ByteArray) {
            session.writeSync(AdbProto.encode(AdbProto.WRTE, st.ourId, st.peerId, bytes))
        }

        override fun close() {
            runCatching { session.writeSync(AdbProto.encode(AdbProto.CLSE, st.peerId, st.ourId, ByteArray(0))) }
            synchronized(st) { st.closed = true }
        }
    }

    override fun close() {
        runCatching { transport.close() }
        streams.clear()
    }
}