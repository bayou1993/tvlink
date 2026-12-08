package com.tvtools.app.ui.tweaks

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tvtools.app.AppServices
import com.tvtools.app.R
import com.tvtools.app.TvToolsApp
import com.tvtools.app.data.ScreenshotStore
import com.tvtools.app.data.TvTweaks
import com.tvtools.app.data.TweaksUiState
import com.tvtools.app.data.parseAndroidMajor
import com.tvtools.app.data.parseAnimationScales
import com.tvtools.app.data.parsePrivateDns
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import java.io.IOException

/** Drives the TV tweaks screen. Every ADB call is made from [Dispatchers.IO]. */
class TweaksViewModel : ViewModel() {

    private val context: Context get() = TvToolsApp.instance
    private val adb = AppServices.adb

    private val _ui = MutableStateFlow(TweaksUiState())
    val ui: StateFlow<TweaksUiState> = _ui.asStateFlow()

    init {
        load()
    }

    fun load() {
        if (!adb.isConnected) {
            _ui.update { it.copy(connected = false, loading = false) }
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            _ui.update { it.copy(loading = true, connected = true, error = null) }
            fetchState()
        }
    }

    private suspend fun fetchState(): Boolean {
        val text = try {
            readStateText()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            _ui.update {
                it.copy(
                    loading = false,
                    connected = adb.isConnected,
                    error = context.getString(R.string.tweaks_load_failed, messageOf(e)),
                )
            }
            return false
        }
        val dns = parsePrivateDns(text)
        val animation = parseAnimationScales(text)
        val major = parseAndroidMajor(text)
        _ui.update {
            it.copy(
                loading = false,
                connected = adb.isConnected,
                androidMajor = major,
                dnsSupported = major == null || major >= 9,
                privateDnsOn = dns.first,
                privateDnsHost = dns.second,
                animationsFast = animation.first,
                animationScale = animation.second.first,
                error = null,
            )
        }
        return true
    }

    /** One shell call on modern shells, with the older sequential path kept as a fallback. */
    private suspend fun readStateText(): String {
        val combined = adb.exec(TvTweaks.READ_COMMAND, timeoutMs = 20_000)
        val lines = combined.replace("\r\n", "\n").lines().map { it.trim() }
        if (lines.any { it in TvTweaks.MARKERS }) return combined
        val mode = adb.exec(TvTweaks.READ_DNS_MODE, timeoutMs = 10_000).trim()
        val host = adb.exec(TvTweaks.READ_DNS_SPECIFIER, timeoutMs = 10_000).trim()
        val scales = adb.exec(TvTweaks.READ_ANIMATION_SCALES, timeoutMs = 10_000)
            .replace("\r\n", "\n").trim()
        val android = adb.exec(TvTweaks.READ_ANDROID, timeoutMs = 10_000).trim()
        return listOf(
            TvTweaks.MARK_DNS, mode,
            TvTweaks.MARK_HOST, host,
            TvTweaks.MARK_ANIM, scales,
            TvTweaks.MARK_ANDROID, android,
        ).joinToString("\n")
    }

    /**
     * Private DNS reconfigures the TV's network stack, so the ADB link can drop for a few
     * seconds. Reconnect and re-read instead of showing a hard failure the user cannot clear.
     */
    private suspend fun fetchStateAfterNetworkChange(): Boolean {
        repeat(6) { attempt ->
            if (attempt > 0) {
                delay(3_000)
                val device = adb.connectedDevice ?: adb.previousDevice
                if (!adb.isConnected && device != null) {
                    runCatching { adb.connect(device.host, device.port) }
                }
            }
            if (fetchState()) return true
            // Stay on the tweaks screen while the TV's network stack comes back.
            _ui.update { it.copy(error = null, loading = true, connected = true) }
        }
        _ui.update { it.copy(loading = false, connected = adb.isConnected) }
        return false
    }

    fun setPrivateDns(enabled: Boolean) {
        val state = _ui.value
        if (!state.connected || state.busyAction != null || !state.dnsSupported) return
        viewModelScope.launch(Dispatchers.IO) {
            _ui.update { it.copy(busyAction = BUSY_DNS, error = null, message = null) }
            val command = if (enabled) TvTweaks.SET_DNS_ON else TvTweaks.SET_DNS_OFF
            val result = execChecked(command, timeoutMs = 15_000)
            val failure = result.exceptionOrNull()
            if (failure != null) {
                // Keep the switch as it was: the TV refused or could not be reached.
                _ui.update {
                    it.copy(
                        busyAction = null,
                        error = context.getString(R.string.tweaks_dns_failed, detail(failure, "")),
                    )
                }
                return@launch
            }
            val reread = fetchStateAfterNetworkChange()
            _ui.update {
                it.copy(
                    busyAction = null,
                    loading = false,
                    message = if (reread) context.getString(
                        if (enabled) R.string.tweaks_dns_enabled else R.string.tweaks_dns_disabled,
                    ) else null,
                    error = if (reread) null else it.error,
                )
            }
        }
    }

