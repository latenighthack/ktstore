package com.latenighthack.ktstore

import java.io.File

actual class PersistentKeyValueStoreDelegate actual constructor(private val storeName: String): KeyValueStoreDelegate {
    private val filePath = "$storeName.yaml"

    private val values = mutableMapOf<String, String>()
    private var isLoaded = false

    private suspend fun ensureContents() {
        if (!isLoaded) {
            isLoaded = true
            values.putAll(loadContents())
        }
    }

    actual override suspend fun getItem(key: String): String? {
        ensureContents()

        return values[key]
    }

    actual override suspend fun saveItem(key: String, value: String) {
        KeyValueFileFormat.requireEncodable(key, value)

        ensureContents()

        values[key] = value

        writeContents()
    }

    actual override suspend fun deleteItem(key: String) {
        ensureContents()

        values.remove(key)

        writeContents()
    }

    actual override suspend fun deleteAll() {
        values.clear()

        writeContents()
    }

    private suspend fun writeContents() {
        File(filePath).writeText(KeyValueFileFormat.encode(values))
    }

    private suspend fun loadContents(): MutableMap<String, String> {
        val file = File(filePath)

        if (!file.exists()) {
            return mutableMapOf()
        }

        return KeyValueFileFormat.decode(file.readText())
    }
}
