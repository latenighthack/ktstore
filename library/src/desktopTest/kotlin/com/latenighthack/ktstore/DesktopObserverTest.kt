package com.latenighthack.ktstore

import kotlin.test.AfterTest

/** Runs the observer conformance suite against SqliteDriver (the desktop analogue of AppleObserverTest). */
class DesktopObserverTest : ObserverConformance() {
    private val directory = TestDirectory()

    @AfterTest fun cleanUp() = directory.cleanup()

    override fun backend(config: DatabaseConfiguration): LifecycleStoreDelegate =
        SqlStoreDelegate(SqliteDriver(directory.database(config.identity)), "BLOB", config)
}
