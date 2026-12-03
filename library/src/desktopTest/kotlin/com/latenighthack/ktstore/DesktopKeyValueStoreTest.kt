package com.latenighthack.ktstore

import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DesktopKeyValueStoreTest {
    private val sep = if (usesWindowsPathRules) "\\" else "/"

    private fun newStore(): String = testTempDirectory() + sep + "data" + sep + "store"

    @Test fun writeReadDeleteAndDeleteAll() = runTest {
        val delegate = PersistentKeyValueStoreDelegate(newStore())

        assertNull(delegate.getItem("a"))

        delegate.saveItem("a", "1")
        delegate.saveItem("b:c", "2")
        assertEquals("1", delegate.getItem("a"))
        assertEquals("2", delegate.getItem("b:c"))

        delegate.saveItem("a", "3")
        assertEquals("3", delegate.getItem("a"))

        delegate.deleteItem("a")
        assertNull(delegate.getItem("a"))
        assertEquals("2", delegate.getItem("b:c"))

        delegate.deleteAll()
        assertNull(delegate.getItem("b:c"))
    }

    @Test fun persistsAcrossInstances() = runTest {
        val store = newStore()

        PersistentKeyValueStoreDelegate(store).apply {
            saveItem("plain", "v")
            saveItem("with space", "w")
            saveItem("a:b", "x")
        }

        val reloaded = PersistentKeyValueStoreDelegate(store)

        assertEquals("v", reloaded.getItem("plain"))
        assertEquals("w", reloaded.getItem("with space"))
        assertEquals("x", reloaded.getItem("a:b"))

        reloaded.deleteAll()
        assertNull(PersistentKeyValueStoreDelegate(store).getItem("plain"))
    }

    @Test fun fileIsStoreNameDotKvWithGoldenBytes() = runTest {
        val store = newStore()
        val delegate = PersistentKeyValueStoreDelegate(store)

        delegate.saveItem("plain", "abc")
        delegate.saveItem("a:b", "colon")
        delegate.saveItem("empty", "")

        val bytes = assertNotNull(readFileBytes("$store.kv"))

        assertContentEquals("plain: abc\n\"a:b\": colon\nempty: \n".encodeToByteArray(), bytes)
        assertNull(readFileBytes("$store.kv.tmp"))
    }

    @Test fun relativeStoreNameIsRejected() {
        val error = assertFailsWith<IllegalArgumentException> { PersistentKeyValueStoreDelegate("relative/store") }
        assertTrue(error.message!!.contains("relative/store"))
    }

    @Test fun parentDirectoryIsCreated() = runTest {
        val store = testTempDirectory() + sep + "a" + sep + "b" + sep + "c" + sep + "store"

        PersistentKeyValueStoreDelegate(store).saveItem("k", "v")

        assertEquals("k: v\n", assertNotNull(readFileBytes("$store.kv")).decodeToString())
    }

    @Test fun failureBetweenWriteAndReplaceKeepsOldContents() = runTest {
        val store = newStore()
        val delegate = PersistentKeyValueStoreDelegate(store)

        delegate.saveItem("a", "old")

        delegate.beforeReplaceForTest = { throw IllegalStateException("simulated crash") }
        assertFailsWith<IllegalStateException> { delegate.saveItem("a", "new") }
        delegate.beforeReplaceForTest = null

        assertEquals("a: old\n", assertNotNull(readFileBytes("$store.kv")).decodeToString())
        assertNotNull(readFileBytes("$store.kv.tmp"), "temp file should be left behind by the simulated crash")
        assertEquals("old", delegate.getItem("a"), "in-memory state must not run ahead of the file")

        val fresh = PersistentKeyValueStoreDelegate(store)

        assertEquals("old", fresh.getItem("a"))
        assertNull(readFileBytes("$store.kv.tmp"), "leftover temp file is deleted on load")
    }

    @Test fun leftoverTempFileIsRemovedOnLoadEvenWithoutMainFile() = runTest {
        val store = newStore()

        createDirectories(parentDirectory(store)!!)
        writeFileSynced("$store.kv.tmp", "partial: garbage\n".encodeToByteArray())

        assertNull(PersistentKeyValueStoreDelegate(store).getItem("partial"))
        assertNull(readFileBytes("$store.kv.tmp"))
    }

    @Test fun escapedKeysAndValuesRoundTripAcrossInstances() = runTest {
        val store = newStore()
        val special = linkedMapOf(
            "line\nbreak" to "a\nb",
            "cr\rkey" to "a\rb",
            "crlf\r\nkey" to "a\r\nb",
            "back\\slash" to "C:\\new\\table",
            "edge" to "  padded\t",
            " k" to " v ",
            "a:b" to "colon: value",
            "plain" to "p",
            "q" to "\"quoted\"",
            "#hash" to "h",
            "\ttab" to "t",
            "tab\t" to "u",
        )

        PersistentKeyValueStoreDelegate(store).apply { special.forEach { (k, v) -> saveItem(k, v) } }

        val reloaded = PersistentKeyValueStoreDelegate(store)

        special.forEach { (k, v) -> assertEquals(v, reloaded.getItem(k), k) }
    }

    @Test fun escapedFileBytesMatchVersionTwoGolden() = runTest {
        val store = newStore()
        val delegate = PersistentKeyValueStoreDelegate(store)

        delegate.saveItem("plain", "abc")
        delegate.saveItem("a\nb", "x")
        delegate.saveItem("path", "C:\\new")
        delegate.saveItem("pad", " v ")

        assertContentEquals(
            "# ktstore-kv 2\nplain: abc\n\"a\\nb\": x\npath: \"C:\\\\new\"\npad: \" v \"\n".encodeToByteArray(),
            assertNotNull(readFileBytes("$store.kv")),
        )
    }

    @Test fun parentDirectoryClassification() {
        assertEquals("/a/b", parentDirectory("/a/b/c", false))
        assertEquals("/", parentDirectory("/a", false))
        assertNull(parentDirectory("/", false))
        assertEquals("C:\\a", parentDirectory("C:\\a\\b", true))
        assertEquals("C:\\", parentDirectory("C:\\a", true))
        assertNull(parentDirectory("C:\\", true))
        assertEquals("\\\\srv\\share", parentDirectory("\\\\srv\\share\\d", true))
        assertNull(parentDirectory("\\\\srv\\share", true))
    }
}
