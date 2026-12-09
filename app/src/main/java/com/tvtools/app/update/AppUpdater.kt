package com.tvtools.app.update

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.FileProvider
import com.tvtools.app.BuildConfig
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.URI
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

class AppUpdater(context: Context) {
    private val app = context.applicationContext
    private val directory: File get() = File(app.cacheDir, "updates")
    val channel: UpdateChannel = if (BuildConfig.IS_BETA) UpdateChannel.BETA else UpdateChannel.STABLE
    val isSupported: Boolean = BuildConfig.GITHUB_UPDATES && !BuildConfig.DEBUG

    suspend fun checkForUpdate(): AppUpdate? {
        requireSupported()
        return withContext(Dispatchers.IO) {
            val http = UpdateHttp(coroutineContext, CHECK_TIMEOUT_MS)
            try {
                if (channel == UpdateChannel.STABLE) {
                    val json = http.readMetadata(UpdatePolicy.latestStableRelease(), allowNotFound = true)
                        ?: return@withContext null
                    val release = JSONObject(json).asRelease()
                    val metadata = UpdatePolicy.manifestAsset(release, channel) ?: return@withContext null
                    return@withContext readCandidate(http, release, metadata)
                }
                var newestCode = BuildConfig.VERSION_CODE.toLong()
                var newestRelease: Pair<ReleaseEntry, ReleaseAsset>? = null
                for (page in 1..BETA_MAX_PAGES) {
                    val json = http.readMetadata(UpdatePolicy.releasesPage(page, BETA_PAGE_SIZE))
                        ?: throw UpdateFailure(UpdateFailureKind.METADATA)
                    val releases = JSONArray(json)
                    for (index in 0 until releases.length()) {
                        val release = releases.getJSONObject(index).asRelease()
                        val code = UpdatePolicy.betaVersionCode(release) ?: continue
                        if (code <= newestCode) continue
                        val metadata = UpdatePolicy.manifestAsset(release, channel) ?: continue
                        newestCode = code
                        newestRelease = release to metadata
                    }
                    if (releases.length() < BETA_PAGE_SIZE) break
                }
                newestRelease?.let { (release, metadata) -> readCandidate(http, release, metadata) }
            } catch (error: JSONException) {
                throw UpdateFailure(UpdateFailureKind.METADATA, error)
            }
        }
    }

    /** Progress reports run on the I/O dispatcher. Cancellation discards an unfinished archive. */
    suspend fun download(update: AppUpdate, onProgress: (Long, Long) -> Unit): File {
        requireSupported()
        if (update.channel != channel || update.packageId != app.packageName) {
            throw UpdateFailure(UpdateFailureKind.UNSUPPORTED)
        }
        return withContext(Dispatchers.IO) {
            downloads.run {
                val http = UpdateHttp(coroutineContext, DOWNLOAD_TIMEOUT_MS)
                downloadVerified(update, http, onProgress)
            }
        }
    }

