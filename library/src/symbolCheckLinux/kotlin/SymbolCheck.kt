@file:OptIn(kotlin.experimental.ExperimentalNativeApi::class)

package com.latenighthack.ktstore.symbolcheck

import com.latenighthack.ktstore.SqliteDriver
import kotlinx.coroutines.runBlocking

/** Exported on purpose; opens a real database so the bundled SQLite is pulled into the shared library. */
@CName("ktstore_symbolcheck_probe")
fun probe(path: String): Int = runBlocking {
    val driver = SqliteDriver(path)
    try { driver.createTable("CREATE TABLE IF NOT EXISTS t (id INTEGER PRIMARY KEY)"); 1 } finally { driver.deleteDatabase() }
}
