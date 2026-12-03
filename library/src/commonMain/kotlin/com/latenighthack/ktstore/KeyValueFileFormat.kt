package com.latenighthack.ktstore

/**
 * The on-disk text format shared by the JVM (`<name>.yaml`) and desktop (`<name>.kv`) key-value delegates.
 * One `key: value` line per entry; keys containing ':', ' ' or '"' are written as `"key"` with `"` escaped as `\"`.
 */
internal object KeyValueFileFormat {
    /** Rejects entries the line-based format cannot represent. */
    fun requireEncodable(key: String, value: String) {
        require(key.none { it == '\n' || it == '\r' }) { "Key-value keys must not contain line breaks" }
        require(value.none { it == '\n' || it == '\r' }) { "Key-value values must not contain line breaks" }
    }

    fun encode(entries: Map<String, String>): String = buildString {
        entries.forEach { (key, value) ->
            requireEncodable(key, value)

            val escapedKey = if (key.contains(":") || key.contains(" ") || key.contains("\"")) {
                "\"${key.replace("\"", "\\\"")}\""
            } else {
                key
            }

            append("$escapedKey: $value\n")
        }
    }

    fun decode(text: String): MutableMap<String, String> {
        val result = mutableMapOf<String, String>()

        for (line in text.replace("\r\n", "\n").replace('\r', '\n').split('\n')) {
            val trimmedLine = line.trim()

            if (trimmedLine.isEmpty() || trimmedLine.startsWith("#")) continue

            val entry = (if (trimmedLine.startsWith("\"")) decodeQuoted(trimmedLine) else null)
                ?: decodeUnquoted(trimmedLine)
                ?: continue

            result[entry.first] = entry.second
        }

        return result
    }

    /** Quoted key honoring `\"` escapes, then ':' after the closing quote; null if the line is not well formed. */
    private fun decodeQuoted(line: String): Pair<String, String>? {
        val key = StringBuilder()
        var i = 1

        while (i < line.length) {
            val c = line[i]

            if (c == '\\' && i + 1 < line.length && line[i + 1] == '"') {
                key.append('"')
                i += 2
            } else if (c == '"') {
                break
            } else {
                key.append(c)
                i++
            }
        }

        if (i >= line.length) return null

        var j = i + 1
        while (j < line.length && line[j].isWhitespace()) j++

        if (j >= line.length || line[j] != ':') return null

        return Pair(key.toString(), line.substring(j + 1).trim())
    }

    /** The legacy rule: split at the first ':'; a fully quoted raw key is unquoted. */
    private fun decodeUnquoted(line: String): Pair<String, String>? {
        val colonIndex = line.indexOf(":")

        if (colonIndex == -1) return null

        val rawKey = line.substring(0, colonIndex).trim()
        val rawValue = line.substring(colonIndex + 1).trim()
        val key = if (rawKey.length >= 2 && rawKey.startsWith("\"") && rawKey.endsWith("\"")) {
            rawKey.substring(1, rawKey.length - 1).replace("\\\"", "\"")
        } else {
            rawKey
        }

        return Pair(key, rawValue)
    }
}
