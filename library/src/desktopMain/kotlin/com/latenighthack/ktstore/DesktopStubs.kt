package com.latenighthack.ktstore

// Temporary actuals so linux/mingw compile; replaced by real implementations in later tickets.

// TODO(T02): bundled SQLite amalgamation; T03 moves SqliteDriver/SqlStoreDelegate to nativeMain
actual fun createDatabase(configuration: DatabaseConfiguration, location: String?): Database =
    throw NotImplementedError("Desktop createDatabase lands in T02/T03")

// TODO(T03): move the Apple actual to nativeMain
internal actual fun mapStorageFailure(error: Throwable): Throwable = error

// TODO(T03): native SqlStoreDelegate-backed delegate
public actual fun createStoreDelegate(db: String): StoreDelegate =
    throw NotImplementedError("Desktop createStoreDelegate lands in T03")

// TODO(T04): file-backed key-value store
public actual class PersistentKeyValueStoreDelegate actual constructor(storeName: String) : KeyValueStoreDelegate {
    actual override suspend fun getItem(key: String): String? = throw NotImplementedError("Desktop key-value store lands in T04")

    actual override suspend fun saveItem(key: String, value: String): Unit = throw NotImplementedError("Desktop key-value store lands in T04")

    actual override suspend fun deleteItem(key: String): Unit = throw NotImplementedError("Desktop key-value store lands in T04")

    actual override suspend fun deleteAll(): Unit = throw NotImplementedError("Desktop key-value store lands in T04")
}
