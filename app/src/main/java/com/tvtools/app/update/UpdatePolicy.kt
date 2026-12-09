package com.tvtools.app.update

import java.net.URI
import java.security.MessageDigest
import java.util.Locale
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

enum class UpdateChannel(internal val metadataName: String, internal val prerelease: Boolean) {
    STABLE("stable", false),
    BETA("beta", true),
}

enum class UpdateFailureKind { NETWORK, METADATA, STORAGE, INTEGRITY, UNSUPPORTED }

class UpdateFailure(val kind: UpdateFailureKind, cause: Throwable? = null) : RuntimeException(kind.name, cause)

class AppUpdate internal constructor(
    val versionName: String,
    val versionCode: Long,
    val releaseNotes: String,
    val sizeBytes: Long,
    val releaseUrl: String,
    internal val assetUrl: URI,
    internal val sha256: String,
    internal val packageId: String,
    internal val channel: UpdateChannel,
)

internal data class UpdateManifest(
    val schema: Long,
    val channel: String,
    val versionName: String,
    val versionCode: Long,
    val packageId: String,
    val apk: String,
    val sha256: String,
)

internal data class ReleaseAsset(
    val name: String,
    val url: String,
    val sizeBytes: Long,
    val state: String,
)

internal data class ReleaseEntry(
    val tag: String,
    val draft: Boolean,
    val prerelease: Boolean,
    val notes: String,
    val assets: List<ReleaseAsset>,
)

internal object UpdatePolicy {
    const val MANIFEST_NAME = "tv-tools-update.json"
    const val MAX_MANIFEST_BYTES = 16L * 1024
    const val MAX_APK_BYTES = 250L * 1024 * 1024
    private const val REPOSITORY = "Avithegod2010/TV-Tools"
    private const val GITHUB = "https://github.com/$REPOSITORY"
    private val safeSegment = Regex("[A-Za-z0-9][A-Za-z0-9._-]{0,127}")
    private val sha256Pattern = Regex("[0-9a-fA-F]{64}")
    private val betaTag = Regex("v[0-9]+(?:\\.[0-9]+){1,3}-beta\\.([1-9][0-9]*)")
    private val cdnHosts = setOf(
        "release-assets.githubusercontent.com",
        "objects.githubusercontent.com",
        "github-releases.githubusercontent.com",
    )

    fun releasesPage(page: Int, pageSize: Int): URI =
        URI.create("https://api.github.com/repos/$REPOSITORY/releases?per_page=$pageSize&page=$page")

    fun latestStableRelease(): URI =
        URI.create("https://api.github.com/repos/$REPOSITORY/releases/latest")

    fun betaVersionCode(release: ReleaseEntry): Long? =
        if (!release.draft && release.prerelease) {
            betaTag.matchEntire(release.tag)?.groupValues?.get(1)?.toLongOrNull()
        } else {
            null
        }

    fun manifestAsset(release: ReleaseEntry, channel: UpdateChannel): ReleaseAsset? {
        if (release.draft || release.prerelease != channel.prerelease) return null
        val manifests = release.assets.filter { it.name == MANIFEST_NAME }
        if (manifests.isEmpty()) return null
        val asset = manifests.singleOrNull() ?: badMetadata()
        checkAsset(release.tag, asset, MAX_MANIFEST_BYTES)
        return asset
    }

    fun candidate(
        release: ReleaseEntry,
        manifest: UpdateManifest,
        channel: UpdateChannel,
        packageId: String,
        installedCode: Long,
    ): AppUpdate? {
        if (release.draft || release.prerelease != channel.prerelease) return null
        val expectedTag = when (channel) {
            UpdateChannel.STABLE -> "v${manifest.versionName}"
            UpdateChannel.BETA -> "v${manifest.versionName}-beta.${manifest.versionCode}"
        }
        if (manifest.schema != 1L || manifest.channel != channel.metadataName ||
            manifest.versionCode <= 0L ||
            manifest.versionName.isBlank() || manifest.versionName.length > 64 ||
            manifest.versionName.any(Char::isISOControl) ||
            manifest.packageId != packageId ||
            release.tag != expectedTag ||
            !safeSegment.matches(manifest.apk) || !manifest.apk.endsWith(".apk") ||
            !sha256Pattern.matches(manifest.sha256)
        ) {
            badMetadata()
        }
        val apk = release.assets.filter { it.name == manifest.apk }.singleOrNull() ?: badMetadata()
        val uri = checkAsset(release.tag, apk, MAX_APK_BYTES)
        if (manifest.versionCode <= installedCode) return null
        return AppUpdate(
            versionName = manifest.versionName,
            versionCode = manifest.versionCode,
            releaseNotes = release.notes.take(8_000),
            sizeBytes = apk.sizeBytes,
            releaseUrl = "$GITHUB/releases/tag/${release.tag}",
            assetUrl = uri,
            sha256 = manifest.sha256.lowercase(Locale.ROOT),
            packageId = packageId,
            channel = channel,
        )
    }

    fun cdnRedirect(from: URI, location: String): URI? {
        val target = runCatching { from.resolve(location) }.getOrNull() ?: return null
        return target.takeIf {
            it.scheme == "https" && it.host in cdnHosts && it.rawUserInfo == null &&
                (it.port == -1 || it.port == 443) && it.rawFragment == null &&
                it.rawPath?.startsWith("/") == true
        }
    }

    fun archiveMatches(
        expected: AppUpdate,
        installedCode: Long,
        archivePackage: String?,
        archiveCode: Long,
        archiveName: String?,
        installedSigners: Set<String>,
        archiveSigners: Set<String>,
        debuggable: Boolean,
    ): Boolean =
        archivePackage == expected.packageId && archiveCode == expected.versionCode &&
            archiveCode > installedCode && archiveName == expected.versionName && !debuggable &&
            installedSigners.isNotEmpty() && installedSigners == archiveSigners

    private fun checkAsset(tag: String, asset: ReleaseAsset, maximumSize: Long): URI {
        if (!safeSegment.matches(tag) || !safeSegment.matches(asset.name) ||
            asset.sizeBytes !in 1..maximumSize || asset.state != "uploaded"
        ) {
            badMetadata()
        }
        val exactUrl = "$GITHUB/releases/download/$tag/${asset.name}"
        if (asset.url != exactUrl) badMetadata()
        return URI.create(exactUrl)
    }

    private fun badMetadata(): Nothing = throw UpdateFailure(UpdateFailureKind.METADATA)
}

internal fun ByteArray.toSha256Hex(): String = joinToString("") {
    "%02x".format(Locale.ROOT, it.toInt() and 0xff)
}

internal fun sha256(bytes: ByteArray): String =
    MessageDigest.getInstance("SHA-256").digest(bytes).toSha256Hex()

/** Serializes updater instances in this process so a racing download cannot replace a verified file. */
internal class UpdateDownloadGate {
    private val mutex = Mutex()

    suspend fun <T> run(download: suspend () -> T): T = mutex.withLock { download() }
}