    /** Android owns the installer and presents the update for user confirmation. */
    fun installerIntent(file: File): Intent {
        requireSupported()
        val verifiedArchive = storage { file.canonicalFile }
        if (verifiedArchive.parentFile != storage { directory.canonicalFile } ||
            !ARCHIVE_NAME.matches(verifiedArchive.name) || !verifiedArchive.isFile
        ) {
            throw UpdateFailure(UpdateFailureKind.STORAGE)
        }
        val uri = try {
            FileProvider.getUriForFile(app, "${app.packageName}.update-files", verifiedArchive)
        } catch (error: IllegalArgumentException) {
            throw UpdateFailure(UpdateFailureKind.STORAGE, error)
        }
        return Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            clipData = ClipData.newRawUri("", uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    private fun requireSupported() {
        if (!isSupported) throw UpdateFailure(UpdateFailureKind.UNSUPPORTED)
    }

    private fun readCandidate(http: UpdateHttp, release: ReleaseEntry, metadata: ReleaseAsset): AppUpdate? {
        val json = http.readMetadata(URI.create(metadata.url), expectedBytes = metadata.sizeBytes)
            ?: throw UpdateFailure(UpdateFailureKind.METADATA)
        return UpdatePolicy.candidate(
            release = release,
            manifest = JSONObject(json).asManifest(),
            channel = channel,
            packageId = app.packageName,
            installedCode = BuildConfig.VERSION_CODE.toLong(),
        )
    }

    private fun downloadVerified(
        update: AppUpdate,
        http: UpdateHttp,
        onProgress: (Long, Long) -> Unit,
    ): File {
        val folder = directory
        storage {
            if (!folder.mkdirs() && !folder.isDirectory) throw IOException("Cannot create update cache")
        }
        val destination = File(folder, "tvtools-${update.versionCode}-${update.sha256}.apk")
        if (destination.isFile) {
            try {
                verifyCachedDigest(destination, update, http)
                verifyArchive(destination, update)
                onProgress(update.sizeBytes, update.sizeBytes)
                return destination
            } catch (error: UpdateFailure) {
                if (error.kind != UpdateFailureKind.INTEGRITY) throw error
                storage { if (!destination.delete()) throw IOException("Cannot replace cached archive") }
            }
        }
        if (folder.usableSpace < update.sizeBytes) throw UpdateFailure(UpdateFailureKind.STORAGE)

        val temporary = storage { File.createTempFile("pending-", ".apk", folder) }
        var completed = false
        try {
            val digest = storage {
                FileOutputStream(temporary).use { output ->
                    http.readAsset(update.assetUrl) { input, length ->
                        if (length >= 0 && length != update.sizeBytes) integrityFailure()
                        val checksum = MessageDigest.getInstance("SHA-256")
                        val buffer = ByteArray(64 * 1024)
                        var written = 0L
                        var lastProgress = 0L
                        onProgress(0, update.sizeBytes)
                        while (true) {
                            http.ensureActive()
                            val count = input.read(buffer)
                            if (count == -1) break
                            written += count
                            if (written > update.sizeBytes) integrityFailure()
                            storage { output.write(buffer, 0, count) }
                            checksum.update(buffer, 0, count)
                            if (written - lastProgress >= 256 * 1024 || written == update.sizeBytes) {
                                onProgress(written, update.sizeBytes)
                                lastProgress = written
                            }
                        }
                        if (written != update.sizeBytes) integrityFailure()
                        checksum.digest().toSha256Hex()
                    }
                }
            }
            if (digest != update.sha256) integrityFailure()
            verifyArchive(temporary, update)
            http.ensureActive()
            storage {
                if (!temporary.renameTo(destination)) throw IOException("Cannot keep verified archive")
            }
            completed = true
            removeExpiredArchives(folder, destination)
            return destination
        } finally {
            if (!completed) temporary.delete()
        }
    }

    private fun verifyCachedDigest(file: File, update: AppUpdate, http: UpdateHttp) {
        if (file.length() != update.sizeBytes) integrityFailure()
        val checksum = MessageDigest.getInstance("SHA-256")
        storage {
            file.inputStream().use { input ->
                val buffer = ByteArray(64 * 1024)
                var read = 0L
                while (true) {
                    http.ensureActive()
                    val count = input.read(buffer)
                    if (count == -1) break
                    read += count
                    if (read > update.sizeBytes) integrityFailure()
                    checksum.update(buffer, 0, count)
                }
                if (read != update.sizeBytes) integrityFailure()
            }
        }
        if (checksum.digest().toSha256Hex() != update.sha256) integrityFailure()
    }

    @Suppress("DEPRECATION")
    private fun verifyArchive(file: File, update: AppUpdate) {
        val pm = app.packageManager
        val signatureFlag = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            PackageManager.GET_SIGNING_CERTIFICATES
        } else {
            PackageManager.GET_SIGNATURES
        }
        val installed = try {
            pm.getPackageInfo(app.packageName, signatureFlag)
        } catch (error: PackageManager.NameNotFoundException) {
            throw UpdateFailure(UpdateFailureKind.INTEGRITY, error)
        }
        val archive = pm.getPackageArchiveInfo(file.absolutePath, signatureFlag) ?: integrityFailure()
        val info = archive.applicationInfo ?: integrityFailure()
        if (!UpdatePolicy.archiveMatches(
                expected = update,
                installedCode = installed.updateVersionCode,
                archivePackage = archive.packageName,
                archiveCode = archive.updateVersionCode,
                archiveName = archive.versionName,
                installedSigners = installed.signerDigests(),
                archiveSigners = archive.signerDigests(),
                debuggable = info.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0,
            )
        ) {
            integrityFailure()
        }
        if (info.minSdkVersion > Build.VERSION.SDK_INT) throw UpdateFailure(UpdateFailureKind.UNSUPPORTED)
    }

    private fun removeExpiredArchives(folder: File, kept: File) {
        val cutoff = System.currentTimeMillis() - CACHE_MAX_AGE_MS
        folder.listFiles()?.forEach { file ->
            if (file != kept && ARCHIVE_NAME.matches(file.name) && file.lastModified() in 1..cutoff) {
                file.delete()
            }
        }
    }

    private companion object {
        val downloads = UpdateDownloadGate()
        val ARCHIVE_NAME = Regex("tvtools-[1-9][0-9]{0,18}-[0-9a-f]{64}\\.apk")
        const val BETA_PAGE_SIZE = 25
        const val BETA_MAX_PAGES = 10
        const val CHECK_TIMEOUT_MS = 35_000L
        const val DOWNLOAD_TIMEOUT_MS = 10 * 60_000L
        const val CACHE_MAX_AGE_MS = 7 * 24 * 60 * 60_000L
    }
}

@Suppress("DEPRECATION")
private val PackageInfo.updateVersionCode: Long
    get() = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) longVersionCode else versionCode.toLong()

