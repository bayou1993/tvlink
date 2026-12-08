package com.tvtools.app.ui.diagnostics

import com.tvtools.app.data.RemoteLayoutAttachment
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

internal const val MAX_DIAGNOSTIC_ATTACHMENTS = 5
internal const val MAX_DIAGNOSTIC_ATTACHMENT_BYTES = 10_000_000L
internal const val MAX_DIAGNOSTIC_TOTAL_BYTES = 20_000_000L

internal class DiagnosticAttachmentLimitException : IOException()

internal data class DiagnosticArchiveDocument(
    val displayName: String,
    val open: () -> InputStream,
)

internal fun diagnosticAttachmentName(providerName: String): String {
    val name = providerName.substringAfterLast('/').substringAfterLast('\\')
    return buildString {
        for (character in name.take(100)) {
            append(
                if (character.isLetterOrDigit() ||
                    Character.getType(character) == Character.NON_SPACING_MARK.toInt() ||
                    Character.getType(character) == Character.COMBINING_SPACING_MARK.toInt() ||
                    character in " ._-"
                ) character else '_',
            )
        }
    }.trim(' ', '.', '_').ifBlank { "attachment" }
}

/** Closes the stream after writing a ZIP with only fixed and safe, relative entry names. */
internal fun writeDiagnosticArchive(
    output: OutputStream,
    report: String,
    layoutSnapshot: String?,
    attachments: List<DiagnosticArchiveDocument>,
    checkActive: () -> Unit,
) {
    ZipOutputStream(output).use { zip ->
        if (attachments.size > MAX_DIAGNOSTIC_ATTACHMENTS) throw DiagnosticAttachmentLimitException()
        zip.putText("tv-tools-diagnostics.txt", report)
        layoutSnapshot?.let { zip.putText(RemoteLayoutAttachment.FILE_NAME, it) }
        var remainingBytes = MAX_DIAGNOSTIC_TOTAL_BYTES
        attachments.forEachIndexed { index, attachment ->
            checkActive()
            val name = diagnosticAttachmentName(attachment.displayName)
            val fileLimit = minOf(MAX_DIAGNOSTIC_ATTACHMENT_BYTES, remainingBytes)
            zip.putNextEntry(ZipEntry("attachments/${index + 1}-$name"))
            remainingBytes -= attachment.open().use { input ->
                copyDiagnosticAttachment(input, zip, fileLimit, checkActive)
            }
            zip.closeEntry()
        }
    }
}

private fun ZipOutputStream.putText(name: String, content: String) {
    putNextEntry(ZipEntry(name))
    write(content.toByteArray(Charsets.UTF_8))
    closeEntry()
}

internal fun copyDiagnosticAttachment(
    input: InputStream,
    output: OutputStream,
    byteLimit: Long,
    checkActive: () -> Unit,
): Long {
    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
    var byteCount = 0L
    while (true) {
        checkActive()
        // Read at most one byte over the remaining limit to tell EOF from an oversized file.
        val request = minOf(buffer.size.toLong(), byteLimit - byteCount + 1).toInt()
        val read = input.read(buffer, 0, request)
        if (read < 0) return byteCount
        if (read == 0) throw IOException("Attachment stream made no progress")
        if (read > byteLimit - byteCount) throw DiagnosticAttachmentLimitException()
        output.write(buffer, 0, read)
        byteCount += read
    }
}
