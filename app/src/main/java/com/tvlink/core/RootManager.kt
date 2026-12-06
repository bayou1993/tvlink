package com.tvlink.core

import android.content.Context
import com.tvlink.TvLink
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * Root 探测与执行：`su -c id` 一次探测、进程内缓存；
 * iptables NAT 规则（445→4445）用于 SMB 共享的 Root 增强。
 *
 * 无 Root 时一切照旧：SMB 开关置灰、深扫菜单隐藏，UI 给出提示。
 */
class RootManager(private val context: Context) {

    sealed interface State {
        data object Unknown : State
        data class Granted(val uid: Int) : State
        data object Denied : State
    }

    private val _state = MutableStateFlow<State>(State.Unknown)
    val state: StateFlow<State> = _state.asStateFlow()

    val isRooted: Boolean get() = _state.value is State.Granted

    data class SuResult(val exitCode: Int, val stdout: String, val stderr: String)

    /** 探测 root（幂等；已 Granted/Denied 时直接返回缓存）。 */
    suspend fun probe(): State = withContext(Dispatchers.IO) {
        val cached = _state.value
        if (cached is State.Granted || cached is State.Denied) return@withContext cached
        val r = suExec("id", 6_000)
        val next = if (r != null && r.exitCode == 0 && Regex("uid=(\\d+)").find(r.stdout)?.groupValues?.get(1)?.toIntOrNull() == 0) {
            State.Granted(0)
        } else {
            State.Denied
        }
        android.util.Log.w("tvlink", "root probe=${'$'}next su=${'$'}{r?.exitCode} out=${'$'}{r?.stdout?.take(40)} err=${'$'}{r?.stderr?.take(40)}")
        _state.value = next
        next
    }

    /** 强制重新探测（设置页「重新检测」按钮）。 */
    suspend fun reprobe(): State {
        _state.value = State.Unknown
        return probe()
    }

    /**
     * 执行 `su -c <cmd>`。部分老电视用 iptables-legacy 之类的分名单，
     * 调用方可换命令前缀重试。
     */
    suspend fun suExec(cmd: String, timeoutMs: Long = 10_000): SuResult? = withContext(Dispatchers.IO) {
        try {
            val p = ProcessBuilder("su", "-c", cmd).start()
            val stdout = p.inputStream.readBytes().toString(Charsets.UTF_8)
            val stderr = p.errorStream.readBytes().toString(Charsets.UTF_8)
            val finished = withTimeoutOrNull(timeoutMs) {
                while (p.isAlive) TimeUnit.MILLISECONDS.sleep(20)
            }
            if (finished == null) {
                p.destroy()
                SuResult(-1, stdout, stderr + "\n[timeout]")
            } else {
                SuResult(p.exitValue(), stdout, stderr)
            }
        } catch (@Suppress("SwallowedException") e: IOException) {
            null // 没有 su 二进制
        }
    }

    // ─────────────────────────── iptables：445 → 4445 ───────────────────────────

    companion object {
        const val SMB_PORT = 4445
        private val IPTABLES_CANDIDATES = listOf("iptables", "iptables-legacy", "/sbin/iptables")
    }

    private val dnatRule = "-t nat PREROUTING -p tcp --dport 445 -j REDIRECT --to-ports $SMB_PORT"

    /** 确保 445→4445 的 DNAT 规则存在（幂等）。返回是否成功（需要 root）。 */
    suspend fun ensureDnat445(): Boolean {
        for (ipt in IPTABLES_CANDIDATES) {
            val check = suExec("$ipt -t nat -C PREROUTING -p tcp --dport 445 -j REDIRECT --to-ports $SMB_PORT", 5_000)
            if (check?.exitCode == 0) return true
            val add = suExec("$ipt -t nat -A PREROUTING -p tcp --dport 445 -j REDIRECT --to-ports $SMB_PORT", 5_000)
            if (add?.exitCode == 0) return true
        }
        return false
    }

    /** 尽力删除规则（停止 SMB 时调用；不存在也不报错）。 */
    suspend fun removeDnat445() {
        for (ipt in IPTABLES_CANDIDATES) {
            suExec("$ipt -t nat -D PREROUTING -p tcp --dport 445 -j REDIRECT --to-ports $SMB_PORT", 5_000)
        }
    }
}