@Suppress("DEPRECATION")
private fun PackageInfo.signerDigests(): Set<String> {
    val currentSignatures = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        signingInfo?.apkContentsSigners
    } else {
        signatures
    }
    return currentSignatures.orEmpty().map { sha256(it.toByteArray()) }.toSet()
}

private fun JSONObject.asRelease(): ReleaseEntry {
    val attached = getJSONArray("assets")
    return ReleaseEntry(
        tag = requiredString("tag_name"),
        draft = get("draft") as? Boolean ?: throw JSONException("Expected draft Boolean"),
        prerelease = get("prerelease") as? Boolean ?: throw JSONException("Expected prerelease Boolean"),
        notes = opt("body") as? String ?: "",
        assets = List(attached.length()) { index ->
            val asset = attached.getJSONObject(index)
            ReleaseAsset(
                name = asset.requiredString("name"),
                url = asset.requiredString("browser_download_url"),
                sizeBytes = asset.requiredInteger("size"),
                state = asset.requiredString("state"),
            )
        },
    )
}

private fun JSONObject.asManifest(): UpdateManifest =
    UpdateManifest(
        schema = requiredInteger("schema"),
        channel = requiredString("channel"),
        versionName = requiredString("versionName"),
        versionCode = requiredInteger("versionCode"),
        packageId = requiredString("packageId"),
        apk = requiredString("apk"),
        sha256 = requiredString("sha256"),
    )

private fun JSONObject.requiredString(key: String): String =
    get(key) as? String ?: throw JSONException("Expected text for $key")

private fun JSONObject.requiredInteger(key: String): Long = when (val value = get(key)) {
    is Int -> value.toLong()
    is Long -> value
    else -> throw JSONException("Expected integer for $key")
}

private inline fun <T> storage(block: () -> T): T = try {
    block()
} catch (error: IOException) {
    throw UpdateFailure(UpdateFailureKind.STORAGE, error)
} catch (error: SecurityException) {
    throw UpdateFailure(UpdateFailureKind.STORAGE, error)
}

private fun integrityFailure(): Nothing = throw UpdateFailure(UpdateFailureKind.INTEGRITY)
