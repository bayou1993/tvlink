package com.tvtools.app.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.tvtools.app.R
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL

private val Context.debloatSourceDataStore by preferencesDataStore(name = "debloat_source")

/** Where the debloat catalog comes from. A null base URL means the bundled CleanYourTV lists. */
data class DebloatSourceConfig(val baseUrl: String?, val label: String)

/** Result of loading a catalog, including the cache-fallback status shown in the UI. */
data class DebloatLoadResult(
    val index: DebloatIndex?,
    val error: String?,
    val usedCache: Boolean,
)

/** A readable, typed failure from a remote list source. */
class DebloatSourceException(val reason: String? = null, detail: String? = null) :
    IOException(detail ?: reason.orEmpty())

/** Loads the bundled index or a user-supplied HTTPS "raw" folder with an index.json. */
object DebloatSource {

    const val BUNDLED_LABEL = "cleanyourtv"
    const val BUNDLED_SOURCE_URL = "https://github.com/Gathin23/cleanyourtv"
    const val HELP_URL = "https://github.com/Avithegod2010/TV-Tools/blob/main/docs/DEBLOAT-LISTS.md"

    internal const val INDEX_FILE = "index.json"
    private const val TIMEOUT_MS = 15_000
    private const val MAX_BYTES = 8 * 1024 * 1024

    private val KEY_BASE_URL = stringPreferencesKey("base_url")
    private val KEY_LABEL = stringPreferencesKey("label")

    /** Emits when the source is changed so screens that already exist can reload it. */
    val sourceChanges = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    private val devicesArray = Regex("\"devices\"\\s*:\\s*\\[")

    suspend fun load(context: Context): DebloatSourceConfig = withContext(Dispatchers.IO) {
        val prefs = context.debloatSourceDataStore.data.first()
        val baseUrl = prefs[KEY_BASE_URL]?.takeIf { it.isNotBlank() }?.let(::normalizeBaseUrl)
        if (baseUrl == null) {
            DebloatSourceConfig(null, BUNDLED_LABEL)
        } else {
            DebloatSourceConfig(
                baseUrl = baseUrl,
                label = prefs[KEY_LABEL]?.takeIf { it.isNotBlank() } ?: labelFor(baseUrl),
            )
        }
    }

    /** Pass null to go back to the bundled CleanYourTV lists. */
    suspend fun saveBaseUrl(context: Context, baseUrl: String?) = withContext(Dispatchers.IO) {
        val normalized = if (baseUrl == null) {
            null
        } else {
            normalizeBaseUrl(baseUrl)
                ?: throw IllegalArgumentException(context.getString(R.string.debloat_source_invalid_url))
        }
        context.debloatSourceDataStore.edit { prefs ->
            if (normalized == null) {
                prefs.remove(KEY_BASE_URL)
                prefs.remove(KEY_LABEL)
            } else {
                prefs[KEY_BASE_URL] = normalized
                prefs[KEY_LABEL] = labelFor(normalized)
            }
        }
    }

    /**
     * Trim whitespace, insist on HTTPS, turn a full index.json URL into its folder,
     * and always return a URL ending in '/'. Null means the value is not usable.
     */
    internal fun normalizeBaseUrl(input: String): String? {
        val value = input.trim()
        if (value.isEmpty() || !value.startsWith("https://", ignoreCase = true)) return null
        val uri = runCatching { URI.create(value) }.getOrNull() ?: return null
        if (!uri.scheme.equals("https", ignoreCase = true) || uri.host.isNullOrBlank()) return null
        val authority = uri.authority?.substringAfterLast('@') ?: return null
        if (authority.isBlank()) return null
        var path = uri.rawPath.orEmpty()
        if (isIndexUrl(value)) path = path.substringBeforeLast('/')
        if (!path.startsWith("/")) path = "/$path"
        if (!path.endsWith("/")) path += "/"
        return "https://$authority$path"
    }

    internal fun isIndexUrl(url: String): Boolean {
        val path = runCatching { URI.create(url.trim()).rawPath }.getOrNull() ?: return false
        return path.substringAfterLast('/').equals(INDEX_FILE, ignoreCase = true)
    }

