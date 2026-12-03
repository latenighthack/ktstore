package com.latenighthack.ktstore

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.allocArray
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.toKString
import kotlinx.cinterop.wcstr
import platform.posix.FILE
import platform.posix._wfopen
import platform.posix._waccess
import platform.posix.fclose
import platform.windows.GetTempPathW
import platform.windows.CreateDirectoryW
import platform.windows.RemoveDirectoryW
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalForeignApi::class)
class MingwLocationTest {
    @Test fun windowsAbsoluteLocationsPassThrough() {
        for (p in listOf("C:\\x\\y.db", "C:/x/y.db", "\\\\server\\share\\y.db")) assertEquals(p, resolveLocation(p))
    }

    @Test fun removeFileIfExistsHandlesNonAsciiDirectories() = memScoped {
        val buffer = allocArray<platform.windows.WCHARVar>(520)
        GetTempPathW(520u, buffer)
        val dir = buffer.toKString() + "ktstore-ünïcødé-テスト"
        val file = "$dir\\test.db"
        CreateDirectoryW(dir, null)
        try {
            val handle = _wfopen(file.wcstr, "wb".wcstr)
            assertTrue(handle != null, "could not create $file")
            fclose(handle)
            assertEquals(0, _waccess(file.wcstr, 0))
            removeFileIfExists(file)
            assertTrue(_waccess(file.wcstr, 0) != 0)
            removeFileIfExists(file) // already gone: success
        } finally {
            RemoveDirectoryW(dir)
        }
    }
}

class MingwKeyValueStoreTest {
    @Test fun nonAsciiDirectoryRoundTrips() = kotlinx.coroutines.test.runTest {
        val store = testTempDirectory() + "\\ktstore-ünïcødé-テスト\\store"
        val delegate = PersistentKeyValueStoreDelegate(store)

        delegate.saveItem("ключ:значение", "テスト ünï")

        assertEquals("テスト ünï", PersistentKeyValueStoreDelegate(store).getItem("ключ:значение"))
    }
}
