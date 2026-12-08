package com.tvtools.app.data

import androidx.annotation.StringRes
import com.tvtools.app.R
import java.util.Locale

/** One CleanYourTV debloat list, as described by assets/debloat/index.json. */
data class DebloatProfile(
    val id: String,
    val tv: String,
    val brand: String,
    val os: String,
    val notes: String,
    val file: String,
)

/** The bundled catalog of debloat lists. */
data class DebloatIndex(
    val version: Int,
    val source: String,
    val sourceUrl: String,
    val license: String,
    val devices: List<DebloatProfile>,
)

enum class DebloatRisk { SAFE, CAUTION, CORE, HOME }

/** A single package from a debloat list, with the note that followed it in the file. */
data class DebloatEntry(
    val packageName: String,
    val group: String?,
    val note: String?,
    val risk: DebloatRisk,
)

/**
 * Local safety policy. It never depends on the list file: a protected package is
 * rejected even when a bundled list mentions it. The Apps tab is the manual escape
 * hatch for anything this feature refuses to touch.
 */
object DebloatSafety {

    private val protectedPackages = setOf(
        "android",
        "com.android.systemui",
        "com.android.settings",
        "com.android.packageinstaller",
        "com.google.android.packageinstaller",
        "com.android.permissioncontroller",
        "com.google.android.permissioncontroller",
        "com.android.shell",
        "com.android.bluetooth",
        "com.android.phone",
        "com.android.providers.settings",
        "com.google.android.gms",
        "com.google.android.gsf",
    )

    private val homeLaunchers = setOf(
        "com.google.android.tvlauncher",
        "com.google.android.apps.tv.launcherx",
        "com.google.android.leanbacklauncher",
        "com.mitv.tvhome",
        "com.droidlogic.mboxlauncher",
        "com.iwedia.ui.rjio.launcher.reliance",
    )

    private val cautionMarkers = listOf(
        "launcher", "setup", "inputmethod", "keyboard", "remote", "bluetooth",
        "audio", "tvinput", "tuner", "settings", "vending",
    )

    fun isProtected(pkg: String): Boolean {
        val name = pkg.trim().lowercase(Locale.ROOT)
        return name in protectedPackages || name in homeLaunchers
    }

    fun riskOf(pkg: String): DebloatRisk {
        val name = pkg.trim().lowercase(Locale.ROOT)
        return when {
            name in homeLaunchers -> DebloatRisk.HOME
            name in protectedPackages -> DebloatRisk.CORE
            cautionMarkers.any { name.contains(it) } -> DebloatRisk.CAUTION
            else -> DebloatRisk.SAFE
        }
    }

    /** Short user-facing explanation, usable directly from Compose. */
    @StringRes
    fun reasonFor(pkg: String): Int = when (riskOf(pkg)) {
        DebloatRisk.HOME -> R.string.debloat_reason_home
        DebloatRisk.CORE -> R.string.debloat_reason_core
        DebloatRisk.CAUTION -> R.string.debloat_reason_caution
        DebloatRisk.SAFE -> R.string.debloat_reason_safe
    }
}

private val packagePattern = Regex("^[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z0-9_]+)+$")

private val ignoredCommentPrefixes = listOf(
    "apply:", "undo:", "everything", "known", "status", "kept", "protected",
    "what", "note", "second", "rebooted", "on ",
)

/**
 * Parse a CleanYourTV debloat.txt: `#` comments are either a short group heading
 * or are ignored; package lines may carry a trailing inline note.
 */
internal fun parseDebloatList(text: String): List<DebloatEntry> {
    val entries = ArrayList<DebloatEntry>()
    val seen = HashSet<String>()
    var group: String? = null
    val normalized = text.replace("\r\n", "\n").replace('\r', '\n')
    for (rawLine in normalized.split('\n')) {
        val line = rawLine.trim()
        if (line.isEmpty()) continue
        if (line.startsWith("#")) {
            val comment = line.removePrefix("#").trim()
            if (comment.isEmpty()) {
                // A bare # is a section break: do not carry the previous heading forward.
                group = null
                continue
            }
            val lower = comment.lowercase(Locale.ROOT)
            // A commented-out package is data, not a heading, even when it has a note.
            // Strip a list bullet before checking: "# - com.foo.bar" is still a package.
            val firstToken = comment.trimStart('-', '*', '•', ' ').substringBefore(' ').trim()
            val looksLikePackage = packagePattern.matches(firstToken)
            group = if (!looksLikePackage && !comment.startsWith("!") &&
                ignoredCommentPrefixes.none { lower.startsWith(it) } && comment.length <= 64
            ) comment else null
            continue
        }
        val packageName = line.substringBefore('#').trim()
        val note = if (line.contains('#')) line.substringAfter('#').trim() else ""
        if (!packagePattern.matches(packageName) || !seen.add(packageName)) continue
        entries.add(
            DebloatEntry(
                packageName = packageName,
                group = group,
                note = note.ifEmpty { null },
                risk = DebloatSafety.riskOf(packageName),
            ),
        )
    }
    return entries
}