    /** Host shown in the source chip when a custom folder is used. */
    internal fun labelFor(baseUrl: String): String {
        val host = runCatching { URI.create(baseUrl.trim()).host }.getOrNull().orEmpty()
        return host.removePrefix("www.").ifEmpty { baseUrl.trim().trimEnd('/') }
    }

    /** List file names must stay inside the raw folder. */
    internal fun safeListFile(file: String): Boolean =
        file.isNotBlank() && file.length <= 200 && file != "." && file != ".." &&
            !file.contains('/') && !file.contains('\\') && !file.contains("..")

    /** Cheap shape guard so a missing devices array gives a readable error. */
    internal fun hasDevicesArray(json: String): Boolean = devicesArray.containsMatchIn(json)

    /** Parse an index, skipping malformed rows rather than discarding the whole catalog. */
    internal fun parseIndex(text: String): DebloatIndex {
        if (!hasDevicesArray(text)) throw DebloatSourceException("no_devices")
        val json = runCatching { JSONObject(text) }
            .getOrElse { throw DebloatSourceException("bad_json", readable(it)) }
        val array = runCatching { json.getJSONArray("devices") }
            .getOrElse { throw DebloatSourceException("no_devices") }
        val profiles = (0 until array.length()).mapNotNull { i ->
            runCatching {
                val item = array.getJSONObject(i)
                val id = item.getString("id").trim()
                val file = item.getString("file").trim()
                if (id.isEmpty() || !safeListFile(file)) return@runCatching null
                DebloatProfile(
                    id = id,
                    tv = item.getString("tv"),
                    brand = item.getString("brand"),
                    os = item.getString("os"),
                    notes = item.getString("notes"),
                    file = file,
                )
            }.getOrNull()
        }
        if (profiles.isEmpty()) throw DebloatSourceException("no_usable")
        return DebloatIndex(
            version = json.optInt("version"),
            source = json.optString("source"),
            sourceUrl = json.optString("sourceUrl"),
            license = json.optString("license"),
            devices = profiles,
        )
    }

    /** Convenience API: the catalog, or a typed error with a readable message. */
    suspend fun loadIndex(context: Context, config: DebloatSourceConfig): Result<DebloatIndex> {
        val loaded = loadIndexWithCache(context, config)
        val index = loaded.index
        return if (index != null) {
            Result.success(index)
        } else {
            Result.failure(
                DebloatSourceException(
                    detail = loaded.error ?: context.getString(R.string.debloat_source_error_unknown),
                ),
            )
        }
    }

    /**
     * Full load status. A failed remote fetch falls back to the last good download
     * for that source and reports the problem through [DebloatLoadResult.error].
     */
    suspend fun loadIndexWithCache(
        context: Context,
        config: DebloatSourceConfig,
    ): DebloatLoadResult = withContext(Dispatchers.IO) {
        if (config.baseUrl == null) {
            return@withContext try {
                DebloatLoadResult(parseIndex(readAsset(context, "debloat/index.json")), null, false)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                DebloatLoadResult(
                    null,
                    localize(context, DebloatSourceException("bundled", readable(e))),
                    false,
                )
            }
        }
        val base = normalizeBaseUrl(config.baseUrl)
        if (base == null) {
            return@withContext DebloatLoadResult(
                null,
                context.getString(R.string.debloat_source_invalid_url),
                false,
            )
        }
        val cache = cacheFile(context, "debloat-index-", base, ".json")
        try {
            val text = fetch(context, base + INDEX_FILE)
            val index = parseIndex(text)
            cache.writeText(text, Charsets.UTF_8)
            DebloatLoadResult(index, null, false)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val error = localize(context, e)
            val cached = readCache(cache)?.let { runCatching { parseIndex(it) }.getOrNull() }
            if (cached != null) DebloatLoadResult(cached, error, true)
            else DebloatLoadResult(null, error, false)
        }
    }

