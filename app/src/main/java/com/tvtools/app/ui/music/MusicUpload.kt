package com.tvtools.app.ui.music

import com.tvtools.app.adb.AdbClient
import kotlinx.coroutines.CancellationException
import java.io.File

internal enum class MusicUploadFailure { READ, TRANSFER, CONNECTION }

internal data class MusicUploadSource(val name: String, val file: File, val token: String, val sha256: String)

internal data class MusicUploadResult<T>(
    val retry: List<T>,
    val readFailures: Int,
    val transferFailures: Int,
    val connectionLost: Boolean,
)

/** One batch uses one transport. Keep successful tracks out of retries and stop on session loss. */
internal suspend fun <T> uploadMusicBatch(
    tracks: List<T>,
    isSessionActive: suspend () -> Unit,
    stage: suspend (T, Int) -> MusicUploadSource,
    transfer: suspend (MusicUploadSource, Int) -> Unit,
    discardCache: suspend (MusicUploadSource) -> Unit,
    onError: (MusicUploadFailure, Exception) -> Unit,
): MusicUploadResult<T> {
    val retry = mutableListOf<T>()
    var readFailures = 0
    var transferFailures = 0
    var index = 0
    try {
        for (track in tracks) {
            isSessionActive()
            val source = try {
                stage(track, index)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                onError(MusicUploadFailure.READ, e)
                readFailures++
                retry.add(track)
                index++
                continue
            }
            try {
                isSessionActive()
                transfer(source, index)
            } catch (e: CancellationException) {
                throw e
            } catch (e: AdbClient.SelectedSessionLost) {
                throw e
            } catch (e: Exception) {
                isSessionActive()
                onError(MusicUploadFailure.TRANSFER, e)
                transferFailures++
                retry.add(track)
            } finally {
                discardCache(source)
            }
            index++
        }
    } catch (e: AdbClient.SelectedSessionLost) {
        onError(MusicUploadFailure.CONNECTION, e)
        return MusicUploadResult(retry + tracks.drop(index), readFailures, transferFailures, true)
    }
    return MusicUploadResult(retry, readFailures, transferFailures, false)
}

internal fun canonicalMusicPath(path: String): String = path
    .replace(Regex("^/(?:sdcard|storage/self/primary)/"), "/storage/emulated/0/")

internal val musicExtensions = setOf("mp3", "m4a", "flac", "wav", "ogg", "aac", "opus", "aiff", "amr", "wma", "mid")
