package com.tvtools.app.update

import java.net.URI
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class StartupUpdateCheckTest {
    @Test
    fun repeatedStartupSharesOneLookupAndDismissalKeepsManualCandidate() = runBlocking {
        val check = StartupUpdateCheck(this)
        val response = CompletableDeferred<Unit>()
        var requests = 0
        check.start {
            requests++
            response.await()
            availableUpdate
        }
        check.start {
            requests++
            null
        }

        val sharedCheck = requireNotNull(check.inFlightCheck())
        response.complete(Unit)
        assertSame(availableUpdate, sharedCheck.await().getOrThrow())
        assertEquals(1, requests)
        assertNull(check.inFlightCheck())
        assertSame(availableUpdate, check.offer.value)

        check.dismiss()
        check.start {
            requests++
            null
        }
        assertNull(check.inFlightCheck())
        assertEquals(1, requests)
        assertNull(check.offer.value)
        assertSame(availableUpdate, check.candidate.value)
    }

    @Test
    fun failedStartupStaysSilentWhileSharingErrorWithManualCheck() = runBlocking {
        val check = StartupUpdateCheck(this)
        val response = CompletableDeferred<Unit>()
        val failure = UpdateFailure(UpdateFailureKind.NETWORK)
        check.start {
            response.await()
            throw failure
        }

        val sharedCheck = requireNotNull(check.inFlightCheck())
        response.complete(Unit)
        assertSame(failure, sharedCheck.await().exceptionOrNull())
        assertNull(check.offer.value)
        assertNull(check.candidate.value)
    }

    private val availableUpdate = AppUpdate(
        versionName = "2.01",
        versionCode = 22,
        releaseNotes = "",
        sizeBytes = 1024,
        releaseUrl = "https://github.com/Avithegod2010/TV-Tools/releases/tag/v2.01",
        assetUrl = URI.create("https://github.com/Avithegod2010/TV-Tools/releases/download/v2.01/TV-Tools.apk"),
        sha256 = "0".repeat(64),
        packageId = "com.tvtools.app",
        channel = UpdateChannel.STABLE,
    )
}
