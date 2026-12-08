package com.tvtools.app.ui.common

import java.io.File
import java.io.IOException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class TransferFilesTest {
    @get:Rule val folder = TemporaryFolder()

    @Test
    fun interruptedDownloadPreservesTheExistingFile() {
        val destination = folder.newFile("video.mp4").apply { writeText("existing file") }
        assertThrows(IOException::class.java) {
            runBlocking {
                receiveFileAtomically(destination) { temporary ->
                    temporary.writeText("partial transfer")
                    throw IOException("connection lost")
                }
            }
        }
        assertEquals("existing file", destination.readText())
        assertEquals(listOf("video.mp4"), folder.root.list()?.toList())
    }

    @Test
    fun downloadMovesToItsDestinationOnlyAfterCompletion() = runBlocking {
        val destination = File(folder.root, "video.mp4")
        receiveFileAtomically(destination) { temporary ->
            temporary.writeText("complete transfer")
            assertFalse(destination.exists())
        }
        assertEquals("complete transfer", destination.readText())
    }

    @Test
    fun completedDownloadReplacesAnExistingCopy() = runBlocking {
        val destination = folder.newFile("video.mp4").apply { writeText("existing file") }
        receiveFileAtomically(destination) { it.writeText("complete transfer") }
        assertEquals("complete transfer", destination.readText())
        assertEquals(listOf("video.mp4"), folder.root.list()?.toList())
    }
}
