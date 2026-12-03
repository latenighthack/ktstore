package com.latenighthack.ktstore

import kotlinx.coroutines.runBlocking
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Windows path forms accepted by createDatabase. UNC acceptance is covered by the classifier only: it needs a real share to open. */
class MingwDatabaseLocationTest {
    private val directory = TestDirectory()
    private val key = StoreKey.StringKey("id")
    private val store = StoreName("things")

    @AfterTest fun cleanUp() = directory.cleanup()

    private fun roundTrip(location: String) = runBlocking {
        val config = DatabaseConfiguration("win", 1, listOf(StoreDeclaration(store, listOf(key), key)))
        val db = createDatabase(config, location)
        try {
            db.open()
            db.transaction(setOf(store)) { save(store, StoreRow("v".encodeToByteArray(), listOf(key.bind("a")))) }
            db.transaction(setOf(store), TransactionMode.READ_ONLY) { assertEquals("v", (get(store) as ByteArray).decodeToString()) }
        } finally { db.deleteDatabase() }
    }

    @Test fun driveLetterBackslashPathIsAccepted() {
        val path = directory.database("drive")
        assertTrue(path[1] == ':' && path[2] == '\\', path)
        roundTrip(path)
    }

    @Test fun driveLetterForwardSlashPathIsAccepted() = roundTrip(directory.database("forward").replace('\\', '/'))

    @Test fun mixedSeparatorsAreAccepted() {
        val path = directory.database("mixed")
        roundTrip(path.substringBeforeLast('\\') + "/" + path.substringAfterLast('\\'))
    }

    @Test fun nonAsciiDriveFileNameIsAccepted() = roundTrip(directory.database("ünïcødé-テスト"))

    @Test fun uncPathsPassTheClassifier() {
        for (p in listOf("\\\\server\\share\\x.db", "//server/share/x.db", "\\\\?\\C:\\x.db")) {
            assertEquals(p, resolveLocation(p))
            assertTrue(isAbsoluteLocation(p, true), p)
        }
    }

    @Test fun relativeAndDriveRelativePathsAreRejected() {
        val config = DatabaseConfiguration("win", 1, emptyList())
        for (p in listOf("relative.db", "\\rooted.db", "/rooted.db", "C:drive-relative.db", "\\\\server")) {
            assertFailsWith<IllegalArgumentException>(p) { createDatabase(config, p) }
            assertFalse(isAbsoluteLocation(p, true), p)
        }
    }
}
