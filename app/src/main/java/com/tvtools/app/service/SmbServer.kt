package com.tvtools.app.service

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.net.Socket
import java.net.ServerSocket
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Mode B：JVM 实现的极简 SMB 文件服务器（:4445，Root iptables 445→4445 重定向）。
 *
 * 目标：让老电视「媒体中心 → 添加共享设备」能浏览 shareDir 并下载 APK。
 * 同时讲 SMB1（NEGOTIATE/SESSION_SETUP/TREE_CONNECT/NT_CREATE/NT_TRANSACT/READ_ANDX/CLOSE）
 * 与 SMB2（NEGOTIATE/SESSION_SETUP/TREE_CONNECT/CREATE/QUERY_DIRECTORY/READ/CLOSE）。
 *
 * ⚠ 线协议布局为 best-effort（无真机可测）：32 字节 SMB1 头、AndX 偏移、
 * FILE_DIRECTORY_INFORMATION / FILE_BOTH_DIR_INFORMATION 条目布局、SMB2 变长头
 * 偏移均按 MS-SMB1/MS-SMB2 记忆实现；若某台电视挑剔，改这里的常量即可。
 */
class SmbServer(
    private val dir: File,
    private val port: Int,
    private val userName: String?,
    private val password: String?,
) {

    @Volatile
    private var running = false
    private var serverSocket: ServerSocket? = null

    fun start() {
        val ss = ServerSocket(port)
        serverSocket = ss
        running = true
        Thread {
            while (running) {
                val conn = try {
                    ss.accept()
                } catch (e: Exception) {
                    break
                }
                Thread({ runCatching { handle(conn) } }, "tvlink-smb-conn").apply { isDaemon = true; start() }
            }
        }.apply { isDaemon = true; start() }
    }

    fun stop() {
        running = false
        runCatching { serverSocket?.close() }
        serverSocket = null
    }

    // ═══════════════════ 连接处理 ═══════════════════

    private class ConnState {
        var nextTid = 1
        var nextFuid = 1
        val files = HashMap<Int, File>()
        val tids = HashSet<Int>()
    }

    private fun handle(conn: Socket) {
        conn.use {
            conn.soTimeout = 300_000
            val input = conn.inputStream.buffered()
            val out = conn.outputStream
            val state = ConnState()
            while (running) {
                input.mark(80)
                val peek = ByteArray(4)
                if (!readFully(input, peek)) break
                if (peek[0] == 0xFF.toByte() && peek[1] == 'S'.code.toByte() && peek[2] == 'M'.code.toByte() && peek[3] == 'B'.code.toByte()) {
                    val hdr = ByteArray(32)
                    peek.copyInto(hdr, 0)
                    if (!readFully(input, hdr, 4, 28)) break
                    if (!handleSmb1(conn, input, out, state, hdr)) break
                } else {
                    input.reset()
                    val hdr = ByteArray(64)
                    if (!readFully(input, hdr)) break
                    if (!handleSmb2(conn, input, out, state, hdr)) break
                }
            }
        }
    }

    // ═══════════════════ SMB1 ═══════════════════

    private fun handleSmb1(conn: Socket, input: InputStream, out: java.io.OutputStream, state: ConnState, hdr: ByteArray): Boolean {
        val cmd = hdr[6].toInt() and 0xFF
        val proto = u16(hdr, 4)
        val reqFlags = u32(hdr, 11)
        val reqFlags2 = u16(hdr, 15)
        val unicode = (reqFlags2 and 0x0008) != 0
        val pid = u16(hdr, 23)
        val mid = u16(hdr, 27)
        val tid = u16(hdr, 21)

        fun resp(status: Int = 0, body: ByteArray = ByteArray(0), t: Int = tid): Boolean {
            out.write(smb1Header(proto, cmd, status, reqFlags, reqFlags2, t, pid, 0, mid))
            out.write(body)
            out.flush()
            return true
        }

        when (cmd) {
            0x72 -> { // NEGOTIATE
                readQuiet(conn, input, 512)
                val chosen = pickDialect(unicode)
                val dialectBytes = chosen.toByteArray(Charsets.US_ASCII)
                val body = byteArrayOf(dialectBytes.size.toByte()) + dialectBytes + byteArrayOf(0x03, 0x00, 0x00) + ByteArray(8)
                resp(0, body)
            }
            0x73 -> { // SESSION_SETUP_ANDX
                val andxOffset = u16(hdr, 36)
                val passLen = u16(hdr, 44)
                skipFrom(input, andxOffset.coerceIn(0, 300))
                readExactly(input, passLen.coerceIn(0, 256)) // 密码（guest 时为空）
                val nativeOs = "TVLink ".toByteArray(Charsets.US_ASCII)
                val nativeLan = "TVLinkShare ".toByteArray(Charsets.US_ASCII)
                val prefixSize = 6 + 1 + 8
                val body = byteArrayOf(0xFF.toByte(), 0x00, 0x00, 0x00,
                    (prefixSize and 0xFF).toByte(), (prefixSize shr 8).toByte()) +
                    byteArrayOf(0x03) + ByteArray(8) + nativeOs + nativeLan
                resp(0, body)
            }
            0x75 -> { // TREE_CONNECT_ANDX
                val andxOffset = u16(hdr, 36)
                skipFrom(input, andxOffset.coerceIn(0, 300))
                readNullTerminated(input, unicode) // \\SERVER\SHARE —— share 名忽略
                val newTid = state.nextTid++
                state.tids.add(newTid)
                val body = byteArrayOf(0xFF.toByte(), 0x00, 0x00, 0x00, 0x0C, 0x00) + ByteArray(12)
                resp(0, body, newTid)
            }
            0xA2 -> { // NT_CREATE_ANDX：打开文件/目录
                val andxOffset = u16(hdr, 36)
                skipFrom(input, andxOffset.coerceIn(0, 300))
                val name = readNullTerminated(input, unicode)
                val f = resolve(name)
                if (f == null) {
                    resp(0xC0000004.toInt()) // STATUS_OBJECT_NAME_NOT_FOUND
                    return true
                }
                val fuid = state.nextFuid++
                state.files[fuid] = f
                resp(0, ntCreateResponseBody(fuid, f, name, unicode))
            }
            0xA0 -> { // NT_TRANSACT：查询文件信息（目录列表）
                val andxOffset = u16(hdr, 36)
                skipFrom(input, 6) // AndX 前缀
                val function = u16At(input) // @38
                val infoClass = u16At(input) // @40
                skipFrom(input, 4) // Flags + Reserved @42..45
                val fuid = u32At(input) // @46
                skipFrom(input, (32 + andxOffset - 50).coerceAtLeast(0)) // 跨到请求数据
                val f = state.files[fuid]
                val entries = if (f != null && f.isDirectory) dirEntries(f, infoClass, unicode) else ByteArray(0)
                val body = byteArrayOf(0xFF.toByte(), 0x00, 0x00, 0x00, 18.toByte(), 0x00) +
                    u16Arr(function) + u16Arr(infoClass) + byteArrayOf(0x00, 0x00) + u16Arr(0) +
                    u32Arr(fuid) + entries
                resp(0, body)
            }
            0x2D, 0x2E -> { // READ_ANDX / READ
                if (cmd == 0x2D) skipFrom(input, 6) // AndX 前缀
                val fuid = u32At(input)
                val offset = u64At(input)
                val maxCount = u32At(input)
                val f = state.files[fuid]
                if (f == null) {
                    resp(0xC0000034.toInt())
                    return true
                }
                val count = maxCount.coerceIn(0, 128 * 1024)
                val data = ByteArray(count)
                val raf = f.inputStream()
                val read = runCatching {
                    raf.skip(offset)
                    raf.read(data)
                }.getOrDefault(-1)
                raf.close()
                val n = if (read < 0) 0 else read
                val body = if (cmd == 0x2D) {
                    byteArrayOf(0xFF.toByte(), 0x00, 0x00, 0x00, 0x06, 0x00) + data.copyOf(n)
                } else {
                    data.copyOf(n)
                }
                resp(0, body)
            }
            0x04 -> { // CLOSE
                val fuid = u32At(input)
                state.files.remove(fuid)
                resp(0, u32Arr(fuid))
            }
            0x74, 0x76 -> resp(0) // LOGOFF_ANDX / TREE_DISCONNECT_ANDX
            else -> resp(0)
        }
        return true
    }

    private fun ntCreateResponseBody(fuid: Int, f: File, name: String, unicode: Boolean): ByteArray {
        val attrs = if (f.isDirectory) 0x10 else 0x20
        val t = fileTime(f.lastModified())
        val prefixSize = 56 // 6(prefix)+4(fuid)+1(action)+4(attrs)+32(times)+8(eof) → 名字放 56
        val nameBytes = if (unicode) name.toByteArray(Charsets.UTF_16LE) else name.toByteArray(Charsets.ISO_8859_1)
        val buf = ByteArrayOutputStream()
        buf.write(byteArrayOf(0xFF.toByte(), 0x00, 0x00, 0x00, (prefixSize and 0xFF).toByte(), (prefixSize shr 8).toByte()))
        buf.write(u32Arr(fuid))
        buf.write(byteArrayOf(0x01))
        buf.write(u32Arr(attrs))
        buf.write(u64Arr(t)); buf.write(u64Arr(t)); buf.write(u64Arr(t)); buf.write(u64Arr(t))
        buf.write(u64Arr(f.length()))
        buf.write(nameBytes + 0)
        return buf.toByteArray()
    }

    /** SMB1 目录条目：0x102=FILE_DIRECTORY_INFORMATION，0x101/其它=FILE_BOTH_DIR_INFORMATION。 */
    private fun dirEntries(root: File, infoClass: Int, unicode: Boolean): ByteArray {
        val files = root.listFiles()?.toList() ?: return ByteArray(0)
        val buf = ByteArrayOutputStream()
        for ((i, f) in files.withIndex()) {
            val nameBytes = if (unicode) f.name.toByteArray(Charsets.UTF_16LE) else f.name.toByteArray(Charsets.ISO_8859_1)
            val attrs = if (f.isDirectory) 0x10 else 0x20
            val t = fileTime(f.lastModified())
            val entryStart = buf.size()
            if (infoClass == 0x102) {
                buf.write(u32Arr(1)) // NextEntryOffset 占位
                buf.write(u32Arr(attrs))
                buf.write(u64Arr(t)); buf.write(u64Arr(t)); buf.write(u64Arr(t)); buf.write(u64Arr(t))
                buf.write(u16Arr(nameBytes.size))
                buf.write(u16Arr(0)) // EaSize
                buf.write(nameBytes + 0)
            } else {
                buf.write(u32Arr(1))
                buf.write(u16Arr(0)) // EaSize
                buf.write(u16Arr(nameBytes.size))
                buf.write(u32Arr(attrs))
                buf.write(u64Arr(t)); buf.write(u64Arr(t)); buf.write(u64Arr(t)); buf.write(u64Arr(t))
                buf.write(u64Arr(f.length())) // EndOfFile
                buf.write(u64Arr(f.length())) // FileSize
                buf.write(nameBytes + 0)
            }
            val entryLen = buf.size() - entryStart
            putAt(buf, entryStart, u32Arr(if (i == files.lastIndex) 0 else entryLen))
        }
        return buf.toByteArray()
    }

    // ═══════════════════ SMB2 ═══════════════════

    private fun handleSmb2(conn: Socket, input: InputStream, out: java.io.OutputStream, state: ConnState, hdr: ByteArray): Boolean {
        val command = hdr[11].toInt() and 0xFF
        val tid = u32(hdr, 40)
        val ss = u16(hdr, 2)
        val varLen = ss.coerceIn(2, 256)
        val varBytes = readExactly(input, varLen - 2)
        val payloadStart = 64 + varLen

        fun smb2Header(cmd: Int, status: Int, t: Int): ByteArray {
            val h = ByteArray(64)
            h[2] = 64.toByte() // StructureSize
            h[4] = 0xFE.toByte(); h[5] = 0x53; h[6] = 0x4D; h[7] = 0x42 // ProtocolId
            h[11] = cmd.toByte()
            putU32(h, 16, status)
            putU16(h, 20, cmd) // CommandId
            putU32(h, 40, t) // TreeId（best-effort 位置）
            return h
        }

        fun resp(cmd: Int, status: Int = 0, body: ByteArray = ByteArray(0), t: Int = tid): Boolean {
            out.write(smb2Header(cmd, status, t))
            out.write(body)
            out.flush()
            return true
        }

        when (command) {
            0x00 -> { // NEGOTIATE
                readQuiet(conn, input, 512)
                val body = ByteArray(64)
                body[0] = 64; body[1] = 0
                body[22] = 0x07 // Capabilities（best-effort）
                putU32(body, 24, 8 * 1024 * 1024) // MaxTransactionSize
                putU32(body, 28, 1024 * 1024) // MaxReadSize
                putU32(body, 32, 1024 * 1024) // MaxWriteSize
                putU16(body, 40, 0x0202) // SecurityMode（best-effort）
                resp(0x00, 0, body)
            }
            0x01 -> { // SESSION_SETUP
                val body = ByteArray(16)
                body[0] = 16; body[1] = 0
                body[4] = 0x01
                resp(0x01, 0, body)
            }
            0x03 -> { // TREE_CONNECT：PathOffset@4 PathLength@6（相对 payload 起点）
                val pathOff = u16(varBytes, 4)
                val pathLen = u16(varBytes, 6)
                if (pathLen in 1..256) {
                    skipFrom(input, (pathOff - payloadStart).coerceAtLeast(0)) // 路径在 PDU 内绝对偏移
                    readNullTerminated(input, unicode = true)
                }
                val newTid = state.nextTid++
                state.tids.add(newTid)
                val body = ByteArray(16)
                body[0] = 16; body[1] = 0
                body[4] = 0x00 // ShareType = DISK
                resp(0x03, 0, body, newTid)
            }
            0x05 -> { // CREATE：NameOffset/NameLength 在 create 变长头 @24/@26
                val nameOff = u16(varBytes, 24)
                val nameLen = u16(varBytes, 26)
                val name = if (nameLen in 2..512) {
                    val nb = ByteArray(nameLen - nameLen % 2)
                    readAt(input, nb, nameOff, payloadStart)
                    String(nb, Charsets.UTF_16LE)
                } else ""
                val f = resolve(name)
                if (f == null) {
                    resp(0x05, 0xC0000004.toInt())
                    return true
                }
                val fuid = state.nextFuid++
                state.files[fuid] = f
                val body = ByteArray(89)
                body[0] = 89; body[1] = 0
                body[2] = 0x01 // OplockLevel
                val t = fileTime(f.lastModified())
                putU64(body, 4, t); putU64(body, 12, t); putU64(body, 20, t); putU64(body, 28, t)
                putU64(body, 36, f.length())
                putU64(body, 44, ((f.length() + 4095) / 4096) * 4096)
                putU32(body, 52, if (f.isDirectory) 0x10 else 0x20)
                resp(0x05, 0, body)
            }
            0x06 -> { // CLOSE：FileId 在变长头 @4（u64）
                val fuid = u64(varBytes, 4).toInt()
                state.files.remove(fuid)
                val body = ByteArray(16)
                body[0] = 16; body[1] = 0
                resp(0x06, 0, body)
            }
            0x08 -> { // READ：Offset@4 Count@12（相对变长头）
                val offset = u64(varBytes, 4)
                val count = u32(varBytes, 12).coerceIn(0, 128 * 1024)
                val f = state.files.values.firstOrNull()
                val data = if (f != null && f.isFile) {
                    val raf = f.inputStream()
                    raf.skip(offset)
                    val buf = ByteArray(count)
                    val n = raf.read(buf)
                    raf.close()
                    if (n < 0) ByteArray(0) else buf.copyOf(n)
                } else ByteArray(0)
                val body = ByteArray(16)
                body[0] = 16; body[1] = 0
                body[4] = 80.toByte() // DataOffset
                putU32(body, 8, data.size)
                resp(0x08, 0, body + data)
            }
            0x0E -> { // QUERY_DIRECTORY：FileInformationClass@2
                val infoClass = (varBytes.getOrNull(2)?.toInt() ?: 0x102) and 0xFF
                val entries = smb2DirEntries(dir)
                resp(0x0E, 0, entries)
            }
            0x02, 0x04 -> resp(command, 0) // LOGOFF / TREE_DISCONNECT
            else -> resp(command, 0xC0000002.toInt()) // STATUS_NOT_IMPLEMENTED
        }
        return true
    }

    /** SMB2 FILE_DIRECTORY_INFORMATION 条目。 */
    private fun smb2DirEntries(root: File): ByteArray {
        val files = root.listFiles()?.toList() ?: return ByteArray(0)
        val buf = ByteArrayOutputStream()
        for ((i, f) in files.withIndex()) {
            val nameBytes = f.name.toByteArray(Charsets.UTF_16LE)
            val attrs = if (f.isDirectory) 0x10 else 0x20
            val t = fileTime(f.lastModified())
            val entryStart = buf.size()
            buf.write(u32Arr(1)) // NextEntryOffset 占位
            buf.write(u32Arr(attrs))
            buf.write(u64Arr(t)); buf.write(u64Arr(t)); buf.write(u64Arr(t)); buf.write(u64Arr(t))
            buf.write(u64Arr(f.length()))
            buf.write(u64Arr(((f.length() + 4095) / 4096) * 4096))
            buf.write(u32Arr(0)) // EaSize
            buf.write(u16Arr(nameBytes.size))
            buf.write(nameBytes + 0)
            if (nameBytes.size % 2 != 0) buf.write(0)
            val entryLen = buf.size() - entryStart
            putAt(buf, entryStart, u32Arr(if (i == files.lastIndex) 0 else entryLen))
        }
        return buf.toByteArray()
    }

    // ═══════════════════ 工具 ═══════════════════

    /** TREE_CONNECT / CREATE 的路径 → shareDir 下的文件（share 名一律忽略）。 */
    private fun resolve(name: String): File? {
        val cleaned = name.trim('\\', '/')
        if (cleaned.isBlank() || cleaned == ".") return dir
        val f = File(dir, cleaned)
        return if (f.exists()) f else null
    }

    private fun pickDialect(unicode: Boolean): String = "NT LANMAN 1.0"

    /** 读到「安静」（60ms 内无新字节）为止，用于 NEGOTIATE 方言缓冲。 */
    private fun readQuiet(conn: Socket, input: InputStream, maxBytes: Int): ByteArray {
        val buf = ByteArrayOutputStream()
        val chunk = ByteArray(512)
        val oldTimeout = conn.soTimeout
        conn.soTimeout = 60
        try {
            while (buf.size() < maxBytes) {
                val n = try {
                    input.read(chunk)
                } catch (e: java.net.SocketTimeoutException) {
                    break
                }
                if (n <= 0) break
                buf.write(chunk, 0, n)
            }
        } finally {
            conn.soTimeout = oldTimeout
        }
        return buf.toByteArray()
    }

    private fun readNullTerminated(input: InputStream, unicode: Boolean): String {
        val buf = ByteArrayOutputStream()
        val b = ByteArray(1)
        var lastNonZero = false
        while (buf.size() < 512) {
            if (input.read(b) != 1) break
            val v = b[0]
            if (v == 0.toByte()) {
                if (!lastNonZero) break
                buf.write(0)
                break
            }
            buf.write(v.toInt())
            lastNonZero = true
        }
        val bytes = buf.toByteArray()
        return String(bytes, if (unicode) Charsets.UTF_16LE else Charsets.ISO_8859_1)
    }

    private fun readFully(input: InputStream, buf: ByteArray, off: Int = 0, len: Int = buf.size): Boolean {
        var got = 0
        while (got < len) {
            val n = input.read(buf, off + got, len - got)
            if (n < 0) return false
            got += n
        }
        return true
    }

    private fun readExactly(input: InputStream, n: Int): ByteArray {
        if (n <= 0) return ByteArray(0)
        val buf = ByteArray(n)
        readFully(input, buf)
        return buf
    }

    private fun skipFrom(input: InputStream, n: Int) {
        var skip = n
        while (skip > 0) {
            val s = input.skip(skip.toLong())
            if (s <= 0) break
            skip -= s.toInt()
        }
    }

    private fun u16At(input: InputStream): Int = u16(readExactly(input, 2), 0)
    private fun u32At(input: InputStream): Int = u32(readExactly(input, 4), 0)
    private fun u64At(input: InputStream): Long = u64(readExactly(input, 8), 0)

    /** 从流当前位置跳到 PDU 绝对偏移 abs 再读 len 字节（SMB2 CREATE 名字用）。 */
    private fun readAt(input: InputStream, buf: ByteArray, abs: Int, payloadStart: Int) {
        skipFrom(input, (abs - payloadStart).coerceAtLeast(0))
        readFully(input, buf)
    }

    private fun putAt(buf: ByteArrayOutputStream, index: Int, bytes: ByteArray) {
        val f = runCatching { ByteArrayOutputStream::class.java.getDeclaredField("buf").apply { isAccessible = true } }.getOrNull()
        @Suppress("UNCHECKED_CAST")
        val arr = f?.get(buf) as? ByteArray ?: return
        if (index + bytes.size <= arr.size) bytes.copyInto(arr, index)
    }

    // ── 头/字段编解码 ──

    private fun smb1Header(proto: Int, cmd: Int, status: Int, flags: Int, flags2: Int, tid: Int, pid: Int, uid: Int, mid: Int): ByteArray {
        val h = ByteArray(32)
        h[0] = 0xFF.toByte(); h[1] = 0x53; h[2] = 0x4D; h[3] = 0x42
        putU16(h, 4, proto)
        h[6] = cmd.toByte()
        putU32(h, 7, status)
        putU32(h, 11, flags)
        putU16(h, 15, flags2)
        putU16(h, 21, tid)
        putU16(h, 23, pid)
        putU16(h, 25, uid)
        putU16(h, 27, mid)
        return h
    }

    private fun u16(b: ByteArray, off: Int): Int =
        (b.getOrNull(off)?.toInt()?.and(0xFF) ?: 0) or ((b.getOrNull(off + 1)?.toInt()?.and(0xFF) ?: 0) shl 8)

    private fun u32(b: ByteArray, off: Int): Int = u16(b, off) or (u16(b, off + 2) shl 16)

    private fun u64(b: ByteArray, off: Int): Long =
        (u32(b, off).toLong() and 0xFFFFFFFFL) or (u32(b, off + 4).toLong() shl 32)

    private fun putU16(b: ByteArray, off: Int, v: Int) {
        if (off >= 0 && off + 1 < b.size) {
            b[off] = (v and 0xFF).toByte()
            b[off + 1] = ((v shr 8) and 0xFF).toByte()
        }
    }

    private fun putU32(b: ByteArray, off: Int, v: Int) {
        putU16(b, off, v and 0xFFFF)
        putU16(b, off + 2, (v shr 16) and 0xFFFF)
    }

    private fun putU64(b: ByteArray, off: Int, v: Long) {
        putU32(b, off, (v and 0xFFFFFFFFL).toInt())
        putU32(b, off + 4, ((v shr 32) and 0xFFFFFFFFL).toInt())
    }

    private fun u16Arr(v: Int) = byteArrayOf((v and 0xFF).toByte(), ((v shr 8) and 0xFF).toByte())
    private fun u32Arr(v: Int) = byteArrayOf((v and 0xFF).toByte(), ((v shr 8) and 0xFF).toByte(), ((v shr 16) and 0xFF).toByte(), ((v shr 24) and 0xFF).toByte())
    private fun u64Arr(v: Long) = byteArrayOf(
        (v and 0xFF).toByte(), ((v shr 8) and 0xFF).toByte(), ((v shr 16) and 0xFF).toByte(), ((v shr 24) and 0xFF).toByte(),
        ((v shr 32) and 0xFF).toByte(), ((v shr 40) and 0xFF).toByte(), ((v shr 48) and 0xFF).toByte(), ((v shr 56) and 0xFF).toByte(),
    )

    /** Unix epoch ms → FILETIME（100ns since 1601）。 */
    private fun fileTime(epochMillis: Long): Long = (epochMillis + 11_644_473_600_000L) * 10_000L
}