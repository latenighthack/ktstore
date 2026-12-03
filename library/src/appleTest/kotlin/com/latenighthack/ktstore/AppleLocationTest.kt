package com.latenighthack.ktstore

import kotlinx.coroutines.runBlocking
import platform.Foundation.NSFileManager
import platform.Foundation.NSTemporaryDirectory
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AppleLocationTest {
    private fun exists(path: String) = NSFileManager.defaultManager.fileExistsAtPath(path)

    @Test fun relativeLocationResolvesIntoDocuments() {
        val resolved = resolveLocation("rel-${Random.nextLong()}.db")
        assertTrue(resolved.startsWith("/") && resolved.contains("Documents"), resolved)
        assertEquals("/abs/x.db", resolveLocation("/abs/x.db"))
    }

    @Test fun createDatabaseStillRejectsRelativeLocation() {
        assertFailsWith<IllegalArgumentException> { createDatabase(DatabaseConfiguration("t", 1, emptyList()), "relative.db") }
        assertFailsWith<IllegalArgumentException> { createDatabase(DatabaseConfiguration("t", 1, emptyList()), null) }
    }

    @Test fun deleteDatabaseRemovesWalAndShmFiles() = runBlocking {
        val path = NSTemporaryDirectory() + "delete-wal-${Random.nextLong()}.db"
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
        val path = NSTemporaryDirectory() + "never-created-${Random.nextLong()}.db"
        SqliteDriver(path).deleteDatabase()
        assertFalse(exists(path))
    }
}
