package com.latenighthack.ktstore

import kotlin.test.AfterTest

/** Runs the persistent conformance suite against SqliteDriver in a unique directory per test (the desktop analogue of AppleConformanceTest). */
class DesktopConformanceTest : PersistentConformance() {
    private val directory = TestDirectory()

    @AfterTest fun cleanUp() = directory.cleanup()

    override fun backend(config: DatabaseConfiguration): LifecycleStoreDelegate =
        SqlStoreDelegate(SqliteDriver(directory.database(config.identity)), "BLOB", config)
}
