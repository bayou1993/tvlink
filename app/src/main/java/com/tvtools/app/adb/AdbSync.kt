package com.tvtools.app.adb

import android.content.Context
import com.tvtools.app.R
import io.github.muntashirakon.adb.AdbStream
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream

/**
 * Minimal implementation of the ADB `sync:` protocol (v1) on top of an [AdbStream].
 * Supports LIST / STAT / RECV / SEND — enough for a full file manager.
 *
 * Protocol notes (all integers little-endian):
 *  - Request : [id:4][length:4][payload]
 *  - LIST    : stream of DENT (id,mode,size,mtime,namelen,name) terminated by DONE + 16 zero bytes
 *  - RECV    : stream of (DATA,size,bytes) terminated by DONE, or FAIL
 *  - SEND    : DATA chunks (<= 64K), then DONE+mtime; answered by OKAY or FAIL
 */
class AdbSync internal constructor(
    private val input: InputStream,
    private val output: OutputStream,
    private val sendChunkSize: Int = SYNC_DATA_MAX,
    private val localize: (Int, Array<out Any>) -> String,
) {
    constructor(stream: AdbStream, context: Context, maxPayload: Int = SYNC_DATA_MAX) : this(
        BufferedInputStream(stream.openInputStream(), SYNC_DATA_MAX),
        BufferedOutputStream(stream.openOutputStream(), maxPayload.coerceIn(1, SYNC_DATA_MAX)),
        maxPayload.coerceIn(1, SYNC_DATA_MAX),
        { id, args -> context.getString(id, *args) },
    )

    private fun message(id: Int, vararg args: Any): String = localize(id, args)

    data class RemoteEntry(
        val name: String,
        val mode: Int,
        val size: Long,
        val mtime: Long,
    ) {
        val isDirectory: Boolean get() = (mode and S_IFMT) == S_IFDIR
    }

    data class Stat(val mode: Int, val size: Long, val mtime: Long) {
        val exists: Boolean get() = mode != 0
        val isDirectory: Boolean get() = (mode and S_IFMT) == S_IFDIR
    }

    // ---------------- LIST ----------------

    fun list(path: String): List<RemoteEntry> {
        sendRequest(ID_LIST, path)
        val entries = ArrayList<RemoteEntry>()
        while (true) {
            val id = readId()
            if (id == ID_DONE) {
                skipFully(16) // 4 zero fields
                break
            }
            if (id != ID_DENT) throw IOException(message(R.string.adb_sync_unexpected_response, idString(id)))
            val mode = readIntLe()
            val size = readIntLe()
            val mtime = readIntLe()
            val nameLen = readIntLe()
            val name = String(readFully(nameLen), Charsets.UTF_8)
            entries.add(RemoteEntry(name, mode, size.toLong() and 0xFFFFFFFFL, mtime.toLong() and 0xFFFFFFFFL))
        }
        return entries
    }

    // ---------------- STAT ----------------

    fun stat(path: String): Stat {
        sendRequest(ID_STAT, path)
        val id = readId()
        if (id != ID_STAT) {
            if (id == ID_FAIL) throw IOException(message(R.string.adb_sync_operation_failed, "stat", readFailMessage()))
            throw IOException(message(R.string.adb_sync_unexpected_response, idString(id)))
        }
        val mode = readIntLe()
        val size = readIntLe()
        val mtime = readIntLe()
        return Stat(mode, size.toLong() and 0xFFFFFFFFL, mtime.toLong() and 0xFFFFFFFFL)
    }

    // ---------------- RECV (pull) ----------------

    fun pull(remotePath: String, localFile: File, expectedSize: Long = -1,
             onProgress: ((bytesDone: Long) -> Unit)? = null) {
        sendRequest(ID_RECV, remotePath)
        val buffer = ByteArray(SYNC_DATA_MAX)
        var done = 0L
        FileOutputStream(localFile).buffered(SYNC_DATA_MAX).use { fos ->
            while (true) {
                val id = readId()
                when (id) {
                    ID_DATA -> {
                        var remaining = readIntLe()
                        if (remaining !in 0..SYNC_DATA_MAX) {
                            throw IOException(message(R.string.adb_sync_unexpected_response, "DATA"))
                        }
                        while (remaining > 0) {
                            val n = input.read(buffer, 0, remaining)
                            if (n <= 0) throw IOException(message(R.string.adb_sync_data_ended_early))
                            fos.write(buffer, 0, n)
                            remaining -= n
                            done += n
                            onProgress?.invoke(done)
                        }
                    }
                    ID_DONE -> {
                        readIntLe() // RECV's terminal length is unused by the sync v1 protocol.
                        // `done` counts real bytes read; only listing/stat sizes are 32-bit.
                        if (expectedSize >= 0 && done != expectedSize) {
                            throw IOException(message(R.string.adb_sync_data_ended_early))
                        }
                        return
                    }
                    ID_FAIL -> throw IOException(message(R.string.adb_sync_operation_failed, "pull", readFailMessage()))
                    else -> throw IOException(message(R.string.adb_sync_unexpected_response, idString(id)))
                }
            }
        }
    }

    // ---------------- SEND (push) ----------------

    fun push(localFile: File, remotePath: String, mode: Int = 420, // 0644 octal
             onProgress: ((bytesDone: Long) -> Unit)? = null) {
        val payload = "$remotePath,${Integer.toString(mode, 10)}"
        sendRequest(ID_SEND, payload)
        val buf = ByteArray(sendChunkSize)
        var done = 0L
        FileInputStream(localFile).buffered(64 * 1024).use { fis ->
            while (true) {
                val n = fis.read(buf)
                if (n < 0) break
                writeId(ID_DATA)
                writeIntLe(n)
                output.write(buf, 0, n)
                output.flush()
                done += n
                onProgress?.invoke(done)
            }
        }
        writeId(ID_DONE)
        writeIntLe((System.currentTimeMillis() / 1000).toInt())
        output.flush()

        val id = readId()
        when (id) {
            ID_OKAY -> readIntLe() // length 0
            ID_FAIL -> throw IOException(message(R.string.adb_sync_operation_failed, "push", readFailMessage()))
            else -> throw IOException(message(R.string.adb_sync_unexpected_response, idString(id)))
        }
    }

    // ---------------- wire helpers ----------------

    private fun sendRequest(id: Int, payload: String) {
        val data = payload.toByteArray(Charsets.UTF_8)
        writeId(id)
        writeIntLe(data.size)
        output.write(data)
        output.flush()
    }

    private fun writeId(id: Int) {
        output.write(id and 0xFF)
        output.write((id shr 8) and 0xFF)
        output.write((id shr 16) and 0xFF)
        output.write((id shr 24) and 0xFF)
    }

    private fun writeIntLe(v: Int) = writeId(v)

    private fun readId(): Int = readIntLe()

    private fun readIntLe(): Int {
        val b0 = input.read(); val b1 = input.read(); val b2 = input.read(); val b3 = input.read()
        if (b3 < 0) throw IOException(message(R.string.adb_sync_ended_early))
        return (b0 and 0xFF) or ((b1 and 0xFF) shl 8) or ((b2 and 0xFF) shl 16) or ((b3 and 0xFF) shl 24)
    }

    private fun readFully(n: Int): ByteArray {
        val out = ByteArray(n)
        var off = 0
        while (off < n) {
            val r = input.read(out, off, n - off)
            if (r < 0) throw IOException(message(R.string.adb_sync_ended_early))
            off += r
        }
        return out
    }

    private fun skipFully(n: Int) {
        var left = n
        while (left > 0) {
            val skipped = input.skip(left.toLong())
            if (skipped <= 0) {
                if (input.read() < 0) throw IOException(message(R.string.adb_sync_ended_early))
                left--
            } else left -= skipped.toInt()
        }
    }

    private fun readFailMessage(): String {
        val len = readIntLe()
        return String(readFully(len), Charsets.UTF_8)
    }

    private fun idString(id: Int): String =
        String(byteArrayOf((id and 0xFF).toByte(), ((id shr 8) and 0xFF).toByte(),
            ((id shr 16) and 0xFF).toByte(), ((id shr 24) and 0xFF).toByte()))

    companion object {
        private const val SYNC_DATA_MAX = 64 * 1024
        private const val S_IFMT = 61440   // 0170000 octal
        private const val S_IFDIR = 16384  // 0040000 octal

        private fun idOf(s: String): Int =
            (s[0].code) or (s[1].code shl 8) or (s[2].code shl 16) or (s[3].code shl 24)

        private val ID_STAT = idOf("STAT")
        private val ID_LIST = idOf("LIST")
        private val ID_SEND = idOf("SEND")
        private val ID_RECV = idOf("RECV")
        private val ID_DENT = idOf("DENT")
        private val ID_DONE = idOf("DONE")
        private val ID_DATA = idOf("DATA")
        private val ID_OKAY = idOf("OKAY")
        private val ID_FAIL = idOf("FAIL")
    }
}
