package com.tvlink.mirror

import android.view.KeyEvent
import com.tvlink.adb.AdbSession.RawStream

/** 控制通道客户端：触摸/按键/剪贴板/重置视频（移植自 skyadb）。 */
class ScrcpyControlClient(
    private val stream: RawStream,
) {
    private val lock = Any()

    @Volatile
    var videoWidth: Int = 0
        private set

    @Volatile
    var videoHeight: Int = 0
        private set

    fun updateVideoSize(width: Int, height: Int) {
        videoWidth = width
        videoHeight = height
    }

    fun sendTouch(event: MirrorTouchEvent) {
        val width = videoWidth
        val height = videoHeight
        val action = ScrcpyProtocol.motionAction(event.actionMasked) ?: return
        val point =
            MirrorCoordinateMapper.map(
                x = event.x,
                y = event.y,
                surfaceWidth = event.surfaceWidth,
                surfaceHeight = event.surfaceHeight,
                videoWidth = width,
                videoHeight = height,
            ) ?: return

        send(
            ScrcpyProtocol.touch(
                action = action,
                pointerId = event.pointerId.toLong(),
                x = point.x,
                y = point.y,
                screenWidth = point.screenWidth,
                screenHeight = point.screenHeight,
                pressure = event.pressure,
                actionButton = event.actionButton,
                buttons = event.buttons,
            ),
        )
    }

    fun sendKey(keyCode: Int) {
        synchronized(lock) {
            stream.write(ScrcpyProtocol.keyEvent(KeyEvent.ACTION_DOWN, keyCode))
            stream.write(ScrcpyProtocol.keyEvent(KeyEvent.ACTION_UP, keyCode))
        }
    }

    fun sendText(text: String) {
        if (text.isEmpty()) return
        send(ScrcpyProtocol.setClipboard(text = text, paste = true))
    }

    fun resetVideo() {
        send(ScrcpyProtocol.resetVideo())
    }

    fun sendBackOrScreenOn() {
        synchronized(lock) {
            stream.write(ScrcpyProtocol.backOrScreenOn())
            stream.write(ScrcpyProtocol.backOrScreenOn(KeyEvent.ACTION_UP))
        }
    }

    private fun send(bytes: ByteArray) {
        synchronized(lock) { stream.write(bytes) }
    }
}