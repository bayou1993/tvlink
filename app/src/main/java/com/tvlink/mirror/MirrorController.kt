package com.tvlink.mirror

import android.content.Context
import android.view.Surface
import com.tvlink.adb.AdbRepository
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class MirrorUi(
    val phase: String,
    val detail: String? = null,
    val videoWidth: Int = 0,
    val videoHeight: Int = 0,
)

/** 镜像控制器：server 推送 → 会话建立 → 读循环喂流；触摸/按键走控制通道。 */
class MirrorController(
    context: Context,
    private val repository: AdbRepository,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val stopScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _ui = MutableStateFlow(MirrorUi(phase = "准备镜像…"))
    val ui: StateFlow<MirrorUi> = _ui.asStateFlow()

    private var readerJob: Job? = null
    private var session: ScrcpySession? = null
    private val serverJar: File = File(context.cacheDir, "tvlink-scrcpy-server.jar")

    @Volatile
    var running = false
        private set

    fun start(surface: Surface) {
        if (running) {
            session?.setSurface(surface)
            return
        }
        running = true
        scope.launch { doStart(surface) }
    }

    private suspend fun doStart(surface: Surface) {
        val adb =
            repository.sessionOrNull()
                ?: return fail("电视未连接", "先去「设备连接」页连上电视再开镜像")
        _ui.update { it.copy(phase = "推送 scrcpy-server…", detail = null) }
        if (!serverJar.exists() || serverJar.length() < 40_96) {
            runCatching {
                context.assets.open(ScrcpyConstants.ServerAssetPath).use { input ->
                    serverJar.outputStream().use { output -> input.copyTo(output) }
                }
            }.onFailure { return fail("server 资源读取失败", it.message) }
        }
        if (!adb.push(serverJar, ScrcpyConstants.RemoteServerPath)) {
            return fail("scrcpy-server 推送失败", "检查电视 /data/local/tmp 可写")
        }
        android.util.Log.w("tvlink", "mirror pushed")
        _ui.update { it.copy(phase = "建立镜像通道…") }
        readerJob = scope.launch { adb.readLoop { running } }
        val started =
            runCatching {
                ScrcpySession.start(
                    adb = adb,
                    surface = surface,
                    scope = scope,
                    onVideoSize = { width, height ->
                        _ui.update { it.copy(videoWidth = width, videoHeight = height) }
                    },
                    onError = { error, tail ->
                        fail(error.message ?: "镜像流中断", tail.ifBlank { null })
                    },
                )
            }
        started.onSuccess {
            session = it
            it.start()
            _ui.update {
                it.copy(
                    phase = if (it.videoWidth > 0) "镜像中" else "镜像中（等待首帧）",
                    detail = null,
                )
            }
        }.onFailure { error ->
            android.util.Log.w("tvlink", "mirror start err=${'$'}{error.javaClass.simpleName}", error)
            fail(error.message ?: "镜像启动失败", error.cause?.message)
        }
    }

    private fun fail(phase: String, detail: String?) {
        android.util.Log.w("tvlink", "mirror fail phase=$phase detail=$detail")
        running = false
        session = null
        readerJob?.cancel()
        readerJob = null
        _ui.update { it.copy(phase = phase, detail = detail) }
    }

    fun stop() {
        android.util.Log.w("tvlink", "mirror stop called")
        running = false
        val s = session
        session = null
        readerJob?.cancel()
        readerJob = null
        stopScope.launch {
            s?.stop()
            scope.cancel()
        }
    }

    fun setSurface(surface: Surface) = session?.setSurface(surface)

    fun clearSurface() = session?.clearSurface()

    fun sendTouch(event: MirrorTouchEvent) = session?.controlClient?.sendTouch(event)

    fun sendKey(keyCode: Int) = session?.controlClient?.sendKey(keyCode)

    fun sendText(text: String) = session?.controlClient?.sendText(text)

    private val context: Context = context
}