package com.latenighthack.ktstore

import kotlinx.coroutines.runBlocking
import kotlin.random.Random
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class DesktopDatabaseFileTest {
    private val directory = TestDirectory()
    private val separator = if (usesWindowsPathRules) "\\" else "/"
    private val key = StoreKey.StringKey("id")
    private val store = StoreName("things")

    @AfterTest fun cleanUp() = directory.cleanup()

    private fun configuration(identity: String) = DatabaseConfiguration(identity, 1, listOf(StoreDeclaration(store, listOf(key), key)))

    private fun exists(path: String) = readFileBytes(path) != null

    /** Writes through createDatabase, closes, reopens and reads back, then deletes the database. */
    private fun roundTrip(location: String) = runBlocking {
        val config = configuration("roundtrip")
        val payload = "payload-${Random.nextInt()}".encodeToByteArray()
        val first = createDatabase(config, location)
        first.open()
        first.transaction(setOf(store)) { save(store, StoreRow(payload, listOf(key.bind("a")))) }
        first.close()
        val second = createDatabase(config, location)
        try {
            second.open()
            second.transaction(setOf(store), TransactionMode.READ_ONLY) {
                assertContentEquals(payload, get(store) as ByteArray)
            }
        } finally { second.deleteDatabase() }
        assertFalse(exists(location), "database file should be gone: $location")
    }

    @Test fun relativeLocationsAreRejectedByCreateDatabase() {
        val config = configuration("relative")
        assertFailsWith<IllegalArgumentException> { createDatabase(config, "relative.db") }
        assertFailsWith<IllegalArgumentException> { createDatabase(config, "./relative.db") }
        assertFailsWith<IllegalArgumentException> { createDatabase(config, null) }
    }

    @Test fun absoluteLocationRoundTrips() = roundTrip(directory.database("plain"))

    @Test fun nonAsciiAbsoluteLocationRoundTrips() {
        val nested = directory.path + separator + "ünïcødé-テスト-ключ"
        createDirectories(nested)
        val db = nested + separator + "tëst-データ.db"
        try { roundTrip(db) } finally {
            for (suffix in listOf("-wal", "-shm", "-journal")) removeFileIfExists(db + suffix)
            removeEmptyTestDirectory(nested)
        }
    }

    @Test fun deleteDatabaseRemovesWalAndShmFiles() = runBlocking {
        val path = directory.database("delete-wal")
        val driver = SqliteDriver(path)
        driver.execute("PRAGMA journal_mode=WAL").apply { step(); finalize() }
        driver.createTable("CREATE TABLE t (id INTEGER PRIMARY KEY)")
        driver.execute("INSERT INTO t (id) VALUES (?)").apply { bindInt(0, 1); step(); finalize() }
        assertTrue(exists(path))
        assertTrue(exists("$path-wal"), "wal file should exist while open")
        assertTrue(exists("$path-shm"), "shm file should exist while open")
        driver.deleteDatabase()
        for (suffix in listOf("", "-wal", "-shm", "-journal")) assertFalse(exists(path + suffix), suffix)
    }

    @Test fun deleteDatabaseSucceedsWhenNothingExists() = runBlocking {
        val path = directory.database("never-created")
        SqliteDriver(path).deleteDatabase()
        assertFalse(exists(path))
    }

    @Test fun deleteDatabaseRemovesAPlainDatabase() = runBlocking {
        val path = directory.database("plain-delete")
        val driver = SqliteDriver(path)
        driver.createTable("CREATE TABLE t (id INTEGER PRIMARY KEY)")
        assertNotNull(readFileBytes(path))
        driver.deleteDatabase()
        assertFalse(exists(path))
    }

    @Test fun blobsRoundTripByteExactAtEverySize() = runBlocking {
        val driver = SqliteDriver(directory.database("blob-read"))
        try {
            driver.createTable("CREATE TABLE blobs (id INTEGER PRIMARY KEY, value BLOB NOT NULL)")
            val values = listOf(0, 1, 7, 4_096, 83_348, 1_048_576).map { Random.nextBytes(it) }
            values.forEachIndexed { index, value ->
                driver.execute("INSERT INTO blobs (id, value) VALUES (?, ?)").apply { bindInt(0, index.toLong()); bindBytes(1, value); step(); finalize() }
            }
            val select = driver.selectAll("SELECT value FROM blobs ORDER BY id")
            val read = mutableListOf<ByteArray>()
            while (select.step()) read += select.getBytes(0)
            select.finalize()
            assertEquals(values.size, read.size)
            values.zip(read).forEach { (expected, actual) -> assertContentEquals(expected, actual) }
        } finally { driver.deleteDatabase() }
    }
}
