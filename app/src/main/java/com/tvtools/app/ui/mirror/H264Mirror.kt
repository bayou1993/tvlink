package com.tvtools.app.ui.mirror

import android.content.Context
import android.media.MediaCodec
import android.media.MediaFormat
import android.util.Log
import android.view.Surface
import androidx.annotation.StringRes
import com.tvtools.app.R
import com.tvtools.app.adb.AdbClient
import io.github.muntashirakon.adb.AdbStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.nio.ByteBuffer

/** Size/bitrate presets. Lower is smoother on cheap TV Wi-Fi. */
enum class MirrorQuality(@StringRes val labelRes: Int, val width: Int, val height: Int, val bitRate: Int) {
    FAST(R.string.mirror_quality_fast, 640, 360, 800_000),
    BALANCED(R.string.mirror_quality_balanced, 854, 480, 1_200_000),
    SHARP(R.string.mirror_quality_sharp, 1280, 720, 2_000_000),
}

/**
 * Streams `screenrecord` H.264 to a Surface via MediaCodec.
 *
 * `screenrecord` starts with SPS/PPS/IDR; those are used as csd-0 and the rest
 * of the Annex-B stream is fed to the decoder. This replaces the ~1 fps
 * screencap/PNG path with a low-resolution video stream.
 */
internal class MirrorStream(
    private val context: Context,
    private val adb: AdbClient,
    private val quality: MirrorQuality,
    private val surface: Surface,
    private val onFrame: () -> Unit,
    private val onError: (String) -> Unit,
) {
    private var stream: AdbStream? = null
    private var codec: MediaCodec? = null
    private var decoderJob: Job? = null

    @Volatile
    private var stopped = false

    /** Returns true when the stream ended normally (time limit), false on error. */
    suspend fun run(): Boolean = withContext(Dispatchers.IO) {
        try {
            val command = "screenrecord --output-format=h264 " +
                "--size ${quality.width}x${quality.height} " +
                "--bit-rate ${quality.bitRate} --time-limit 180 -"
            var s = runCatching {
                Log.e(TAG, "opening exec stream")
                adb.openExecStream(command)
            }.getOrElse {
                Log.e(TAG, "exec stream failed (${it.message}); trying shell")
                adb.openCommandStream(command)
            }
            stream = s
            Log.e(TAG, "stream open, reading header")
            var reader = H264NalReader(s.openInputStream())
            var header = withTimeoutOrNull(7_000) {
                withContext(Dispatchers.IO) { readHeader(reader) }
            }
            if (header == null) {
                // Some ADB builds accept `exec:` but cannot run screenrecord
                // through it. Retry the PTY shell path before giving up.
                Log.e(TAG, "no header on first stream; retrying shell")
                runCatching { s.close() }
                s = adb.openCommandStream(command)
                stream = s
                reader = H264NalReader(s.openInputStream(), stripCr = true)
                header = withTimeoutOrNull(7_000) {
                    withContext(Dispatchers.IO) { readHeader(reader) }
                }
            }
            val parsed = header ?: throw IOException(context.getString(R.string.mirror_missing_header))
            Log.e(
                TAG,
                "header sps=${parsed.sps.size} pps=${parsed.pps.size} idr=${parsed.firstIdr.size}",
            )
            val decoder = MediaCodec.createDecoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
            val format = MediaFormat.createVideoFormat(
                MediaFormat.MIMETYPE_VIDEO_AVC,
                quality.width,
                quality.height,
            )
            format.setByteBuffer("csd-0", ByteBuffer.wrap(parsed.sps + parsed.pps))
            format.setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 2 * 1024 * 1024)
            decoder.configure(format, surface, null, 0)
            decoder.start()
            codec = decoder
            Log.e(TAG, "decoder started ${quality.width}x${quality.height}")
            val queue = Channel<ByteArray>(48)
            // Some TV decoders only emit output after they see a second access
            // unit. Re-sending the first IDR is harmless (same picture) and makes
            // the first frame appear even when the TV screen is static.
            queue.trySend(parsed.firstIdr)
            queue.trySend(parsed.firstIdr)
            decoderJob = CoroutineScope(Dispatchers.Default).launch {
                try {
                    decodeLoop(decoder, queue)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // Teardown can also throw while the codec is being released;
                    // only report a real decoder failure before that.
                    if (!stopped) {
                        val detail = e.message ?: context.getString(R.string.unknown_result)
                        onError(context.getString(R.string.mirror_decoder_error, detail))
                        stop()
                    }
                }
            }
            var nals = 0
            var logMs = android.os.SystemClock.elapsedRealtime()
            while (!stopped) {
                val nal = reader.next() ?: break
                nals++
                queue.send(nal)
                val now = android.os.SystemClock.elapsedRealtime()
                if (now - logMs >= 5_000) {
                    Log.e(TAG, "rate reader nals=$nals/5s")
                    nals = 0
                    logMs = now
                }
            }
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!stopped) onError(e.message ?: context.getString(R.string.mirror_stream_failed))
            false
        } finally {
            stop()
        }
    }

    private fun readHeader(reader: H264NalReader): Header {
        var sps: ByteArray? = null
        var pps: ByteArray? = null
        while (true) {
            val nal = reader.next() ?: throw IOException(context.getString(R.string.mirror_ended_before_sps_pps))
            if (nal.size < 5) continue
            when (nal[4].toInt() and 0x1F) {
                7 -> sps = nal
                8 -> pps = nal
                5 -> {
                    val s = sps
                    val p = pps
                    if (s != null && p != null) return Header(s, p, nal)
                }
            }
        }
    }

    private suspend fun decodeLoop(decoder: MediaCodec, queue: Channel<ByteArray>) {
        val info = MediaCodec.BufferInfo()
        var ptsUs = 0L
        var outputs = 0
        var fed = 0
        var dropped = 0
        var logMs = android.os.SystemClock.elapsedRealtime()
        while (currentCoroutineContext().isActive) {
            var worked = false
            val nal = queue.tryReceive().getOrNull()
            if (nal != null) {
                val inputIndex = decoder.dequeueInputBuffer(10_000)
                if (inputIndex >= 0) {
                    val buffer = decoder.getInputBuffer(inputIndex)
                    if (buffer != null) {
                        buffer.clear()
                        buffer.put(nal)
                        decoder.queueInputBuffer(inputIndex, 0, nal.size, ptsUs, 0)
                        ptsUs += 33_000
                        fed++
                        worked = true
                    } else {
                        dropped++
                    }
                } else {
                    dropped++
                }
            }

            var outputIndex = decoder.dequeueOutputBuffer(info, 0)
            while (outputIndex >= 0) {
                decoder.releaseOutputBuffer(outputIndex, true)
                outputs++
                if (outputs == 1) {
                    Log.e(TAG, "decoded first frame (size=${info.size})")
                }
                onFrame()
                worked = true
                outputIndex = decoder.dequeueOutputBuffer(info, 0)
            }
            if (!worked) delay(4)
            val now = android.os.SystemClock.elapsedRealtime()
            if (now - logMs >= 5_000) {
                Log.e(TAG, "rate decoder fed=$fed dropped=$dropped outputs=$outputs/5s")
                fed = 0
                dropped = 0
                outputs = 0
                logMs = now
            }
        }
    }

    fun stop() {
        stopped = true
        decoderJob?.cancel()
        decoderJob = null
        try {
            stream?.close()
        } catch (_: Exception) {
        }
        stream = null
        // Reap the remote screenrecord: once the phone side closes the stream it
        // blocks writing into a dead socket and can sit on the TV's encoder for
        // the whole time limit, starving the next mirror session.
        CoroutineScope(Dispatchers.IO).launch {
            runCatching { adb.exec("pkill -f screenrecord") }
        }
        try {
            codec?.stop()
        } catch (_: Exception) {
        }
        try {
            codec?.release()
        } catch (_: Exception) {
        }
        codec = null
    }

    private data class Header(
        val sps: ByteArray,
        val pps: ByteArray,
        val firstIdr: ByteArray,
    )

    private companion object {
        const val TAG = "H264Mirror"
    }
}

