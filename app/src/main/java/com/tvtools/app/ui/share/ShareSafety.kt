package com.tvtools.app.ui.share

import java.util.Locale

private const val MaxSharedNameLength = 120
private val mimePattern = Regex("[a-z0-9][a-z0-9.+_-]{0,126}/[a-z0-9][a-z0-9.+_-]{0,126}")

internal fun safeSharedName(providerName: String?): String {
    val name = providerName.orEmpty().substringAfterLast('/').substringAfterLast('\\')
    val extension = name.substringAfterLast('.', "")
        .takeIf { it.length in 1..12 && it.all { c -> c in 'a'..'z' || c in 'A'..'Z' || c in '0'..'9' } }
    val stem = if (extension == null) name else name.dropLast(extension.length + 1)
    val safeStem = stem.take(MaxSharedNameLength).map { character ->
        when (character) {
            in 'a'..'z', in 'A'..'Z', in '0'..'9', '.', '-', ' ', '_' -> character
            else -> '_'
        }
    }.joinToString("").trim(' ', '.', '_', '-').ifEmpty { "shared-file" }
    val suffix = extension?.let { ".$it" }.orEmpty()
    return safeStem.take(MaxSharedNameLength - suffix.length).trimEnd(' ', '.') + suffix
}

internal fun safeSharedMime(providerMime: String?): String? = providerMime
    ?.takeIf { it.length <= 255 }
    ?.lowercase(Locale.ROOT)
    ?.takeIf(mimePattern::matches)
