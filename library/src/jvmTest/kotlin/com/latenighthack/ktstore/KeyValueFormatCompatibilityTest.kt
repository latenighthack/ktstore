package com.latenighthack.ktstore

import kotlinx.coroutines.runBlocking
import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class KeyValueFormatCompatibilityTest {
    /** The writer exactly as it was before the shared codec existed. */
    private fun legacyWrite(values: Map<String, String>): String = buildString {
        values.forEach { (key, value) ->
            val escapedKey = if (key.contains(":") || key.contains(" ") || key.contains("\"")) {
                val mappedKey = key.replace("\"", "\\\"")

                "\"$mappedKey\""
            } else {
                key
            }

            append("$escapedKey: $value\n")
        }
    }

    private val entries = linkedMapOf(
        "plain" to "abc123",
        "a:b" to "colon",
        "with space" to "space",
        "say \"hi\"" to "quote",
        "empty" to "",
        "mixed: \"x\" y" to "all three",
        "ünï" to "çødé テスト",
    )

    private val golden =
        "plain: abc123\n\"a:b\": colon\n\"with space\": space\n\"say \\\"hi\\\"\": quote\nempty: \n" +
            "\"mixed: \\\"x\\\" y\": all three\nünï: çødé テスト\n"

    private fun tempStore(): String =
        File(Files.createTempDirectory("ktstore-kv").toFile(), "store").path

    @Test fun jvmFileBytesMatchCodecGoldenAndLegacyWriter() = runBlocking {
        val store = tempStore()
        val delegate = PersistentKeyValueStoreDelegate(store)

        entries.forEach { (k, v) -> delegate.saveItem(k, v) }

        val bytes = File("$store.yaml").readBytes()

        assertContentEquals(KeyValueFileFormat.encode(entries).encodeToByteArray(), bytes)
        assertContentEquals(legacyWrite(entries).encodeToByteArray(), bytes)
        assertEquals(golden, bytes.decodeToString())
    }

    @Test fun jvmDelegateRoundTripsColonKeysAcrossInstances() = runBlocking {
        val store = tempStore()

        PersistentKeyValueStoreDelegate(store).also { d -> entries.forEach { (k, v) -> d.saveItem(k, v) } }

        val reloaded = PersistentKeyValueStoreDelegate(store)

        entries.forEach { (k, v) -> assertEquals(v, reloaded.getItem(k), k) }
    }

    @Test fun jvmDelegateRejectsLineBreaksWithoutChangingState() = runBlocking {
        val delegate = PersistentKeyValueStoreDelegate(tempStore())

        delegate.saveItem("ok", "1")

        assertFailsWith<IllegalArgumentException> { delegate.saveItem("bad\nkey", "v") }
        assertFailsWith<IllegalArgumentException> { delegate.saveItem("k", "v\r") }
        assertEquals(null, delegate.getItem("bad\nkey"))
        assertEquals("1", delegate.getItem("ok"))
    }
}
