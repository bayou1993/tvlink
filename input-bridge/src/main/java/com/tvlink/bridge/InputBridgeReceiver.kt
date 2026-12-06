package com.tvlink.bridge

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Base64

/**
 * 手机侧 `am broadcast -a com.tvlink.bridge.ACTION_INPUT --es b64 <base64>`
 * 把任意文本（含中文）送进本进程，解码后走 BridgeBus 提交到当前焦点输入框。
 */
class InputBridgeReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val b64 = intent.getStringExtra(EXTRA_B64) ?: return
        val text = runCatching {
            String(Base64.decode(b64, Base64.DEFAULT), Charsets.UTF_8)
        }.getOrNull() ?: return
        BridgeBus.commitText(text)
    }

    companion object {
        const val ACTION_INPUT = "com.tvlink.bridge.ACTION_INPUT"
        const val EXTRA_B64 = "b64"
    }
}