package com.tvtools.app.update

import java.net.URI
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdatePolicyTest {
    @Test
    fun stableAndBetaKeepTheirOwnReleaseChannels() {
        val beta = release()
        val stable = beta.copy(prerelease = false)
        val draft = beta.copy(draft = true)
        assertNull(UpdatePolicy.manifestAsset(beta, UpdateChannel.STABLE))
        assertNull(UpdatePolicy.manifestAsset(stable, UpdateChannel.BETA))
        assertNull(UpdatePolicy.manifestAsset(draft, UpdateChannel.BETA))
        assertEquals(15L, UpdatePolicy.betaVersionCode(beta))
        assertNull(UpdatePolicy.betaVersionCode(stable))
        assertNull(UpdatePolicy.betaVersionCode(draft))
        assertNull(UpdatePolicy.betaVersionCode(beta.copy(tag = "v1.95-beta.0015")))
        assertEquals(UpdatePolicy.MANIFEST_NAME, UpdatePolicy.manifestAsset(beta, UpdateChannel.BETA)?.name)
        assertEquals(UpdatePolicy.MANIFEST_NAME, UpdatePolicy.manifestAsset(stable, UpdateChannel.STABLE)?.name)
        assertNull(UpdatePolicy.manifestAsset(beta.copy(assets = listOf(apk)), UpdateChannel.BETA))
        expectMetadataFailure {
            UpdatePolicy.candidate(beta, manifest.copy(channel = "stable"), UpdateChannel.BETA, betaPackage, 14L)
        }
    }

    @Test
    fun versionCodeSelectsUpgradesEvenWhenVersionNameLooksOlder() {
        assertEquals(15L, candidate()?.versionCode)
        assertNull(candidate(installedCode = 15L))
        assertNull(candidate(installedCode = 16L))
        val olderLabel = manifest.copy(versionName = "1.8")
        val olderTag = "v1.8-beta.15"
        val olderRelease = release(apk.copy(url = apk.url.replace("/$tag/", "/$olderTag/"))).copy(tag = olderTag)
        assertEquals("1.8", candidate(metadata = olderLabel, entry = olderRelease)?.versionName)
        expectMetadataFailure { candidate(metadata = olderLabel) }
    }

    @Test
    fun stableUpgradeMustMatchTheTaggedVersionAndIncreaseTheInstalledCode() {
        val stableTag = "v2.00"
        val stablePackage = "com.tvtools.app"
        val entry = release(apk.copy(url = apk.url.replace("/$tag/", "/$stableTag/")))
            .copy(tag = stableTag, prerelease = false)
        val metadata = manifest.copy(
            channel = "stable", packageId = stablePackage, versionName = "2.00", versionCode = 17L,
        )
        assertEquals(17L, UpdatePolicy.candidate(entry, metadata, UpdateChannel.STABLE, stablePackage, 16L)?.versionCode)
        assertNull(UpdatePolicy.candidate(entry, metadata, UpdateChannel.STABLE, stablePackage, 17L))
        expectMetadataFailure {
            UpdatePolicy.candidate(
                entry, metadata.copy(versionName = "2.01"), UpdateChannel.STABLE, stablePackage, 16L,
            )
        }
    }

    @Test
    fun metadataMustNameExactlyOneUploadedApkFromTheSameTagAndRepo() {
        val otherUrls = listOf(
            apk.url.replace("/$tag/", "/v1.95-beta.999/"),
            apk.url.replace("/TV-Tools/", "/Other-Repo/"),
            apk.url.replace("github.com", "github.com.example.org"),
            apk.url.replace("https:", "http:"),
            apk.url + "?download=true",
        )
        for (url in otherUrls) {
            expectMetadataFailure { candidate(entry = release(apk.copy(url = url))) }
        }
        expectMetadataFailure { candidate(metadata = manifest.copy(apk = "../$apkName")) }
        expectMetadataFailure { candidate(metadata = manifest.copy(apk = "another.apk")) }
        expectMetadataFailure { candidate(metadata = manifest.copy(packageId = "com.tvtools.app")) }
        expectMetadataFailure { candidate(metadata = manifest.copy(sha256 = "abc")) }
        expectMetadataFailure { candidate(entry = release(apk.copy(state = "new"))) }
        expectMetadataFailure { candidate(entry = release(apk.copy(sizeBytes = UpdatePolicy.MAX_APK_BYTES + 1))) }
        expectMetadataFailure { candidate(entry = release(apk, apk)) }
        expectMetadataFailure {
            UpdatePolicy.manifestAsset(
                release().copy(assets = listOf(metadataAsset.copy(url = apk.url), apk)),
                UpdateChannel.BETA,
            )
        }
    }

    @Test
    fun assetRedirectsOnlyGoToApprovedHttpsHosts() {
        val initial = URI.create(apk.url)
        val cdn = "https://release-assets.githubusercontent.com/github-production-release-asset/a?signature=valid"
        assertEquals(cdn, UpdatePolicy.cdnRedirect(initial, cdn).toString())
        val rejected = listOf(
            "http://release-assets.githubusercontent.com/a",
            "https://release-assets.githubusercontent.com.example/a",
            "https://release-assets.githubusercontent.com@evil.example/a",
            "https://user@release-assets.githubusercontent.com/a",
            "https://release-assets.githubusercontent.com:80/a",
            "https://github.com/Other/Other/releases/download/v2/other.apk",
            "https://release-assets.githubusercontent.com/a#fragment",
            "file:///sdcard/local.apk",
            "/Avithegod2010/TV-Tools/releases/download/$tag/$apkName",
        )
        for (location in rejected) {
            assertNull(location, UpdatePolicy.cdnRedirect(initial, location))
        }
    }

    @Test
    fun signedArchiveMustMatchTheInstalledSignerAndReleaseIdentity() {
        val update = requireNotNull(candidate())
        val signers = setOf("current-cert")
        fun check(
            code: Long = 15L,
            archivePackage: String = betaPackage,
            archiveName: String = "1.95",
            archiveSigners: Set<String> = signers,
            installedSigners: Set<String> = signers,
            installedCode: Long = 14L,
            debug: Boolean = false,
        ) = UpdatePolicy.archiveMatches(
            update, installedCode, archivePackage, code, archiveName, installedSigners, archiveSigners, debug,
        )

        assertTrue(check())
        assertFalse(check(code = 16L))
        assertFalse(check(archivePackage = "com.tvtools.app"))
        assertFalse(check(archiveName = "1.96"))
        assertFalse(check(archiveSigners = setOf("other-cert")))
        assertFalse(check(archiveSigners = signers + "extra-cert"))
        assertFalse(check(archiveSigners = emptySet(), installedSigners = emptySet()))
        assertFalse(check(installedCode = 15L))
        assertFalse(check(debug = true))
    }

    @Test
    fun aSecondDownloadWaitsAndCancellationReleasesTheGate() = runBlocking {
        withTimeout(5_000) {
            val gate = UpdateDownloadGate()
            val entered = CompletableDeferred<Unit>()
            val blocked = CompletableDeferred<Unit>()
            val first = async {
                gate.run {
                    entered.complete(Unit)
                    blocked.await()
                }
            }
            entered.await()
            val second = async(start = CoroutineStart.UNDISPATCHED) { gate.run { "second" } }
            assertFalse(second.isCompleted)
            first.cancelAndJoin()
            assertEquals("second", second.await())
        }
    }

    @Test
    fun digestsUseLowercaseSha256Hex() {
        assertEquals(
            "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
            sha256("abc".encodeToByteArray()),
        )
    }

    private fun candidate(
        metadata: UpdateManifest = manifest,
        entry: ReleaseEntry = release(),
        installedCode: Long = 14L,
    ) = UpdatePolicy.candidate(entry, metadata, UpdateChannel.BETA, betaPackage, installedCode)

    private fun expectMetadataFailure(block: () -> Unit) {
        val error = assertThrows(UpdateFailure::class.java) { block() }
        assertEquals(UpdateFailureKind.METADATA, error.kind)
    }

    private fun release(vararg apks: ReleaseAsset): ReleaseEntry =
        ReleaseEntry(
            tag = tag,
            draft = false,
            prerelease = true,
            notes = "Notes",
            assets = if (apks.isEmpty()) listOf(metadataAsset, apk) else listOf(metadataAsset, *apks),
        )

    private val tag = "v1.95-beta.15"
    private val betaPackage = "com.tvtools.app.beta"
    private val apkName = "tv-tools-1.95-beta.apk"
    private val baseAssetUrl = "https://github.com/Avithegod2010/TV-Tools/releases/download/$tag"
    private val apk = ReleaseAsset(apkName, "$baseAssetUrl/$apkName", 25_000L, "uploaded")
    private val metadataAsset = ReleaseAsset(
        UpdatePolicy.MANIFEST_NAME,
        "$baseAssetUrl/${UpdatePolicy.MANIFEST_NAME}",
        100L,
        "uploaded",
    )
    private val manifest = UpdateManifest(1L, "beta", "1.95", 15L, betaPackage, apkName, "a".repeat(64))
}
