package com.latenighthack.ktstore

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * File-backed key-value store for Linux and Windows. [storeName] is an absolute path without extension; the
 * data lives in `<storeName>.kv` in the same format as the JVM delegate. Cross-process access is unsupported.
 */
public actual class PersistentKeyValueStoreDelegate actual constructor(storeName: String) : KeyValueStoreDelegate {
    private val filePath = "${requireAbsoluteLocation(storeName)}.kv"
    private val tempPath = "$filePath.tmp"
    private val mutex = Mutex()
    private val values = mutableMapOf<String, String>()
    private var isLoaded = false

    /** Test seam: runs after the temporary file is synced and before it replaces the real file. */
    internal var beforeReplaceForTest: (() -> Unit)? = null

    private fun ensureLoaded() {
        if (isLoaded) return

        removeFileIfExists(tempPath)

        readFileBytes(filePath)?.let { values.putAll(KeyValueFileFormat.decode(it.decodeToString())) }
        isLoaded = true
    }

    private fun persist(updated: Map<String, String>) {
        val bytes = KeyValueFileFormat.encode(updated).encodeToByteArray()

        parentDirectory(filePath)?.let { createDirectories(it) }

        writeFileSynced(tempPath, bytes)
        beforeReplaceForTest?.invoke()
        replaceFile(tempPath, filePath)
        parentDirectory(filePath)?.let { syncDirectory(it) }
    }

    /** Applies [change] to a copy and publishes it only after the file has been written. */
    private suspend fun mutate(validate: (() -> Unit)? = null, change: MutableMap<String, String>.() -> Unit) {
        mutex.withLock {
            validate?.invoke()
            ensureLoaded()

            val updated = LinkedHashMap(values)
            updated.change()
            persist(updated)

            values.clear()
            values.putAll(updated)
        }
    }

    actual override suspend fun getItem(key: String): String? = mutex.withLock {
        ensureLoaded()

        values[key]
    }

    actual override suspend fun saveItem(key: String, value: String) {
        mutate({ KeyValueFileFormat.requireEncodable(key, value) }) { this[key] = value }
    }

    actual override suspend fun deleteItem(key: String) {
        mutate { remove(key) }
    }

    actual override suspend fun deleteAll() {
        mutate { clear() }
    }
}
