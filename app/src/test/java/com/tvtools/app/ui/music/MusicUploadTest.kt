package com.tvtools.app.ui.music

import com.tvtools.app.adb.AdbClient
import com.tvtools.app.adb.copyAdbFilePayload
import com.tvtools.app.adb.musicUploadCommand
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.File
import java.io.IOException
import java.io.OutputStream

class MusicUploadTest {
    @Test fun `binary audio writes respect the negotiated ADB payload and report exact byte counts`() {
        val bytes = ByteArray(13_005) { (it % 256).toByte() }
        val received = ByteArrayOutputStream()
        val packetSizes = mutableListOf<Int>()
        val progress = mutableListOf<Long>()
        val output = object : OutputStream() {
            override fun write(b: Int) = error("expected a packet-sized write")
            override fun write(b: ByteArray, off: Int, len: Int) {
                check(len <= 4096)
                packetSizes.add(len)
                received.write(b, off, len)
            }
        }

        copyAdbFilePayload(bytes.inputStream(), output, bytes.size.toLong(), 4096, progress::add)

        assertEquals(listOf(4096, 4096, 4096, 717), packetSizes)
        assertEquals(listOf(4096L, 8192L, 12288L, 13005L), progress)
        assertArrayEquals(bytes, received.toByteArray())
    }

    @Test fun `a truncated source cannot be treated as a full upload`() {
        assertThrows(EOFException::class.java) {
            copyAdbFilePayload(byteArrayOf(1, 2).inputStream(), ByteArrayOutputStream(), 3, 4096) {}
        }
    }

    @Test fun `a clean retry on a recovered session starts the first pending track`() = runBlocking<Unit> {
        val sent = mutableListOf<String>()
        val outcome = uploadMusicBatch(
            tracks = listOf("first.mp3", "second.wav"),
            isSessionActive = {},
            stage = { name, _ -> source(name) },
            transfer = { song, _ -> sent.add(song.name) },
            discardCache = {},
            onError = { _, e -> throw e },
        )

        assertEquals(listOf("first.mp3", "second.wav"), sent)
        assertTrue(outcome.retry.isEmpty())
        assertFalse(outcome.connectionLost)
    }

    @Test fun `failure opening a transfer stream with working remote is a transfer error`() = runBlocking<Unit> {
        val sent = mutableListOf<String>()
        val failures = mutableListOf<MusicUploadFailure>()
        val outcome = uploadMusicBatch(
            tracks = listOf("source.mp3", "stream.mp3", "good.wav"),
            isSessionActive = {},
            stage = { name, _ -> if (name == "source.mp3") throw IOException("provider refused read") else source(name) },
            transfer = { song, _ ->
                if (song.name == "stream.mp3") throw IOException("ADB stream closed")
                sent.add(song.name)
            },
            discardCache = {},
            onError = { category, _ -> failures.add(category) },
        )

        assertEquals(listOf(MusicUploadFailure.READ, MusicUploadFailure.TRANSFER), failures)
        assertEquals(listOf("source.mp3", "stream.mp3"), outcome.retry)
        assertEquals(listOf("good.wav"), sent)
        assertEquals(1, outcome.readFailures)
        assertEquals(1, outcome.transferFailures)
        assertFalse(outcome.connectionLost)
    }

    @Test fun `a replaced transport stops the batch even when another transport is connected`() = runBlocking<Unit> {
        val staged = mutableListOf<String>()
        val discarded = mutableListOf<String>()
        var activeTransport = "selected TV before reconnect"
        val originalTransport = activeTransport
        val outcome = uploadMusicBatch(
            tracks = listOf("saved.mp3", "interrupted.mp3", "pending.wav"),
            isSessionActive = { if (activeTransport != originalTransport) throw AdbClient.SelectedSessionLost() },
            stage = { name, _ -> staged.add(name); source(name) },
            transfer = { song, _ ->
                if (song.name == "interrupted.mp3") {
                    activeTransport = "selected TV after reconnect"
                    throw IOException("ADB stream closed")
                }
            },
            discardCache = { discarded.add(it.name) },
            onError = { category, _ -> assertEquals(MusicUploadFailure.CONNECTION, category) },
        )

        assertTrue(outcome.connectionLost)
        assertEquals(listOf("interrupted.mp3", "pending.wav"), outcome.retry)
        assertEquals(listOf("saved.mp3", "interrupted.mp3"), staged)
        assertEquals(staged, discarded)
        assertEquals(0, outcome.transferFailures)
    }

    @Test fun `different active TV never receives the selected files`() = runBlocking<Unit> {
        val outcome = uploadMusicBatch(
            tracks = listOf("track.wav"),
            isSessionActive = { throw AdbClient.SelectedSessionLost() },
            stage = { _, _ -> error("different TV must not stage a file") },
            transfer = { _, _ -> error("different TV must not receive a file") },
            discardCache = {},
            onError = { category, _ -> assertEquals(MusicUploadFailure.CONNECTION, category) },
        )

        assertTrue(outcome.connectionLost)
        assertEquals(listOf("track.wav"), outcome.retry)
    }

    @Test fun `MediaStore and filesystem aliases identify one uploaded track`() {
        val path = "/storage/emulated/0/Music/Composer's Chair.wav"
        assertEquals(path, canonicalMusicPath("/sdcard/Music/Composer's Chair.wav"))
        assertEquals(path, canonicalMusicPath("/storage/self/primary/Music/Composer's Chair.wav"))
        assertEquals(path, canonicalMusicPath(path))
        assertEquals("/storage/47AF/Music/track.wav", canonicalMusicPath("/storage/47AF/Music/track.wav"))
    }

    @Test fun `localized file names keep OPEN requests ASCII for older libadb`() {
        val command = musicUploadCommand("/sdcard/Music", "क़व्वाली's Écho.wav", "fixture-token", 4096, "fixture-sha256")

        assertTrue(command.all { it.code in 32..126 })
        assertTrue(command.contains("printf '%b'"))
    }

    private fun source(name: String): MusicUploadSource = MusicUploadSource(name, File(name), "fixture-token", "fixture-sha256")
}
