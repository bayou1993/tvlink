package com.tvtools.app.data

import com.google.gson.Strictness
import com.google.gson.stream.JsonReader
import com.google.gson.stream.JsonToken
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.StringReader
import java.net.HttpURLConnection
import java.net.URL
import java.nio.ByteBuffer
import java.time.LocalDate
import java.time.format.DateTimeParseException
import javax.net.ssl.HttpsURLConnection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

internal data class Announcement(
    val title: String,
    val message: String,
    val publishedOn: LocalDate,
)

/** A public, read-only feed. Requests start when the Announcements screen opens or refreshes. */
internal object AnnouncementFeed {
    private const val url =
        "https://raw.githubusercontent.com/Avithegod2010/TV-Tools/main/announcements.json"
    internal const val maxBytes = 64 * 1024
    private const val maxEntries = 20
    private val datePattern = Regex("[0-9]{4}-[0-9]{2}-[0-9]{2}")

    suspend fun load(): List<Announcement> = withContext(Dispatchers.IO) {
        val deadline = System.nanoTime() + 10_000_000_000L
        val request = URL(url).openConnection() as HttpsURLConnection
        try {
            request.instanceFollowRedirects = false
            request.useCaches = false
            request.connectTimeout = 5_000
            request.readTimeout = 5_000
            request.setRequestProperty("Accept", "application/json")
            request.setRequestProperty("Accept-Encoding", "identity")
            request.setRequestProperty("User-Agent", "TV-Tools-Android")
            val code = request.responseCode
            // No announcements have been published yet: an empty feed is not an error.
            if (code == HttpURLConnection.HTTP_NOT_FOUND) return@withContext emptyList()
            if (code != HttpURLConnection.HTTP_OK || request.contentLengthLong > maxBytes) {
                throw IOException("Announcements unavailable")
            }
            request.inputStream.use { input ->
                parse(readText(input) {
                    coroutineContext.ensureActive()
                    if (System.nanoTime() - deadline >= 0) throw IOException("Announcements timed out")
                })
            }
        } finally {
            request.disconnect()
        }
    }

    internal fun readText(input: InputStream, checkActive: () -> Unit = {}): String {
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(4096)
        while (true) {
            checkActive()
            val count = input.read(buffer)
            if (count == -1) break
            if (output.size() + count > maxBytes) throw IOException("Announcements exceed the size limit")
            output.write(buffer, 0, count)
        }
        return Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(output.toByteArray())).toString()
    }

    internal fun parse(text: String): List<Announcement> = JsonReader(StringReader(text)).use { json ->
        json.strictness = Strictness.STRICT
        var versionSeen = false
        var entries: List<Announcement>? = null
        try {
            json.beginObject()
            while (json.hasNext()) {
                when (json.nextName()) {
                    "schema" -> {
                        if (versionSeen || json.peek() != JsonToken.NUMBER || json.nextString() != "1") invalid()
                        versionSeen = true
                    }
                    "announcements" -> {
                        if (entries != null) invalid()
                        entries = readEntries(json)
                    }
                    else -> invalid()
                }
            }
            json.endObject()
            if (!versionSeen || json.peek() != JsonToken.END_DOCUMENT) invalid()
            entries?.sortedByDescending(Announcement::publishedOn) ?: invalid()
        } catch (_: IllegalStateException) {
            invalid()
        } catch (_: DateTimeParseException) {
            invalid()
        }
    }

    private fun readEntries(json: JsonReader): List<Announcement> = buildList {
        json.beginArray()
        while (json.hasNext()) {
            if (size == maxEntries) invalid()
            add(readEntry(json))
        }
        json.endArray()
    }

    private fun readEntry(json: JsonReader): Announcement {
        var title: String? = null
        var message: String? = null
        var publishedOn: LocalDate? = null
        json.beginObject()
        while (json.hasNext()) {
            when (json.nextName()) {
                "title" -> {
                    if (title != null) invalid()
                    title = json.readText(120, multiline = false)
                }
                "message" -> {
                    if (message != null) invalid()
                    message = json.readText(2000, multiline = true)
                }
                "publishedOn" -> {
                    if (publishedOn != null) invalid()
                    val date = json.readText(10, multiline = false)
                    if (!datePattern.matches(date)) invalid()
                    publishedOn = LocalDate.parse(date)
                }
                else -> invalid()
            }
        }
        json.endObject()
        return Announcement(title ?: invalid(), message ?: invalid(), publishedOn ?: invalid())
    }

    private fun JsonReader.readText(limit: Int, multiline: Boolean): String {
        if (peek() != JsonToken.STRING) invalid()
        val value = nextString()
        if (value.length > limit || value.isBlank() ||
            value.any { it.isISOControl() && !(multiline && it == '\n') }
        ) {
            invalid()
        }
        return value.trim()
    }

    private fun invalid(): Nothing = throw IOException("Invalid announcements feed")
}
