package com.tvtools.app.ui.apps

private val packageName = Regex("[A-Za-z][A-Za-z0-9_]*(?:\\.[A-Za-z][A-Za-z0-9_]*)*")

/**
 * Parses `pm list packages -f` output.
 *
 * APK paths on modern Android contain `=` characters
 * (`/data/app/~~xxxxxxxx==/pkg/base.apk`), so the split must happen at the
 * **last** `=` — splitting in shell or at the first `=` truncates paths.
 */
internal fun parsePackageListing(output: String): List<Pair<String, String>> =
    output.replace("\r\n", "\n").lineSequence()
        .map { it.trim() }
        .filter { it.startsWith("package:") && it.contains('=') }
        .mapNotNull { line ->
            val rest = line.removePrefix("package:")
            val path = rest.substringBeforeLast('=', "").trim()
            val pkg = rest.substringAfterLast('=').trim()
            if (!packageName.matches(pkg) || path.isBlank()) null else pkg to path
        }
        .distinctBy { it.first }
        .toList()

/** System partitions that mark an app as pre-installed. */
internal fun isSystemApkPath(path: String): Boolean =
    path.startsWith("/system") || path.startsWith("/vendor") ||
        path.startsWith("/product") || path.startsWith("/apex") ||
        path.startsWith("/system_ext") || path.startsWith("/odm")

/** Segments that say nothing about the app itself (TLD, plumbing, packaging words). */
private val genericPackageSegments = setOf(
    "com", "org", "net", "io", "co", "in", "me", "dev",
    "app", "apps", "android", "tv", "mobile", "phone", "client",
)

/**
 * Best-effort readable name from a package name, shown until the real APK label arrives.
 *
 * The longest non-generic segment is the best guess at the product word, which handles the
 * usual `tld.vendor.product...` shape: `com.spotify.tv.android` → "Spotify",
 * `com.netflix.ninja` → "Netflix", `com.google.android.youtube.tv` → "Youtube",
 * `com.android.tv.settings` → "Settings". A dotted name with no usable segment comes back
 * unchanged.
 */
internal fun prettyLabel(pkg: String): String {
    val segments = pkg.split('.').filter { it.isNotBlank() }
    if (segments.isEmpty()) return pkg
    val meaningful = segments.filter { it.lowercase() !in genericPackageSegments }.ifEmpty { segments }
    // Longest wins; ties keep the earlier segment, which is normally the brand.
    val pick = meaningful.reduce { best, next -> if (next.length > best.length) next else best }
    return pick.split('_', '-')
        .filter { it.isNotBlank() }
        .joinToString(" ") { word -> word.replaceFirstChar { char -> char.uppercaseChar() } }
        .ifBlank { pkg }
}
