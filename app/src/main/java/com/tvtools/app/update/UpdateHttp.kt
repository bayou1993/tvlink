package com.tvtools.app.update

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URI
import javax.net.ssl.HttpsURLConnection
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.ensureActive

internal class UpdateHttp(private val coroutineContext: CoroutineContext, timeoutMs: Long) {
    private val deadlineNanos = System.nanoTime() + timeoutMs * 1_000_000L

    fun ensureActive() {
        coroutineContext.ensureActive()
        if (System.nanoTime() - deadlineNanos >= 0) throw UpdateFailure(UpdateFailureKind.NETWORK)
    }

    fun readMetadata(uri: URI, expectedBytes: Long? = null, allowNotFound: Boolean = false): String? {
        val asset = expectedBytes != null
        val limit = expectedBytes ?: 2L * 1024 * 1024
        return request(uri, asset = asset, allowNotFound = allowNotFound) { content, length ->
            if (length > limit || (asset && length >= 0 && length != expectedBytes)) metadataFailure()
            val buffer = ByteArray(8 * 1024)
            val result = ByteArrayOutputStream()
            while (true) {
                ensureActive()
                val count = content.read(buffer)
                if (count == -1) break
                if (result.size().toLong() + count > limit) metadataFailure()
                result.write(buffer, 0, count)
            }
            if (asset && result.size().toLong() != expectedBytes) metadataFailure()
            result.toString(Charsets.UTF_8.name())
        }
    }

    fun <T : Any> readAsset(uri: URI, reader: (InputStream, Long) -> T): T =
        request(uri, asset = true, reader = reader) ?: throw UpdateFailure(UpdateFailureKind.NETWORK)

    private fun <T : Any> request(
        initialUri: URI,
        asset: Boolean,
        allowNotFound: Boolean = false,
        reader: (InputStream, Long) -> T,
    ): T? {
        var uri = initialUri
        var redirects = 0
        while (true) {
            ensureActive()
            val connection = try {
                uri.toURL().openConnection() as HttpsURLConnection
            } catch (error: IOException) {
                throw UpdateFailure(UpdateFailureKind.NETWORK, error)
            }
            try {
                connection.instanceFollowRedirects = false
                connection.connectTimeout = 8_000
                connection.readTimeout = 12_000
                connection.setRequestProperty("Accept-Encoding", "identity")
                connection.setRequestProperty("User-Agent", "TV-Tools-Android")
                if (!asset) {
                    connection.setRequestProperty("Accept", "application/vnd.github+json")
                    connection.setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
                }
                when (connection.responseCode) {
                    HttpURLConnection.HTTP_OK -> return connection.inputStream.use {
                        reader(it, connection.contentLengthLong)
                    }
                    HttpURLConnection.HTTP_NOT_FOUND -> if (allowNotFound) return null
                    301, 302, 303, 307, 308 -> {
                        val location = connection.getHeaderField("Location")
                        if (!asset || ++redirects > 4 || location == null) metadataFailure()
                        uri = UpdatePolicy.cdnRedirect(uri, location) ?: metadataFailure()
                        continue
                    }
                }
                throw UpdateFailure(UpdateFailureKind.NETWORK)
            } catch (error: IOException) {
                throw UpdateFailure(UpdateFailureKind.NETWORK, error)
            } finally {
                connection.disconnect()
            }
        }
    }

    private fun metadataFailure(): Nothing = throw UpdateFailure(UpdateFailureKind.METADATA)
}
