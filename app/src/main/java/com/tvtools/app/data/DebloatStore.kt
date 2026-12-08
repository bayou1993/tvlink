package com.tvtools.app.data

import android.util.AtomicFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** Private, append-only history of debloat changes. Corrupt data is discarded. */
class DebloatStore internal constructor(private val file: File) {

    private val atomic = AtomicFile(file)
    // A process-wide lock per file: a recreated ViewModel (rotation) must not race the
    // instance that is still finishing an append.
    private val mutex = fileLocks.computeIfAbsent(file.absolutePath) { Mutex() }

    init {
        file.parentFile?.mkdirs()
    }

    suspend fun load(): List<DebloatRecord> = withContext(Dispatchers.IO) {
        mutex.withLock { readUnsafe() }
    }

    suspend fun replace(records: List<DebloatRecord>) = withContext(Dispatchers.IO) {
        mutex.withLock { writeUnsafe(records.takeLast(MAX_RECORDS)) }
    }

    suspend fun append(record: DebloatRecord) = withContext(Dispatchers.IO) {
        mutex.withLock { writeUnsafe((readUnsafe() + record).takeLast(MAX_RECORDS)) }
    }

    suspend fun clear(): Unit = withContext(Dispatchers.IO) {
        mutex.withLock { atomic.delete() }
    }

    private fun readUnsafe(): List<DebloatRecord> = try {
        val text = atomic.openRead().use { it.readBytes().toString(Charsets.UTF_8) }
        val array = JSONArray(text)
        (0 until array.length()).mapNotNull { index ->
            runCatching {
                val item = array.getJSONObject(index)
                DebloatRecord(
                    packageName = item.getString("packageName"),
                    label = item.optString("label").ifEmpty { null },
                    listId = item.optString("listId").ifEmpty { null },
                    action = item.getString("action"),
                    atMs = item.getLong("atMs"),
                    success = item.optBoolean("success"),
                    host = item.optString("host").ifEmpty { null },
                )
            }.getOrNull()
        }
    } catch (_: Exception) {
        emptyList()
    }

    private fun writeUnsafe(records: List<DebloatRecord>) {
        val array = JSONArray()
        records.forEach { record ->
            array.put(
                JSONObject()
                    .put("packageName", record.packageName)
                    .put("label", record.label ?: JSONObject.NULL)
                    .put("listId", record.listId ?: JSONObject.NULL)
                    .put("action", record.action)
                    .put("atMs", record.atMs)
                    .put("success", record.success)
                    .put("host", record.host ?: JSONObject.NULL),
            )
        }
        val output = atomic.startWrite()
        try {
            output.write(array.toString().toByteArray(Charsets.UTF_8))
            output.flush()
            atomic.finishWrite(output)
        } catch (e: Exception) {
            atomic.failWrite(output)
            throw e
        }
    }

    companion object {
        private const val MAX_RECORDS = 500
        private val fileLocks = java.util.concurrent.ConcurrentHashMap<String, Mutex>()

        fun from(filesDir: File): DebloatStore =
            DebloatStore(File(filesDir, "debloat_history.json"))
    }
}
