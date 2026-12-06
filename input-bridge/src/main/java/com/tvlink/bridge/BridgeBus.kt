package com.tvlink.bridge

/**
 * 进程内总线：TvlinkIme 服务实例注册进来，
 * InputBridgeReceiver 收到手机广播后从这里拿到 InputConnection 提交文本。
 */
object BridgeBus {

    @Volatile
    var ime: TvlinkIme? = null

    /** 有活动输入连接就 commitText；没有则静默失败（IME 未被聚焦）。 */
    fun commitText(text: String): Boolean {
        val ic = ime?.currentInputConnection ?: return false
        return runCatching {
            ic.commitText(text, 1)
            true
        }.getOrDefault(false)
    }
}