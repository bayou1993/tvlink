package com.tvtools.app.adb

import android.os.SystemClock
import android.view.WindowManager
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.tvtools.app.AppServices
import com.tvtools.app.MainActivity
import java.io.File
import java.util.Random
import java.util.UUID
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Opt-in smoke test for a user's already authorized test TV. */
@RunWith(AndroidJUnit4::class)
class AdbTransferDeviceTest {
    @Test
    fun slowTransferAndReconnectKeepACompleteFile() {
        val args = InstrumentationRegistry.getArguments()
        val host = args.getString("transferTvHost")
        val port = args.getString("transferTvPort")?.toIntOrNull()
        assumeTrue("Requires an explicitly selected, already authorized TV", !host.isNullOrBlank() && port != null)
        val tvHost = requireNotNull(host)
        val tvPort = requireNotNull(port)

        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val bytes = ByteArray(2 * 1024 * 1024).also { Random(37).nextBytes(it) }
        val source = File.createTempFile("transfer-device-in-", ".bin", context.cacheDir)
        val received = File.createTempFile("transfer-device-out-", ".bin", context.cacheDir)
        val remote = "/data/local/tmp/tvtools-transfer-test-${UUID.randomUUID()}.bin"
        val sharedCopy = "$remote.shared"
        val adb = AppServices.adb
        try {
            source.writeBytes(bytes)
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                scenario.onActivity { it.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
                runBlocking {
                    suspend fun connectTestTv() {
                        var result = adb.connect(tvHost, tvPort)
                        if (result != AdbClient.ConnectResult.Success) {
                            delay(1_500)
                            result = adb.connect(tvHost, tvPort)
                        }
                        assertEquals(AdbClient.ConnectResult.Success, result)
                    }

                    connectTestTv()
                    try {
                        val begin = SystemClock.elapsedRealtime()
                        val expectedDuration = 70_000L
                        adb.pushFile(source, remote) { sent ->
                            val wait = begin + expectedDuration * sent / bytes.size - SystemClock.elapsedRealtime()
                            if (wait > 0L) Thread.sleep(wait)
                        }
                        assertTrue("Transfer must cross the one-minute window", SystemClock.elapsedRealtime() - begin >= 60_000)
                        assertTrue("The original TV connection should still be usable", adb.isConnected)
                        adb.pullFile(remote, received, bytes.size.toLong())
                        assertArrayEquals(bytes, received.readBytes())

                        adb.disconnect()
                        connectTestTv()
                        adb.pullFile(remote, received, bytes.size.toLong())
                        assertArrayEquals(bytes, received.readBytes())

                        val sharedBytes = bytes.copyOf(1024)
                        source.writeBytes(sharedBytes)
                        assertEquals(sharedCopy, adb.pushSharedFile(source, remote, sharedCopy) {})
                        adb.pullFile(sharedCopy, received, sharedBytes.size.toLong())
                        assertArrayEquals(sharedBytes, received.readBytes())
                        adb.pullFile(remote, received, bytes.size.toLong())
                        assertArrayEquals(bytes, received.readBytes())
                    } finally {
                        runCatching {
                            adb.exec("rm -f $remote $sharedCopy", timeoutMs = 5_000, detachOnTimeout = false)
                        }
                        adb.disconnect()
                    }
                }
            }
        } finally {
            source.delete()
            received.delete()
        }
    }
}
