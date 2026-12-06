package com.tvlink.mirror

import android.view.Surface
import com.tvlink.adb.AdbSession
import com.tvlink.adb.AdbSession.RawStream
import java.io.EOFException
import kotlin.random.Random
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 一条 scrcpy 镜像会话：server shell 日志流 + video socket + control socket。
 * 移植自 skyadb 的 ScrcpySession；socket 名 = scrcpy_<scid>，video→control 顺序，
 * dummy byte 仅第一路。
 */
class ScrcpySession
private constructor(
    private val serverStream: RawStream,
    private val controlStream: RawStream,
    val controlClient: ScrcpyControlClient,
    private val decoder: ScrcpyVideoDecoder,
    private val scope: CoroutineScope,
    private val logLines: ArrayDeque<String>,
    private val onError: (Throwable, String) -> Unit,
) {
    @Volatile private var stopping = false

    fun start() {
        scope.launch { readServerLogs() }
        scope.launch {
            runCatching { decoder.start() }
                .onFailure { error ->
                    if (!stopping && error !is CancellationException) {
                        onError(error, serverLogTail())
                    }
                }
        }
    }

    fun setSurface(surface: Surface) {
        decoder.setSurface(surface)
        scope.launch { controlClient.resetVideo() }
    }

    fun clearSurface() {
        decoder.clearSurface()
    }

    suspend fun stop() =
        withContext(NonCancellable) {
            stopping = true
            decoder.stop()
            runCatching { controlStream.close() }
            runCatching { serverStream.close() }
            scope.cancel()
            scope.coroutineContext[Job]?.join()
        }

    private fun serverLogTail(): String {
        return synchronized(logLines) {
            logLines.takeLast(ServerLogTailLines).joinToString("\n")
        }
    }

    private suspend fun readServerLogs() =
        withContext(Dispatchers.IO) {
            while (isActive) {
                val line =
                    try {
                        serverStream.readUtf8Line() ?: break
                    } catch (_: EOFException) {
                        break
                    } catch (_: Throwable) {
                        break
                    }
                synchronized(logLines) {
                    if (logLines.size >= 120) logLines.removeFirst()
                    logLines.addLast(line)
                }
            }
        }

    companion object {
        private const val ServerLogTailLines = 20

        suspend fun start(
            adb: AdbSession,
            surface: Surface,
            scope: CoroutineScope,
            options: ScrcpyOptions = ScrcpyOptions(),
            onVideoSize: (Int, Int) -> Unit,
            onError: (Throwable, String) -> Unit,
        ): ScrcpySession =
            withContext(Dispatchers.IO) {
                val scid = Random.nextInt(1, Int.MAX_VALUE).toUInt()
                val socketName = "scrcpy_${ScrcpyConstants.formatScid(scid)}"
                val logs = ArrayDeque<String>()
                val startCommand =
                    listOf(
                        "CLASSPATH=${ScrcpyConstants.RemoteServerPath}",
                        "app_process",
                        "/",
                        "com.genymobile.scrcpy.Server",
                        ScrcpyConstants.ServerVersion,
                        "scid=${ScrcpyConstants.formatScid(scid)}",
                        "log_level=info",
                        "video=true",
                        "audio=false",
                        "control=true",
                        "tunnel_forward=true",
                        "max_size=${options.maxSize}",
                        "max_fps=${options.maxFps}",
                        "video_bit_rate=${options.videoBitRate}",
                    ).joinToString(" ")
                val serverStream =
                    adb.openRaw("shell:$startCommand 2>&1")
                        ?: error("scrcpy server shell open failed")

                // 官方顺序：video → control；dummy byte 仅第一路。
                android.util.Log.w("tvlink", "mirror shell open")
                val videoStream =
                    openLocalAbstractWithRetry(adb, socketName, expectDummyByte = true)
                android.util.Log.w("tvlink", "mirror video stream open")
                val controlStream =
                    openLocalAbstractWithRetry(adb, socketName, expectDummyByte = false)

                // 协议握手：消费设备名与 codec id，再进入 demux。
                videoStream.readBytes(ScrcpyProtocol.DeviceNameLength)
                    ?: error("device name missing")
                val videoCodecId = videoStream.readInt()
                android.util.Log.w("tvlink", "mirror codec=$videoCodecId")
                val controlClient = ScrcpyControlClient(controlStream)
                val decoder =
                    ScrcpyVideoDecoder(
                        stream = videoStream,
                        codecId = videoCodecId,
                        surface = surface,
                        onVideoSize = { width, height ->
                            controlClient.updateVideoSize(width, height)
                            onVideoSize(width, height)
                        },
                    )
                ScrcpySession(
                    serverStream = serverStream,
                    controlStream = controlStream,
                    controlClient = controlClient,
                    decoder = decoder,
                    scope = scope,
                    logLines = logs,
                    onError = onError,
                )
            }

        private suspend fun openLocalAbstractWithRetry(
            adb: AdbSession,
            socketName: String,
            expectDummyByte: Boolean,
        ): RawStream {
            var lastError: Throwable? = null
            var tries = 0
            repeat(ScrcpyConstants.ConnectRetryCount) {
                tries++
                val stream = adb.openRaw("localabstract:$socketName")
                if (stream != null) {
                    if (expectDummyByte) {
                        // scrcpy 首路 socket 先发 1 字节 dummy（通常 0xFF），读掉即可
                        stream.readBytes(1) ?: throw EOFException("scrcpy dummy byte missing")
                    }
                    return stream
                }
                lastError = IllegalStateException("localabstract connect failed: $socketName")
                if (tries % 10 == 0) {
                    android.util.Log.w("tvlink", "mirror retry#$tries localabstract:$socketName")
                }
                delay(ScrcpyConstants.ConnectRetryDelayMillis)
            }
            throw IllegalStateException(
                "scrcpy socket connect failed: $socketName",
                lastError,
            )
        }
    }
}