/**
 * Splits an Annex-B H.264 stream into NAL units, each normalised to a
 * four-byte start code. Reads through a buffered stream, so it is cheap.
 */
internal class H264NalReader(
    input: InputStream,
    private val stripCr: Boolean = false,
) {

    private val stream = BufferedInputStream(input, 64 * 1024)
    private val current = ByteArrayOutputStream()
    private var started = false
    private var zeros = 0

    fun next(): ByteArray? {
        while (true) {
            val b = stream.read()
            if (b < 0) {
                val last = if (started && current.size() > 4) current.toByteArray() else null
                current.reset()
                started = false
                zeros = 0
                return last
            }
            // A PTY shell stream inserts CR before every LF. Strip those bytes so
            // the fallback path does not feed corrupted NALs to MediaCodec.
            if (stripCr && b == 13) continue
            if (b == 0) {
                zeros++
                if (started) current.write(0)
                continue
            }
            if (b == 1 && zeros >= 2) {
                val previous = if (started) current.toByteArray() else null
                current.reset()
                current.write(0)
                current.write(0)
                current.write(0)
                current.write(1)
                started = true
                zeros = 0
                if (previous != null) {
                    var end = previous.size
                    while (end > 0 && previous[end - 1] == 0.toByte()) end--
                    if (end > 4) return previous.copyOfRange(0, end)
                }
                continue
            }
            zeros = 0
            if (started) current.write(b)
        }
    }
}
