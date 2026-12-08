package com.tvtools.app.ui.common

import android.media.AudioManager
import android.media.ToneGenerator
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalView
import com.tvtools.app.AppServices
import com.tvtools.app.data.HapticStrength
import com.tvtools.app.data.SoundIntensity
import com.tvtools.app.data.SoundPack

/** Global switch mirroring the user's haptics preference. */
val LocalHapticsEnabled = staticCompositionLocalOf { true }

/**
 * Haptic tick respecting the user's strength profile, plus optional
 * soft key-click sounds (AudioManager effect, no permissions needed).
 */
@Composable
fun rememberHaptics(): () -> Unit {
    val enabled = LocalHapticsEnabled.current
    val settings by AppServices.settings.state.collectAsState()
    val strength = settings.hapticStrength
    val sounds = settings.sounds
    val soundPack = settings.soundPack
    val intensity = settings.soundIntensity
    val volume = settings.soundVolume
    val view: View = LocalView.current

    return remember(enabled, strength, sounds, soundPack, intensity, volume, view) {
        {
            if (enabled) {
                val constant = when (strength) {
                    HapticStrength.LIGHT -> HapticFeedbackConstants.KEYBOARD_TAP
                    HapticStrength.MEDIUM -> HapticFeedbackConstants.VIRTUAL_KEY
                    HapticStrength.STRONG -> HapticFeedbackConstants.LONG_PRESS
                }
                view.performHapticFeedback(constant)
            }
            if (sounds && volume > 0) {
                runCatching { SoundPlayer.play(soundPack, intensity, volume) }
            }
        }
    }
}

private object SoundPlayer {
    @Volatile private var cachedVolume = -1
    @Volatile private var tone: ToneGenerator? = null

    /** Rebuild only when the loudness changes; a key click must not allocate on every press. */
    @Synchronized
    fun play(pack: SoundPack, intensity: SoundIntensity, volume: Int) {
        val level = volume.coerceIn(1, 100)
        val generator = if (cachedVolume == level) tone else {
            tone?.release()
            val created = runCatching { ToneGenerator(AudioManager.STREAM_MUSIC, level) }.getOrNull()
            cachedVolume = level
            tone = created
            created
        } ?: return
        val toneType = when (pack) {
            SoundPack.SOFT -> ToneGenerator.TONE_PROP_ACK
            SoundPack.MECHANICAL -> ToneGenerator.TONE_PROP_BEEP2
            SoundPack.TV_BEEP -> ToneGenerator.TONE_PROP_BEEP
        }
        val durationMs = when (intensity) {
            SoundIntensity.LIGHT -> 20
            SoundIntensity.MEDIUM -> 40
            SoundIntensity.STRONG -> 70
        }
        runCatching { generator.startTone(toneType, durationMs) }
    }
}
