package com.latenighthack.ktstore

/**
 * The on-disk text format shared by the JVM (`<name>.yaml`) and desktop (`<name>.kv`) key-value delegates.
 *
 * Legacy encoding (what 0.2.8 wrote): one `key: value` line per entry; keys containing ':', ' ' or '"' are written
 * as `"key"` with `"` escaped as `\"`; values are raw. It cannot represent line breaks or edge whitespace.
 *
 * Version 2 encoding: if any entry has a line break or backslash in its key or value, an unquoted-in-legacy key starting with `#` or with edge whitespace, or edge whitespace in its
 * value, the file starts with [MARKER] and uses backslash escapes (`\\`, `\"`, `\n`, `\r`) in quoted keys and
 * quoted values. Maps without such entries are written in the legacy encoding, byte for byte.
 */
internal object KeyValueFileFormat {
    const val MARKER = "# ktstore-kv 2"

    private fun needsEscapes(key: String, value: String): Boolean =
        key.any { it == '\n' || it == '\r' || it == '\\' } || isUnquotedLegacyKeyLost(key) ||
            value.any { it == '\n' || it == '\r' || it == '\\' } ||
            value != value.trim()

    /** Keys the legacy encoder writes raw but its reader drops (comment) or trims; quoted legacy keys survive. */
    private fun isUnquotedLegacyKeyLost(key: String): Boolean =
        key.none { it == ':' || it == ' ' || it == '"' } && (key.startsWith("#") || key != key.trim())

    fun encode(entries: Map<String, String>): String = buildString {
        val v2 = entries.any { (key, value) -> needsEscapes(key, value) }

        if (v2) append(MARKER).append('\n')

        entries.forEach { (key, value) ->
            append(encodeKey(key, v2)).append(": ").append(if (v2) encodeValueV2(value) else value).append('\n')
        }
    }

    private fun encodeKey(key: String, v2: Boolean): String {
        val quote = key.any { it == ':' || it == ' ' || it == '"' } || (v2 && (key.any { it == '\\' || it == '\n' || it == '\r' } || key.startsWith("#") || key != key.trim()))

        return if (!quote) key else if (v2) quoteV2(key) else "\"${key.replace("\"", "\\\"")}\""
    }

    private fun encodeValueV2(value: String): String =
        if (value.startsWith("\"") || needsEscapes("k", value)) quoteV2(value) else value

    private fun quoteV2(text: String): String = buildString {
        append('"')
        for (c in text) {
            when (c) {
                '\\' -> append("\\\\")
                '"' -> append("\\\"")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                else -> append(c)
            }
        }
        append('"')
    }

    fun decode(text: String): MutableMap<String, String> {
        val result = mutableMapOf<String, String>()
        val v2 = text.substringBefore('\n').removeSuffix("\r") == MARKER
        val lines = if (v2) text.split('\n') else text.replace("\r\n", "\n").replace('\r', '\n').split('\n')

        for (line in lines) {
            val trimmedLine = line.trim()

            if (trimmedLine.isEmpty() || trimmedLine.startsWith("#")) continue

            val entry = (if (trimmedLine.startsWith("\"")) decodeQuoted(trimmedLine, v2) else null)
                ?: decodeUnquoted(trimmedLine, v2)
                ?: continue

            result[entry.first] = entry.second
        }

        return result
    }

    /**
     * Quoted key (legacy: only `\"` is an escape; v2: also `\\`, `\n`, `\r`), then ':' after the closing quote.
     * Null if the line is not well formed. In v2 the value may itself be a quoted string.
     */
    private fun decodeQuoted(line: String, v2: Boolean): Pair<String, String>? {
        val (key, end) = scanQuoted(line, 0, v2) ?: return null

        var j = end
        while (j < line.length && line[j].isWhitespace()) j++

        if (j >= line.length || line[j] != ':') return null

        val value = line.substring(j + 1).trim()

        return Pair(key, if (v2) decodeValueV2(value) else value)
    }

    /** Parses a quoted string starting at [start]; returns the text and the index after the closing quote. */
    private fun scanQuoted(line: String, start: Int, v2: Boolean): Pair<String, Int>? {
        val out = StringBuilder()
        var i = start + 1

        while (i < line.length) {
            val c = line[i]
            val next = if (i + 1 < line.length) line[i + 1] else null

            if (c == '\\' && next == '"') {
                out.append('"')
                i += 2
            } else if (v2 && c == '\\' && (next == '\\' || next == 'n' || next == 'r')) {
                out.append(when (next) { 'n' -> '\n'; 'r' -> '\r'; else -> '\\' })
                i += 2
            } else if (c == '"') {
                return Pair(out.toString(), i + 1)
            } else {
                out.append(c)
                i++
            }
        }

        return null
    }

    /** A value that starts with `"` and is one well-formed quoted string is unescaped; anything else stays raw. */
    private fun decodeValueV2(value: String): String {
        if (!value.startsWith("\"")) return value

        val (text, end) = scanQuoted(value, 0, true) ?: return value

        return if (end == value.length) text else value
    }

    /** Splits at the first ':'; a fully quoted raw key is unquoted. Shared by legacy files and as the v2 fallback. */
    private fun decodeUnquoted(line: String, v2: Boolean): Pair<String, String>? {
        val colonIndex = line.indexOf(":")

        if (colonIndex == -1) return null

        val rawKey = line.substring(0, colonIndex).trim()
        val rawValue = line.substring(colonIndex + 1).trim()
        val key = if (rawKey.length >= 2 && rawKey.startsWith("\"") && rawKey.endsWith("\"")) {
            rawKey.substring(1, rawKey.length - 1).replace("\\\"", "\"")
        } else {
            rawKey
        }

        return Pair(key, if (v2) decodeValueV2(rawValue) else rawValue)
    }
}
