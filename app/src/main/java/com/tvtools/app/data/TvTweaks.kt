package com.tvtools.app.data

/**
 * Pure state and shell contracts for the TV tweaks screen.
 *
 * The read command uses section markers so one shell round-trip can carry every
 * value, including blank ones. Parsers below accept both marked output and the
 * plain output of the individual commands.
 */
object TvTweaks {

    const val DNS_HOST = "dns.adguard-dns.com"

    const val MARK_DNS = "__TVT_DNS__"
    const val MARK_HOST = "__TVT_HOST__"
    const val MARK_ANIM = "__TVT_ANIM__"
    const val MARK_ANDROID = "__TVT_ANDROID__"

    val MARKERS = setOf(MARK_DNS, MARK_HOST, MARK_ANIM, MARK_ANDROID)

    const val READ_DNS_MODE = "settings get global private_dns_mode"
    const val READ_DNS_SPECIFIER = "settings get global private_dns_specifier"
    const val READ_ANIMATION_SCALES =
        "settings get global window_animation_scale; " +
            "settings get global transition_animation_scale; " +
            "settings get global animator_duration_scale"
    const val READ_ANDROID = "getprop ro.build.version.release"

    const val READ_COMMAND =
        "echo __TVT_DNS__; settings get global private_dns_mode; " +
            "echo __TVT_HOST__; settings get global private_dns_specifier; " +
            "echo __TVT_ANIM__; settings get global window_animation_scale; " +
            "settings get global transition_animation_scale; " +
            "settings get global animator_duration_scale; " +
            "echo __TVT_ANDROID__; getprop ro.build.version.release"

    const val SET_DNS_ON =
        "settings put global private_dns_specifier dns.adguard-dns.com; " +
            "settings put global private_dns_mode hostname"
    const val SET_DNS_OFF = "settings put global private_dns_mode off"

    const val SET_ANIMATIONS_ON =
        "settings put global window_animation_scale 0.5; " +
            "settings put global transition_animation_scale 0.5; " +
            "settings put global animator_duration_scale 0.5"
    const val SET_ANIMATIONS_OFF =
        "settings put global window_animation_scale 1.0; " +
            "settings put global transition_animation_scale 1.0; " +
            "settings put global animator_duration_scale 1.0"

    const val TRIM_CACHES = "pm trim-caches 32G"
    const val SLEEP = "input keyevent KEYCODE_SLEEP"
    const val REBOOT = "reboot"
}

/** Snapshot shown by the tweaks screen. Strings are already localised by the view model. */
data class TweaksUiState(
    val connected: Boolean = false,
    val loading: Boolean = true,
    val androidMajor: Int? = null,
    val dnsSupported: Boolean = true,
    val privateDnsOn: Boolean = false,
    val privateDnsHost: String = TvTweaks.DNS_HOST,
    val animationsFast: Boolean = false,
    val animationScale: Float = 1f,
    val busyAction: String? = null,
    val message: String? = null,
    val error: String? = null,
)

private fun linesOf(output: String): List<String> =
    output.replace("\r\n", "\n").lines().map { it.trim() }

private fun section(lines: List<String>, marker: String): List<String>? {
    val start = lines.indexOfFirst { it == marker }
    if (start < 0) return null
    val end = (start + 1 until lines.size).firstOrNull { lines[it] in TvTweaks.MARKERS } ?: lines.size
    return lines.subList(start + 1, end)
}

private fun nonBlank(lines: List<String>): List<String> = lines.filter { it.isNotBlank() }

/**
 * True when private DNS uses a hostname. The host is the configured specifier,
 * falling back to the ad blocker hostname when the TV reports no specifier.
 */
internal fun parsePrivateDns(output: String): Pair<Boolean, String> {
    val lines = linesOf(output)
    val dnsSection = section(lines, TvTweaks.MARK_DNS)
    val hostSection = section(lines, TvTweaks.MARK_HOST)
    val values = nonBlank(lines)
    val mode = nonBlank(dnsSection ?: lines).firstOrNull().orEmpty()
    val host = when {
        hostSection != null -> nonBlank(hostSection).firstOrNull().orEmpty()
        dnsSection == null -> values.getOrNull(1).orEmpty()
        else -> ""
    }
    val on = mode.equals("hostname", ignoreCase = true)
    return on to host.ifBlank { TvTweaks.DNS_HOST }
}

/** Window, transition and animator scales; missing or malformed values mean normal speed. */
internal fun parseAnimationScales(output: String): Pair<Boolean, Triple<Float, Float, Float>> {
    val lines = linesOf(output)
    val values = nonBlank(section(lines, TvTweaks.MARK_ANIM) ?: lines).take(3)
    fun at(index: Int): Float = values.getOrNull(index)?.toFloatOrNull() ?: 1f
    val scales = Triple(at(0), at(1), at(2))
    val fast = scales.first == 0.5f && scales.second == 0.5f && scales.third == 0.5f
    return fast to scales
}

/** Major Android version from a marked or plain getprop line; null when unreadable. */
internal fun parseAndroidMajor(output: String): Int? {
    val lines = linesOf(output)
    val values = nonBlank(section(lines, TvTweaks.MARK_ANDROID) ?: lines)
    return values.mapNotNull { it.substringBefore('.').trim().toIntOrNull() }.firstOrNull()
}