    fun setFastAnimations(enabled: Boolean) {
        if (!_ui.value.connected || _ui.value.busyAction != null) return
        viewModelScope.launch(Dispatchers.IO) {
            _ui.update { it.copy(busyAction = BUSY_ANIMATIONS, error = null, message = null) }
            val command = if (enabled) TvTweaks.SET_ANIMATIONS_ON else TvTweaks.SET_ANIMATIONS_OFF
            val result = execChecked(command, timeoutMs = 15_000)
            val failure = result.exceptionOrNull()
            if (failure != null) {
                _ui.update {
                    it.copy(
                        busyAction = null,
                        error = context.getString(R.string.tweaks_animations_failed, detail(failure, "")),
                    )
                }
                return@launch
            }
            val reread = fetchState()
            _ui.update {
                it.copy(
                    busyAction = null,
                    message = if (reread) context.getString(R.string.tweaks_animations_done) else null,
                )
            }
        }
    }

    fun clearCaches() {
        if (!_ui.value.connected || _ui.value.busyAction != null) return
        viewModelScope.launch(Dispatchers.IO) {
            _ui.update { it.copy(busyAction = BUSY_CACHES, error = null, message = null) }
            val result = execChecked(TvTweaks.TRIM_CACHES, timeoutMs = 30_000)
            val failure = result.exceptionOrNull()
            _ui.update {
                it.copy(
                    busyAction = null,
                    message = if (failure == null) {
                        context.getString(R.string.tweaks_caches_cleared)
                    } else {
                        context.getString(R.string.tweaks_caches_failed, detail(failure, ""))
                    },
                )
            }
        }
    }

    fun takeScreenshot() {
        if (!_ui.value.connected || _ui.value.busyAction != null) return
        viewModelScope.launch(Dispatchers.IO) {
            _ui.update { it.copy(busyAction = BUSY_SCREENSHOT, error = null, message = null) }
            val file = File(File(context.cacheDir, "tweaks"), "tv_screenshot.png")
            val failure = try {
                file.parentFile?.mkdirs()
                adb.screencap(file)
                if (ScreenshotStore.save(context, file, adb.connectedDevice?.preferencesHost) == null) {
                    IOException(context.getString(R.string.tweaks_error_unknown))
                } else null
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                e
            }
            _ui.update {
                it.copy(
                    busyAction = null,
                    message = if (failure == null) {
                        context.getString(R.string.tweaks_screenshot_saved)
                    } else {
                        context.getString(R.string.tweaks_screenshot_failed, detail(failure, ""))
                    },
                )
            }
        }
    }

    fun restartTv() {
        if (!_ui.value.connected || _ui.value.busyAction != null) return
        viewModelScope.launch(Dispatchers.IO) {
            _ui.update { it.copy(busyAction = BUSY_RESTART, error = null, message = null) }
            val failure = try {
                adb.rebootTv()
                null
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                e
            }
            _ui.update {
                it.copy(
                    busyAction = null,
                    connected = if (failure == null) false else adb.isConnected,
                    message = if (failure == null) {
                        context.getString(R.string.tweaks_restart_done)
                    } else {
                        context.getString(R.string.tweaks_restart_failed, detail(failure, ""))
                    },
                )
            }
        }
    }

    fun sleepTv() {
        if (!_ui.value.connected || _ui.value.busyAction != null) return
        viewModelScope.launch(Dispatchers.IO) {
            _ui.update { it.copy(busyAction = BUSY_SLEEP, error = null, message = null) }
            val result = execChecked(TvTweaks.SLEEP, timeoutMs = 10_000)
            val failure = result.exceptionOrNull()
            _ui.update {
                it.copy(
                    busyAction = null,
                    message = if (failure == null) {
                        context.getString(R.string.tweaks_sleep_done)
                    } else {
                        context.getString(R.string.tweaks_sleep_failed, detail(failure, ""))
                    },
                )
            }
        }
    }

    fun consumeMessage() = _ui.update { it.copy(message = null) }

    private suspend fun execChecked(command: String, timeoutMs: Long): Result<String> = try {
        val output = adb.exec(command, timeoutMs = timeoutMs, detachOnTimeout = false)
        if (isErrorOutput(output)) {
            Result.failure(IOException(output.trim().take(200)))
        } else {
            Result.success(output)
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Result.failure(e)
    }

    private fun isErrorOutput(output: String): Boolean {
        val lower = output.lowercase()
        return listOf("error:", "bad key", "permission denied", "failed", "read-only", "readonly")
            .any { lower.contains(it) }
    }

    private fun detail(error: Throwable?, output: String): String {
        if (error != null) return messageOf(error)
        return output.replace("\r\n", "\n").lineSequence()
            .map { it.trim() }.filter { it.isNotBlank() }.firstOrNull()?.take(160)
            ?: context.getString(R.string.tweaks_error_unknown)
    }

    private fun messageOf(error: Throwable): String =
        error.localizedMessage?.takeIf { it.isNotBlank() } ?: error.javaClass.simpleName

    companion object {
        const val BUSY_DNS = "dns"
        const val BUSY_ANIMATIONS = "animations"
        const val BUSY_CACHES = "caches"
        const val BUSY_SCREENSHOT = "screenshot"
        const val BUSY_RESTART = "restart"
        const val BUSY_SLEEP = "sleep"
    }
}
