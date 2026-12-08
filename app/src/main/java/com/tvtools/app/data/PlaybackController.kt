package com.tvtools.app.data

import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import com.tvtools.app.TvToolsApp
import com.tvtools.app.adb.AdbClient
import com.tvtools.app.media.MediaNotificationController
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Shared TV playback state and queue.
 *
 * The TV still does the actual decoding; this controller remembers the queue,
 * sends VIEW intents for the next/previous track and mirrors the TV's media
 * session so the mini-player works on every screen while the device is open.
 */
enum class MusicPlaybackIssue { CONNECTION, OPEN }

data class PlaybackState(
    val current: MusicItem? = null,
    val nowPlaying: NowPlaying? = null,
    val queue: List<MusicItem> = emptyList(),
    val index: Int = -1,
    val active: Boolean = false,
    val preferencesHost: String? = null,
    val openingPath: String? = null,
    val issue: MusicPlaybackIssue? = null,
) {
    val title: String
        get() = nowPlaying?.title?.takeIf { it.isNotBlank() } ?: current?.title.orEmpty()

    val artist: String
        get() = nowPlaying?.artist?.takeIf { it.isNotBlank() } ?: current?.artist.orEmpty()

    val isPlaying: Boolean get() = nowPlaying?.isPlaying == true

    val durationMs: Long
        get() = nowPlaying?.durationMs?.takeIf { it > 0 } ?: current?.durationMs ?: 0L

    fun currentPositionMs(now: Long = System.currentTimeMillis()): Long {
        val np = nowPlaying ?: return 0L
        return np.currentPositionMs(now)
    }
}

