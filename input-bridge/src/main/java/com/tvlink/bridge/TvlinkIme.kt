package com.tvlink.bridge

import android.view.inputmethod.EditorInfo
import android.inputmethodservice.InputMethodService

/**
 * 极简辅助输入法：无候选词 UI，仅作为文本注入通道。
 * 手机 TVLink `ime set` 它之后，任何 EditText 聚焦时它接管输入；
 * InputBridgeReceiver 收到 Base64 文本 → BridgeBus.commitText 直达焦点框。
 */
class TvlinkIme : InputMethodService() {

    override fun onCreate() {
        super.onCreate()
        BridgeBus.ime = this
    }

    override fun onDestroy() {
        if (BridgeBus.ime === this) BridgeBus.ime = null
        super.onDestroy()
    }

    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        // 保持视图激活即可；不弹候选窗、不抢焦点。
        super.onStartInputView(info, restarting)
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        super.onFinishInputView(finishingInput)
    }

    /** 不显示输入法候选视图（无 UI，纯注入通道）。 */
    override fun onEvaluateInputViewShown(): Boolean = false
}