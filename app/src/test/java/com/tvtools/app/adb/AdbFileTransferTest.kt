package com.tvtools.app.adb

import java.io.ByteArrayOutputStream
import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class AdbFileTransferTest {
    @get:Rule val files = TemporaryFolder()

    @Test fun `an advancing transfer can exceed a single timeout window`() = runBlocking<Unit> {
        val chunks = withTimeout(5_000) {
            withAdbFileTransferTimeout(500) { progress ->
                repeat(8) {
                    delay(80)
                    progress()
                }
                8
            }
        }

        assertEquals(8, chunks)
    }

    @Test fun `an idle transfer cancels the stalled worker and reports a transfer error`() = runBlocking<Unit> {
        var workerExited = false
        val error = runCatching {
            withTimeout(5_000) {
                withAdbFileTransferTimeout(50) { progress ->
                    try {
                        progress()
                        awaitCancellation()
                    } finally {
                        workerExited = true
                    }
                }
            }
        }.exceptionOrNull()

        assertTrue(error is AdbFileTransferStalled)
        assertTrue(workerExited)
    }

    @Test fun `a complete download accepts an unused nonzero DONE field`() {
        val bytes = byteArrayOf(1, 2, 3)
        val response = header("DATA", bytes.size) + bytes + header("DONE", 123)
        val downloaded = files.newFile()
        val progress = mutableListOf<Long>()

        sync(response).pull("/test.bin", downloaded, bytes.size.toLong(), progress::add)

        assertArrayEquals(bytes, downloaded.readBytes())
        assertEquals(listOf(3L), progress)
    }

    @Test fun `a transfer that cannot be interrupted requests transport cleanup`() = runBlocking<Unit> {
        val released = CompletableDeferred<Unit>()
        val error = runCatching {
            withTimeout(5_000) {
                withAdbFileTransferTimeout(50, 50, onUnresponsive = { released.complete(Unit) }) {
                    withContext(NonCancellable) { released.await() }
                }
            }
        }.exceptionOrNull()

        assertTrue(released.isCompleted)
        assertTrue(error is AdbFileTransferStalled)
    }

    @Test fun `external cancellation cleans up a transfer blocked in native IO`() = runBlocking<Unit> {
        val entered = CompletableDeferred<Unit>()
        val released = CompletableDeferred<Unit>()
        withTimeout(5_000) {
            val transfer = launch {
                withAdbFileTransferTimeout(60_000, 50, onUnresponsive = { released.complete(Unit) }) {
                    withContext(NonCancellable) {
                        entered.complete(Unit)
                        withTimeoutOrNull(2_000) { released.await() }
                    }
                }
            }
            entered.await()
            transfer.cancelAndJoin()
        }

        assertTrue(released.isCompleted)
    }

    @Test fun `external cancellation keeps the session when a dedicated cancel hook is supplied`() = runBlocking<Unit> {
        val entered = CompletableDeferred<Unit>()
        val cancelCalled = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        var transportClosed = false
        withTimeout(5_000) {
            val transfer = launch {
                withAdbFileTransferTimeout(
                    60_000, 50,
                    onUnresponsive = { transportClosed = true },
                    onCancel = { cancelCalled.complete(Unit) },
                ) {
                    withContext(NonCancellable) {
                        entered.complete(Unit)
                        release.await()
                    }
                }
            }
            entered.await()
            transfer.cancel()
            cancelCalled.await()
            assertFalse(transportClosed)
            release.complete(Unit)
            transfer.join()
        }
    }

    @Test fun `a short download cannot report success when the daemon sends DONE`() {
        val bytes = byteArrayOf(1, 2)
        val response = header("DATA", bytes.size) + bytes + header("DONE", 0)
        val downloaded = files.newFile()

        assertThrows(IOException::class.java) {
            sync(response).pull("/test.bin", downloaded, expectedSize = 3)
        }
    }

    @Test fun `an out of bounds DATA header is a protocol error`() {
        val downloaded = files.newFile()

        assertThrows(IOException::class.java) {
            sync(header("DATA", 65_537)).pull("/test.bin", downloaded)
        }
    }

    private fun sync(reply: ByteArray) = AdbSync(reply.inputStream(), ByteArrayOutputStream()) { id, _ ->
        "ADB error $id"
    }

    private fun header(id: String, length: Int): ByteArray =
        id.toByteArray(Charsets.US_ASCII) + ByteArray(4) { (length ushr (8 * it)).toByte() }
}
