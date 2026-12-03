package com.latenighthack.ktstore

import kotlin.test.Test
import kotlin.test.assertEquals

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

    private fun roundTrip(entries: Map<String, String>) {
        val decoded = KeyValueFileFormat.decode(KeyValueFileFormat.encode(entries))
        assertEquals(entries, decoded)
        assertEquals(entries.keys.toList(), decoded.keys.toList())
    }

    @Test fun specialKeysRoundTrip() {
        for (key in listOf("a:b", "a b", "a\"b", "a\\b", "a\nb", "a\rb", "a\r\nb", "\\", "\"", "", "a\\\"", "\\n", "#a", "#", "\ta", "a\t", " a ")) {
            roundTrip(mapOf(key to "v"))
            roundTrip(mapOf(key to "v", "other" to "w"))
        }
    }

    @Test fun specialValuesRoundTrip() {
        val values = listOf(
            "a\nb", "a\rb", "a\r\nb", "\n", "C:\\new\\table", "\\n", "\\", " lead", "trail ", "  both  ", " ", "\t",
            "\ttab\t", "\"quoted\"", "\"", "\"unterminated", "\"a\" b", "a\"b", "", "x: y", "# not a comment",
        )
        for (value in values) {
            roundTrip(mapOf("k" to value))
            roundTrip(mapOf("k" to value, "plain" to "p"))
        }
    }

    @Test fun mixedMapKeepsLegacyFormForOtherEntries() {
        val entries = linkedMapOf("plain" to "abc", "a:b" to "colon", "multi" to "l1\nl2", "empty" to "")
        val encoded = KeyValueFileFormat.encode(entries)

        assertEquals(
            "# ktstore-kv 2\nplain: abc\n\"a:b\": colon\nmulti: \"l1\\nl2\"\nempty: \n",
            encoded,
        )
        roundTrip(entries)
    }

    @Test fun versionTwoGolden() {
        val entries = linkedMapOf(
            "plain" to "abc",
            "a\nb" to "x",
            "back\\slash" to "C:\\new",
            "say \"hi\"" to " padded ",
            "q" to "\"starts with quote",
            "cr" to "a\r\nb",
        )
        val golden = "# ktstore-kv 2\n" +
            "plain: abc\n" +
            "\"a\\nb\": x\n" +
            "\"back\\\\slash\": \"C:\\\\new\"\n" +
            "\"say \\\"hi\\\"\": \" padded \"\n" +
            "q: \"\\\"starts with quote\"\n" +
            "cr: \"a\\r\\nb\"\n"

        assertEquals(golden, KeyValueFileFormat.encode(entries))
        assertEquals(entries, KeyValueFileFormat.decode(golden))
    }

    @Test fun versionTwoDecoderToleratesCrlfMarkerAndUnknownEscapes() {
        assertEquals(
            mapOf("a" to "x\\qy", "b" to "\"open"),
            KeyValueFileFormat.decode("# ktstore-kv 2\r\na: \"x\\qy\"\r\nb: \"open\r\n"),
        )
    }

    @Test fun legacyFileWithBackslashesIsNotUnescaped() {
        assertEquals(
            mapOf("a\\b" to "C:\\new\\table", "a\\\\ b" to "v"),
            KeyValueFileFormat.decode("a\\b: C:\\new\\table\n\"a\\\\ b\": v\n"),
        )
    }

    @Test fun hashAndEdgeWhitespaceKeysUseVersionTwo() {
        assertEquals("# ktstore-kv 2\n\"#a\": v\n", KeyValueFileFormat.encode(mapOf("#a" to "v")))
        assertEquals(true, KeyValueFileFormat.encode(mapOf("\ta" to "v")).startsWith(KeyValueFileFormat.MARKER))
    }

    @Test fun markerOnlyAppearsWhenNeeded() {
        assertEquals(false, KeyValueFileFormat.encode(sample).startsWith("#"))
        assertEquals(true, KeyValueFileFormat.encode(mapOf("k" to "a\nb")).startsWith(KeyValueFileFormat.MARKER + "\n"))
        roundTrip(mapOf(KeyValueFileFormat.MARKER to "v"))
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
