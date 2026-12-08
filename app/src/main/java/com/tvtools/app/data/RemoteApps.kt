package com.tvtools.app.data

import java.util.Locale

/** A user-chosen TV app shortcut, stored per TV preference host. */
data class RemoteApp(
    val packageName: String,
    val label: String,
)

private val GENERIC_SEGMENTS = setOf("android", "app", "apps", "tv", "mobile", "client")

/**
 * Turns a package name into a short, readable label.
 *
 * The leading `com.`, `org.` or `net.` is dropped, generic segments such as
 * `android`, `app`, `tv`, `mobile` and `client` are ignored, and the last two
 * remaining segments are title-cased. `ninja` is deliberately not generic.
 *
 * Examples:
 * - `com.google.android.tv` -> `Google`
 * - `org.example.ninja.player` -> `Ninja Player`
 * - `net.foo.mobile.app.bar` -> `Foo Bar`
 */
internal fun prettifyPackageLabel(pkg: String): String {
    val trimmed = pkg.trim()
    val withoutTld = listOf("com.", "org.", "net.")
        .firstOrNull { trimmed.startsWith(it, ignoreCase = true) }
        ?.let { trimmed.substring(it.length) }
        ?: trimmed
    val meaningful = withoutTld.split('.')
        .map { it.trim() }
        .filter { it.isNotEmpty() && it.lowercase(Locale.ROOT) !in GENERIC_SEGMENTS }
    val chosen = meaningful.takeLast(2).ifEmpty {
        listOf(trimmed.substringAfterLast('.', trimmed)).filter { it.isNotBlank() }
    }
    return chosen.joinToString(" ") { segment ->
        segment.replaceFirstChar { c -> c.titlecase(Locale.ROOT) }
    }
}

/**
 * Parses `pm list packages -f -3` output into `package -> APK path` pairs.
 *
 * The path can contain `==`, so the split is always at the LAST `=`:
 * `package:/data/app/~~x==/pkg/base.apk=pkg.name` maps `pkg.name` to
 * `/data/app/~~x==/pkg/base.apk`. Results are deduplicated and sorted by
 * package name so a picker is stable across refreshes.
 */
internal fun parseUserAppListing(output: String): List<Pair<String, String>> =
    output.lineSequence()
        .map { it.trim() }
        .filter { it.startsWith("package:") }
        .mapNotNull { line ->
            val body = line.removePrefix("package:")
            val separator = body.lastIndexOf('=')
            if (separator < 0) {
                val pkg = body.trim()
                if (pkg.contains('.') && pkg.isNotBlank()) pkg to "" else null
            } else {
                val path = body.substring(0, separator).trim()
                val pkg = body.substring(separator + 1).trim()
                if (pkg.contains('.') && pkg.isNotBlank()) pkg to path else null
            }
        }
        .distinctBy { it.first }
        .sortedBy { it.first }
        .toList()
