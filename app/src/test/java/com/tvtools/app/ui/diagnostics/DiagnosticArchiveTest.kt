package com.tvtools.app.ui.diagnostics

import com.tvtools.app.data.RemoteLayoutAttachment
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.util.zip.ZipInputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Test

class DiagnosticArchiveTest {
    @Test
    fun archiveOnlyIncludesSelectedLayoutAndUsesSafeUniqueAttachmentNames() {
        val attachments = listOf(
            DiagnosticArchiveDocument("../../screenshot.png") { "first".byteInputStream() },
            DiagnosticArchiveDocument("C:\\private\\screenshot.png") { "second".byteInputStream() },
        )
        val noLayout = archive(attachments = attachments)
        assertEquals(
            mapOf(
                "tv-tools-diagnostics.txt" to "Report preview",
                "attachments/1-screenshot.png" to "first",
                "attachments/2-screenshot.png" to "second",
            ),
            noLayout,
        )
        assertFalse(noLayout.containsKey(RemoteLayoutAttachment.FILE_NAME))
        assertEquals(
            "{\"columns\":2}",
            archive(layout = "{\"columns\":2}")[RemoteLayoutAttachment.FILE_NAME],
        )
    }

    @Test
    fun inputIsCheckedDuringCopyAndOversizedContentIsNeverWritten() {
        val output = ByteArrayOutputStream()
        val fits = copyDiagnosticAttachment("1234".byteInputStream(), output, 4L) {}
        assertEquals(4L, fits)
        assertEquals("1234", output.toString(Charsets.UTF_8.name()))
        val tooLarge = ByteArrayOutputStream()
        assertThrows(DiagnosticAttachmentLimitException::class.java) {
            copyDiagnosticAttachment("12345".byteInputStream(), tooLarge, 4L) {}
        }
        assertEquals(0, tooLarge.size())
    }

    @Test
    fun archiveRefusesTooManyAttachmentsBeforeOpeningAny() {
        val output = ByteArrayOutputStream()
        val documents = List(MAX_DIAGNOSTIC_ATTACHMENTS + 1) {
            DiagnosticArchiveDocument("file.txt") { error("Should not open attachments") }
        }
        assertThrows(DiagnosticAttachmentLimitException::class.java) {
            writeDiagnosticArchive(output, "Report", null, documents) {}
        }
    }

    @Test
    fun archiveEnforcesTotalLimitAcrossIndividuallyAllowedFiles() {
        val output = ByteArrayOutputStream()
        val documents = listOf(
            DiagnosticArchiveDocument("one.bin") { repeatByte(MAX_DIAGNOSTIC_ATTACHMENT_BYTES) },
            DiagnosticArchiveDocument("two.bin") { repeatByte(MAX_DIAGNOSTIC_ATTACHMENT_BYTES) },
            DiagnosticArchiveDocument("three.bin") { repeatByte(1) },
        )
        assertThrows(DiagnosticAttachmentLimitException::class.java) {
            writeDiagnosticArchive(output, "Report", null, documents) {}
        }
    }

    private fun archive(
        layout: String? = null,
        attachments: List<DiagnosticArchiveDocument> = emptyList(),
    ): Map<String, String> {
        val output = ByteArrayOutputStream()
        writeDiagnosticArchive(output, "Report preview", layout, attachments) {}
        return buildMap {
            ZipInputStream(output.toByteArray().inputStream()).use { zip ->
                while (true) {
                    val entry = zip.nextEntry ?: break
                    put(entry.name, zip.readBytes().toString(Charsets.UTF_8))
                }
            }
        }
    }

    private fun repeatByte(bytes: Long): InputStream = object : InputStream() {
        var remaining = bytes

        override fun read(): Int {
            if (remaining == 0L) return -1
            remaining--
            return 0
        }

        override fun read(buffer: ByteArray, off: Int, len: Int): Int {
            if (len == 0) return 0
            if (remaining == 0L) return -1
            val count = minOf(remaining, len.toLong()).toInt()
            buffer.fill(0, off, off + count)
            remaining -= count
            return count
        }
    }
}