private val tokenPattern = Regex("[^a-z0-9]+")

private fun normalize(text: String): String =
    tokenPattern.replace(text.lowercase(Locale.ROOT), "")

private fun tokens(text: String): Set<String> =
    tokenPattern.replace(text.lowercase(Locale.ROOT), " ")
        .split(' ')
        .filter { it.isNotBlank() }
        .toSet()

/**
 * Tokens too common to identify a model. A match on "tv", "fire", "max" or a brand
 * alone must not pick a random list; the user can always choose manually.
 */
private val genericTokens = setOf(
    "tv", "android", "androidtv", "google", "googletv", "fire", "amazon", "stick",
    "box", "smart", "smarttv", "pro", "max", "plus", "ultra", "xiaomi", "redmi",
    "mitv", "tcl", "sony", "philips", "hisense", "samsung", "jio", "airtel",
    "long", "value", "unknown", "default", "test", "demo", "sample",
    "2020", "2021", "2022", "2023", "2024", "2025", "2026",
)

private fun meaningfulTokens(text: String): Set<String> =
    tokens(text).filter { it.length >= 4 && it !in genericTokens }.toSet()

/** Pick the bundled list closest to the connected TV, or null when nothing fits. */
internal fun matchProfile(
    index: DebloatIndex,
    model: String,
    manufacturer: String,
    device: String,
    android: String,
): DebloatProfile? {
    val modelText = normalize(model)
    val deviceText = normalize(device)
    val manufacturerText = normalize(manufacturer)
    val androidMajor = Regex("\\d+").find(android)?.value.orEmpty()
    // A two-character model ("TV", "A") cannot identify a TV; require a real code.
    val modelKey = modelText.takeIf { it.length >= 3 && it !in genericTokens }
    val deviceKey = deviceText.takeIf { it.length >= 3 && it !in genericTokens }
    val identityTokens = meaningfulTokens("$model $device $manufacturer")
    // Stay within the manufacturer's lists when we have them. Otherwise a Jio box whose
    // Amlogic codename appears in a BTV list would be matched to the wrong brand.
    val brandCandidates = if (manufacturerText.isNotEmpty()) {
        index.devices.filter { normalize(it.brand).contains(manufacturerText) }
    } else {
        emptyList()
    }
    val candidates = brandCandidates.ifEmpty { index.devices }
    var best: DebloatProfile? = null
    var bestScore = 0
    for (profile in candidates) {
        var score = 0
        val tvText = normalize(profile.tv)
        val idText = normalize(profile.id)
        val modelHit = modelKey != null && (tvText.contains(modelKey) || idText.contains(modelKey))
        val deviceHit = deviceKey != null && (tvText.contains(deviceKey) || idText.contains(deviceKey))
        if (modelHit || deviceHit) score += 60
        // Only a longer shared code earns the strong token bonus; "mstb" is already
        // covered by the model/device hit above.
        val shared = identityTokens.intersect(
            meaningfulTokens("${profile.id} ${profile.tv} ${profile.brand}"),
        ).filter { it.length >= 5 }
        score += 100 * shared.size
        if (manufacturerText.isNotEmpty() && normalize(profile.brand).contains(manufacturerText)) {
            score += 20
        }
        if (androidMajor.isNotEmpty() && normalize(profile.os).contains(androidMajor)) score += 5
        if (score > bestScore) {
            best = profile
            bestScore = score
        }
    }
    // Brand alone (20) must never pick a list; require a model/device hit or a shared code.
    if (bestScore >= 60) return best
    // When the manufacturer has exactly one bundled list, use it as the default even
    // without a model hit. The screen always shows the list name and a Change list button.
    return brandCandidates.singleOrNull()
}

/** One recorded debloat change, kept in the app's private history file. */
data class DebloatRecord(
    val packageName: String,
    val label: String?,
    val listId: String?,
    val action: String,
    val atMs: Long,
    val success: Boolean,
    /** Preference host of the TV this change belongs to; null on legacy records. */
    val host: String? = null,
)

/** History for the current TV. Legacy records without a host are treated as local. */
internal fun recordsForHost(records: List<DebloatRecord>, host: String?): List<DebloatRecord> =
    records.filter { it.host == null || it.host == host }

/** The live Home app is protected whatever its package name is. */
internal fun isHomePackage(pkg: String, homePackage: String?): Boolean =
    !homePackage.isNullOrBlank() && pkg == homePackage

/**
 * Packages whose most recent **successful** action was a disable — the restore set.
 * A failed re-enable does not remove a still-disabled package from the set.
 */
internal fun packagesToRestore(records: List<DebloatRecord>): List<String> =
    records.groupBy { it.packageName }.mapNotNull { (pkg, history) ->
        val lastSuccess = history.lastOrNull { it.success } ?: return@mapNotNull null
        if (lastSuccess.action == "DISABLED") pkg else null
    }
