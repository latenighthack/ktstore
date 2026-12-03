package com.latenighthack.ktstore

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.toKString
import sqlite3.sqlite3_compileoption_used
import sqlite3.sqlite3_libversion
import sqlite3.sqlite3_threadsafe
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

/** Proves the bundled amalgamation (library/src/nativeInterop/sqlite) is what is linked, with the intended options. */
@OptIn(ExperimentalForeignApi::class)
class BundledSqliteVersionTest {
    @Test
    fun linksTheVendoredVersion() {
        // Must be updated together with library/src/nativeInterop/sqlite/VERSION.
        assertEquals("3.54.1", sqlite3_libversion()?.toKString())
    }

    @Test
    fun compiledWithChosenOptions() {
        assertEquals(1, sqlite3_threadsafe(), "SQLITE_THREADSAFE=1 (serialized)")
        for (option in listOf("THREADSAFE=1", "DQS=0", "OMIT_LOAD_EXTENSION", "DEFAULT_WAL_SYNCHRONOUS=1", "DEFAULT_MEMSTATUS=0", "OMIT_AUTORESET", "USE_URI", "ENABLE_MATH_FUNCTIONS")) {
            assertNotEquals(0, sqlite3_compileoption_used(option), "missing compile option $option")
        }
    }
}