class PlaybackController(private val adb: AdbClient) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val _state = MutableStateFlow(PlaybackState())
    val state = _state.asStateFlow()

    private var pollJob: Job? = null
    private var playJob: Job? = null
    private var foreground = true

    init {
        scope.launch {
            adb.connections.collect { device ->
                val current = _state.value
                if (current.preferencesHost == null) return@collect
                if (device == null) {
                    stopPolling()
                    _state.value = current.copy(active = false, nowPlaying = null)
                    MediaNotificationController.stop(TvToolsApp.instance)
                } else if (device.preferencesHost != current.preferencesHost) {
                    stop()
                } else {
                    refreshOnce()
                }
            }
        }
        ProcessLifecycleOwner.get().lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) {
                foreground = true
                if (_state.value.active) startPolling()
            }

            override fun onStop(owner: LifecycleOwner) {
                foreground = false
                stopPolling()
            }
        })
    }

    /** Play [item] and use [queue] for the next/previous buttons. */
    fun play(item: MusicItem, queue: List<MusicItem>, preferencesHost: String, replaceQueue: Boolean = false) {
        val existing = _state.value.takeIf { it.preferencesHost == preferencesHost }?.queue.orEmpty()
        val list = ((if (replaceQueue || existing.isEmpty()) queue else existing) + item).distinctBy { it.path }
        openTrack(item, list, preferencesHost)
    }

    /** One query when the Music screen opens, so an already-playing TV is detected. */
    fun refreshOnce() {
        scope.launch {
            refresh()
            if (_state.value.nowPlaying != null) startPolling()
        }
    }

    fun toggle() {
        _state.value.preferencesHost?.let(::toggle)
    }

    fun toggle(preferencesHost: String) = sendKeyAndRefresh(KEY_MEDIA_PLAY_PAUSE, preferencesHost)

    fun next() {
        _state.value.preferencesHost?.let(::next)
    }

    fun next(preferencesHost: String) {
        val s = _state.value
        if (s.preferencesHost != preferencesHost) return
        if (s.queue.isNotEmpty() && s.index < s.queue.lastIndex) {
            playAt(s.index + 1)
        } else {
            sendKeyAndRefresh(KEY_MEDIA_NEXT, preferencesHost)
        }
    }

    fun previous() {
        _state.value.preferencesHost?.let(::previous)
    }

    fun previous(preferencesHost: String) {
        val s = _state.value
        if (s.preferencesHost != preferencesHost) return
        if (s.queue.isNotEmpty() && s.index > 0) {
            playAt(s.index - 1)
        } else {
            sendKeyAndRefresh(KEY_MEDIA_PREV, preferencesHost)
        }
    }

    private fun playAt(index: Int) {
        val s = _state.value
        val item = s.queue.getOrNull(index) ?: return
        val target = s.preferencesHost ?: return
        openTrack(item, s.queue, target)
    }

    fun playAtPath(path: String, preferencesHost: String) {
        val s = _state.value
        if (s.preferencesHost == preferencesHost) playAt(s.queue.indexOfFirst { it.path == path })
    }

    private fun openTrack(item: MusicItem, queue: List<MusicItem>, preferencesHost: String) {
        var current = _state.value
        if (adb.connectedDevice?.preferencesHost != preferencesHost) {
            if (current.preferencesHost == preferencesHost) {
                _state.value = current.copy(issue = MusicPlaybackIssue.CONNECTION)
            }
            return
        }
        if (current.preferencesHost != preferencesHost) current = PlaybackState(preferencesHost = preferencesHost)
        playJob?.cancel()
        _state.value = current.copy(
            queue = queue,
            index = queue.indexOfFirst { it.path == current.current?.path },
            openingPath = item.path,
            issue = null,
        )
        playJob = scope.launch {
            try {
                adb.withDeviceSession(preferencesHost) { adb.playMusic(item.path, mimeOf(item)) }
                val state = _state.value
                _state.value = state.copy(
                    current = item,
                    nowPlaying = null,
                    index = state.queue.indexOfFirst { it.path == item.path },
                    active = true,
                    openingPath = null,
                )
                delay(700)
                refresh()
                startPolling()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val issue = if (e is AdbClient.SelectedSessionLost) MusicPlaybackIssue.CONNECTION else MusicPlaybackIssue.OPEN
                _state.value = _state.value.copy(openingPath = null, issue = issue)
            }
        }
    }

    fun enqueue(item: MusicItem, preferencesHost: String) {
        if (adb.connectedDevice?.preferencesHost != preferencesHost) return
        val s = _state.value.takeIf { it.preferencesHost == preferencesHost } ?: PlaybackState(preferencesHost = preferencesHost)
        if (s.queue.any { it.path == item.path }) return
        _state.value = s.copy(queue = s.queue + item)
    }

    /** Insert right after the currently playing track. */
    fun playNext(item: MusicItem, preferencesHost: String) {
        if (adb.connectedDevice?.preferencesHost != preferencesHost) return
        val s = _state.value.takeIf { it.preferencesHost == preferencesHost } ?: PlaybackState(preferencesHost = preferencesHost)
        if (s.current?.path == item.path) return
        val queue = s.queue.filterNot { it.path == item.path }.toMutableList()
        val newIndex = queue.indexOfFirst { it.path == s.current?.path }
        queue.add(newIndex + 1, item)
        _state.value = s.copy(queue = queue, index = newIndex)
    }

    fun removeFromQueue(path: String, preferencesHost: String) {
        val s = _state.value
        if (s.preferencesHost != preferencesHost) return
        val index = s.queue.indexOfFirst { it.path == path }
        if (index < 0) return
        val queue = s.queue.toMutableList().also { it.removeAt(index) }
        val newIndex = when {
            queue.isEmpty() -> -1
            index < s.index -> s.index - 1
            index == s.index -> s.index - 1
            else -> s.index
        }
        _state.value = s.copy(queue = queue, index = newIndex)
    }

    fun clearQueue(preferencesHost: String) {
        val s = _state.value
        if (s.preferencesHost == preferencesHost) _state.value = s.copy(queue = emptyList(), index = -1)
    }

    /** Hide the mini-player and stop polling. */
    fun stop() {
        playJob?.cancel()
        stopPolling()
        _state.value = PlaybackState()
        MediaNotificationController.stop(TvToolsApp.instance)
    }

    fun stop(preferencesHost: String) {
        if (_state.value.preferencesHost == preferencesHost) stop()
    }

    fun startTracking() {
        if (_state.value.active) startPolling()
    }

    fun stopTracking() {
        stopPolling()
    }

    private fun sendKeyAndRefresh(code: Int, preferencesHost: String) {
        scope.launch {
            try {
                adb.withDeviceSession(preferencesHost) {
                    adb.exec("input keyevent $code", timeoutMs = 8_000, detachOnTimeout = false)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                return@launch
            }
            delay(450)
            if (adb.connectedDevice?.preferencesHost == preferencesHost) refresh()
        }
    }

    private fun startPolling() {
        if (!foreground) return
        if (pollJob?.isActive == true) return
        pollJob = scope.launch {
            while (true) {
                if (!adb.recentlyInteracted(1_500)) refresh()
                delay(6_000)
            }
        }
    }

    private fun stopPolling() {
        pollJob?.cancel()
        pollJob = null
    }

    private suspend fun refresh() {
        val host = adb.connectedDevice?.preferencesHost ?: return
        if (_state.value.openingPath != null) return
        val np = try {
            adb.withDeviceSession(host) { adb.nowPlaying(detachOnTimeout = false) }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            return
        }
        val s = _state.value
        if (adb.connectedDevice?.preferencesHost != host || s.openingPath != null) return
        if (np != null) {
            val current = s.current?.takeIf { it.matchesPlaybackTitle(np.title) }
                ?: s.queue.filter { it.matchesPlaybackTitle(np.title) }.singleOrNull()
            val match = s.queue.indexOfFirst { it.path == current?.path }
            _state.value = s.copy(
                nowPlaying = np,
                active = true,
                preferencesHost = host,
                current = current ?: s.current,
                index = if (match >= 0) match else s.index,
            )
            MediaNotificationController.start(
                TvToolsApp.instance,
                np.title,
                np.artist,
                np.isPlaying,
            )
        } else if (s.nowPlaying != null || !s.active && s.current != null) {
            _state.value = s.copy(nowPlaying = null, active = s.current != null)
            MediaNotificationController.stop(TvToolsApp.instance)
        }
    }

    private fun mimeOf(item: MusicItem): String = when (item.extension) {
        "mp3" -> "audio/mpeg"
        "m4a" -> "audio/mp4"
        "flac" -> "audio/flac"
        "wav" -> "audio/wav"
        "ogg" -> "audio/ogg"
        "opus" -> "audio/opus"
        "aac" -> "audio/aac"
        else -> "audio/*"
    }

    private companion object {
        const val KEY_MEDIA_PLAY_PAUSE = 85
        const val KEY_MEDIA_NEXT = 87
        const val KEY_MEDIA_PREV = 88
    }
}

internal fun MusicItem.matchesPlaybackTitle(title: String): Boolean =
    title.isNotBlank() && (this.title.equals(title, true) || name.equals(title, true))