    /** Text of one list. Remote lists use the same HTTPS folder and are cached too. */
    suspend fun loadListText(
        context: Context,
        config: DebloatSourceConfig,
        file: String,
    ): Result<String> = withContext(Dispatchers.IO) {
        if (!safeListFile(file)) {
            return@withContext Result.failure(DebloatSourceException("no_usable"))
        }
        if (config.baseUrl == null) {
            return@withContext try {
                Result.success(readAsset(context, "debloat/lists/$file"))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Result.failure(
                    DebloatSourceException(
                        detail = context.getString(R.string.debloat_source_error_bundled, readable(e)),
                    ),
                )
            }
        }
        val base = normalizeBaseUrl(config.baseUrl)
        if (base == null) {
            return@withContext Result.failure(DebloatSourceException("bad_scheme"))
        }
        val cache = cacheFile(context, "debloat-list-", base + file, ".txt")
        try {
            val text = fetch(context, base + file)
            cache.writeText(text, Charsets.UTF_8)
            Result.success(text)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val cached = readCache(cache)
            if (cached != null) {
                Result.success(cached)
            } else {
                Result.failure(
                    DebloatSourceException(
                        detail = context.getString(R.string.debloat_source_error_list_fetch, localize(context, e)),
                    ),
                )
            }
        }
    }

    private fun readAsset(context: Context, path: String): String =
        context.assets.open(path).bufferedReader(Charsets.UTF_8).use { it.readText() }

    private fun fetch(context: Context, url: String): String {
        if (!url.startsWith("https://", ignoreCase = true)) {
            throw DebloatSourceException("bad_scheme")
        }
        val connection = URL(url).openConnection() as HttpURLConnection
        connection.connectTimeout = TIMEOUT_MS
        connection.readTimeout = TIMEOUT_MS
        // Never follow a redirect off HTTPS.
        connection.instanceFollowRedirects = false
        try {
            val code = connection.responseCode
            if (code !in 200..299) throw DebloatSourceException("http", "HTTP $code")
            val stream = connection.inputStream
                ?: throw DebloatSourceException("http", context.getString(R.string.debloat_source_error_empty))
            return stream.use { readLimited(context, it) }
        } finally {
            connection.disconnect()
        }
    }

    private fun readLimited(context: Context, input: InputStream): String {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(16 * 1024)
        var total = 0
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            total += count
            if (total > MAX_BYTES) throw DebloatSourceException("too_large")
            out.write(buffer, 0, count)
        }
        return out.toString(Charsets.UTF_8.name()).also {
            if (it.isBlank()) {
                throw DebloatSourceException("http", context.getString(R.string.debloat_source_error_empty))
            }
        }
    }

    private fun cacheFile(context: Context, prefix: String, key: String, suffix: String): File =
        File(context.filesDir, "$prefix${Integer.toUnsignedString(key.hashCode())}$suffix")

    private fun readCache(file: File): String? =
        if (file.exists()) runCatching { file.readText(Charsets.UTF_8) }.getOrNull() else null

    private fun localize(context: Context, error: Exception): String {
        val reason = (error as? DebloatSourceException)?.reason
        val detail = error.localizedMessage?.takeIf { it.isNotBlank() }.orEmpty()
        return when (reason) {
            "no_devices", "no_usable" -> context.getString(R.string.debloat_source_error_no_index)
            "bad_json" -> context.getString(R.string.debloat_source_error_parse, detail)
            "bundled" -> context.getString(R.string.debloat_source_error_bundled, detail)
            "too_large" -> context.getString(R.string.debloat_source_error_too_large)
            "bad_scheme" -> context.getString(R.string.debloat_source_invalid_url)
            "no_index" -> context.getString(R.string.debloat_source_error_no_index)
            else -> context.getString(
                R.string.debloat_source_error_fetch,
                detail.ifBlank { error.javaClass.simpleName },
            )
        }
    }

    private fun readable(error: Throwable): String =
        error.localizedMessage?.takeIf { it.isNotBlank() } ?: error.javaClass.simpleName
}
