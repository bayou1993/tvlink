package com.tvtools.app.adb

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class AdbFileTransferCancellationTest {

    @Test
    fun `an interrupted thread stops writing further chunks`() {
        val input = ByteArrayInputStream(ByteArray(64) { it.toByte() })
        var written = 0
        val output = object : ByteArrayOutputStream() {
            override fun write(buffer: ByteArray, offset: Int, length: Int) {
                super.write(buffer, offset, length)
                written += length
                // runInterruptible sets this flag when the install job is cancelled.
                Thread.currentThread().interrupt()
            }
        }

        val error = try {
            assertThrows(InterruptedException::class.java) {
                copyAdbFilePayload(input, output, 64L, 16) {}
            }
        } finally {
            Thread.interrupted() // never leak an interrupt flag to the next test
        }

        assertEquals("Transfer cancelled", error.message)
        assertEquals(16, written)
    }

    @Test
    fun `an uninterruptible transfer still sends every byte`() {
        val input = ByteArrayInputStream(ByteArray(40) { it.toByte() })
        val output = ByteArrayOutputStream()
        val progress = ArrayList<Long>()

        copyAdbFilePayload(input, output, 40L, 16, progress::add)

        assertEquals(40, output.size())
        assertEquals(listOf(16L, 32L, 40L), progress)
    }

    @Test
    fun `a zero byte file never checks the interrupt flag`() {
        val input = ByteArrayInputStream(ByteArray(0))
        val output = ByteArrayOutputStream()

        try {
            Thread.currentThread().interrupt()
            copyAdbFilePayload(input, output, 0L, 16) {}
        } finally {
            Thread.interrupted()
        }

        assertEquals(0, output.size())
    }
}
