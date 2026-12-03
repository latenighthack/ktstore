package com.latenighthack.ktstore

import kotlinx.coroutines.runBlocking
import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals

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

    /** The 0.2.8 reader (readLines-based), copied as a reference. */
    private fun legacyRead(file: File): Map<String, String> = mutableMapOf(
        *file.readLines().mapNotNull { line ->
            val trimmedLine = line.trim()

            if (trimmedLine.isNotEmpty() && !trimmedLine.startsWith("#")) {
                val colonIndex = trimmedLine.indexOf(":")

                if (colonIndex != -1) {
                    val rawKey = trimmedLine.substring(0, colonIndex).trim()
                    val rawValue = trimmedLine.substring(colonIndex + 1).trim()
                    val key = if (rawKey.startsWith("\"") && rawKey.endsWith("\"")) {
                        rawKey.substring(1, rawKey.length - 1).replace("\\\"", "\"")
                    } else {
                        rawKey
                    }

                    Pair(key, rawValue)
                } else {
                    null
                }
            } else {
                null
            }
        }.toTypedArray()
    )

    @Test fun oldCodeBytesMatchForEdgeSpaceFreeKeys() {
        val sample = linkedMapOf(
            "k:" to "v", ":k" to "v", " k" to "v", "k " to "v", "# a" to "v", " #a" to "v", "a#b" to "v", "\"k" to "v", "k\"" to "v", "a b:c\"d" to "x y",
            "plain" to "inner  spaces ok", "u" to "value: with \"quotes\" and # hash",
        )

        assertEquals(legacyWrite(sample), KeyValueFileFormat.encode(sample))
    }

    @Test fun filesWrittenByOldCodeReadBackUnchanged() = runBlocking {
        // Keys containing ':' are excluded: the 0.2.8 reader misread them, and that is the intended fix.
        val maps = listOf(
            linkedMapOf("plain" to "abc123", "with space" to "space", "say \"hi\"" to "quote", "empty" to "", "ünï" to "çødé テスト"),
            linkedMapOf("path" to "C:\\new\\table", "a\\b" to "x", "tab\\t" to "y"),
            linkedMapOf("a\\b" to "back\\\\slash", "\\" to "\\", "\"a\\\\ b\"" to "v"),
            linkedMapOf("a b\\c" to "v", "say \"hi\\\"" to "w", "k" to "\\n \\r \\\\"),
            linkedMapOf("# not comment" to "v", "# a" to "v", " k" to "v", "k " to "v", " #a" to "v", "p" to "\"quoted\""),
        )

        for (map in maps) {
            val store = tempStore()
            val file = File("$store.yaml")

            file.writeText(legacyWrite(map))

            val expected = legacyRead(file)
            val reloaded = PersistentKeyValueStoreDelegate(store)

            expected.forEach { (k, v) -> assertEquals(v, reloaded.getItem(k), "key $k") }
            assertEquals(expected, KeyValueFileFormat.decode(file.readText()))
        }
    }

    @Test fun jvmDelegateRoundTripsEscapedKeysAndValuesAcrossInstances() = runBlocking {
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
        val store = tempStore()

        PersistentKeyValueStoreDelegate(store).also { d -> special.forEach { (k, v) -> d.saveItem(k, v) } }

        val reloaded = PersistentKeyValueStoreDelegate(store)

        special.forEach { (k, v) -> assertEquals(v, reloaded.getItem(k), k) }
        assertEquals(KeyValueFileFormat.MARKER, File("$store.yaml").readLines().first())

        reloaded.deleteItem("line\nbreak")
        assertEquals(null, PersistentKeyValueStoreDelegate(store).getItem("line\nbreak"))
        assertEquals("a\rb", PersistentKeyValueStoreDelegate(store).getItem("cr\rkey"))
    }
}
