package com.latenighthack.ktstore

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class KeyValueFileFormatTest {
    private val sample = linkedMapOf(
        "plain" to "abc123",
        "a:b" to "colon",
        "with space" to "space",
        "say \"hi\"" to "quote",
        "empty" to "",
        "mixed: \"x\" y" to "all three",
    )

    private val golden =
        "plain: abc123\n" +
            "\"a:b\": colon\n" +
            "\"with space\": space\n" +
            "\"say \\\"hi\\\"\": quote\n" +
            "empty: \n" +
            "\"mixed: \\\"x\\\" y\": all three\n"

    @Test fun encodesGoldenString() = assertEquals(golden, KeyValueFileFormat.encode(sample))

    @Test fun decodesGoldenStringToSample() {
        val decoded = KeyValueFileFormat.decode(golden)
        assertEquals(sample, decoded)
        assertEquals(sample.keys.toList(), decoded.keys.toList())
    }

    @Test fun colonKeyRoundTrips() {
        val entries = mapOf("a:b:c" to "v:with:colons", "x" to "y")
        assertEquals(entries, KeyValueFileFormat.decode(KeyValueFileFormat.encode(entries)))
    }

    @Test fun emptyMapEncodesToEmptyText() {
        assertEquals("", KeyValueFileFormat.encode(emptyMap()))
        assertEquals(emptyMap(), KeyValueFileFormat.decode(""))
    }

    @Test fun newlinesAreRejected() {
        for (bad in listOf("a\nb", "a\rb")) {
            assertFailsWith<IllegalArgumentException> { KeyValueFileFormat.encode(mapOf(bad to "v")) }
            assertFailsWith<IllegalArgumentException> { KeyValueFileFormat.encode(mapOf("k" to bad)) }
            assertFailsWith<IllegalArgumentException> { KeyValueFileFormat.requireEncodable(bad, "v") }
        }
    }

    @Test fun decodesLegacyContent() {
        val legacy = "# comment\n\n   spaced   :   padded value  \r\n  \n\"quoted key\": q\nnocolon\n   # indented comment\nk:v:w\n"
        assertEquals(
            mapOf("spaced" to "padded value", "quoted key" to "q", "k" to "v:w"),
            KeyValueFileFormat.decode(legacy),
        )
    }

    @Test fun laterDuplicatesWin() = assertEquals(mapOf("a" to "2"), KeyValueFileFormat.decode("a: 1\na: 2\n"))

    @Test fun malformedQuotedKeyFallsBackToLegacySplit() {
        assertEquals(mapOf("\"abc" to "v"), KeyValueFileFormat.decode("\"abc: v\n").mapKeys { it.key })
    }
}
