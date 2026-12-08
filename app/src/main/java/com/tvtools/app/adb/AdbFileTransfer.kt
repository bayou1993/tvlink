package com.tvtools.app.adb

import java.io.EOFException
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

internal const val FILE_UPLOAD_READY = "TVTOOLS_FILE_READY"
internal const val FILE_UPLOAD_SAVED = "TVTOOLS_FILE_SAVED"
internal const val FILE_UPLOAD_SAVED_FALLBACK = "TVTOOLS_FILE_SAVED_FALLBACK"

/** Read an exact byte count on a raw stream and acknowledge the saved file before closing. */
internal fun fileUploadCommand(
    remotePath: String,
    stagingPath: String,
    bytes: Long,
    fallbackPath: String?,
): String = buildList {
    // A suffix keeps command substitution from stripping a filename's trailing newlines.
    add("target=${adbShellQuote("$remotePath.")}")
    add("target=\${target%.}")
    add("tmp=${adbShellQuote(stagingPath)}")
    add("saved='$FILE_UPLOAD_SAVED'")
    if (fallbackPath != null) {
        add("if [ -e \"\$target\" ] || [ -L \"\$target\" ]; then " +
            "target=${adbShellQuote("$fallbackPath.")}; target=\${target%.}; " +
            "saved='$FILE_UPLOAD_SAVED_FALLBACK'; fi")
    }
    add("[ ! -d \"\$target\" ] || exit 1")
    add("trap 'rm -f \"\$tmp\"' EXIT")
    add(": > \"\$tmp\" || exit 1")
    add("printf '%s\\n' '$FILE_UPLOAD_READY'")
    add("head -c $bytes > \"\$tmp\" || exit 1")
    add("[ \"\$(stat -c %s \"\$tmp\")\" = '$bytes' ] || exit 1")
    if (fallbackPath == null) {
        add("[ ! -d \"\$target\" ] && mv -f \"\$tmp\" \"\$target\" || exit 1")
    } else {
        add("mv -nT \"\$tmp\" \"\$target\" && [ ! -e \"\$tmp\" ] || exit 1")
    }
    add("printf '%s\\n' \"\$saved\"")
}.joinToString("; ")

/** Write one negotiated transport payload at a time so libadb waits for each ADB acknowledgment. */
internal fun copyAdbFilePayload(
    input: InputStream,
    output: OutputStream,
    bytes: Long,
    maxPayload: Int,
    onProgress: (Long) -> Unit,
) {
    require(bytes >= 0)
    val buffer = ByteArray(maxPayload.coerceIn(1, 64 * 1024))
    var sent = 0L
    while (sent < bytes) {
        // runInterruptible interrupts this thread when the install job is cancelled.
        if (Thread.currentThread().isInterrupted) throw InterruptedException("Transfer cancelled")
        val count = input.read(buffer, 0, minOf(bytes - sent, buffer.size.toLong()).toInt())
        if (count <= 0) throw EOFException("File ended after $sent of $bytes bytes")
        output.write(buffer, 0, count)
        output.flush()
        sent += count
        onProgress(sent)
    }
}

internal class AdbFileTransferStalled : IOException("The file transfer stopped making progress.")
private class AdbFileTransferIdleCancellation : CancellationException("ADB file transfer idle deadline")

/**
 * Set a deadline for each period without progress. A slow link can continue transferring
 * indefinitely while it still moves bytes. Cancellation affects only this operation.
 */
internal suspend fun <T> withAdbFileTransferTimeout(
    idleTimeoutMs: Long,
    cancellationGraceMs: Long = 3_000,
    onUnresponsive: suspend () -> Unit = {},
    onCancel: suspend () -> Unit = onUnresponsive,
    operation: suspend (progress: () -> Unit) -> T,
): T = coroutineScope {
    val activity = Channel<Unit>(Channel.CONFLATED)
    val work = async {
        try {
            operation { activity.trySend(Unit) }
        } catch (failure: IOException) {
            // libadb wraps InterruptedException from its wait loops in IOException.
            ensureActive()
            throw failure
        }
    }
    val watchdog = launch {
        while (withTimeoutOrNull(idleTimeoutMs) { activity.receive() } != null) {
            // Each completed chunk starts a fresh idle window.
        }
        work.cancel(AdbFileTransferIdleCancellation())
        // An interrupted stream wait usually exits immediately. A socket write may need
        // its transport closed to unblock, but only after this transfer has actually stalled.
        if (withTimeoutOrNull(cancellationGraceMs) { work.join(); true } != true) onUnresponsive()
    }
    try {
        work.await()
    } catch (failure: CancellationException) {
        if (failure is AdbFileTransferIdleCancellation) {
            ensureActive()
            throw AdbFileTransferStalled()
        }
        // Navigation can cancel this scope while a socket write ignores thread interruption.
        withContext(NonCancellable) {
            // Cancellation by navigation is not a stalled TV. Closing the stream is handled by
            // the operation's own finally block, so keep the shared session usable.
            if (withTimeoutOrNull(cancellationGraceMs) { work.join(); true } != true) onCancel()
        }
        throw failure
    } finally {
        watchdog.cancel()
        activity.cancel()
    }
}
