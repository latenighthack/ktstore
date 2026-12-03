package com.latenighthack.ktstore

import kotlinx.cinterop.ExperimentalForeignApi
import platform.posix.ENOENT
import platform.posix.errno
import platform.posix.remove

/** True where paths follow Windows rules (drive letters, UNC, backslashes). */
internal expect val usesWindowsPathRules: Boolean

/** Maps a driver location to the file name handed to SQLite. Relative locations are platform-specific. */
internal expect fun resolveLocation(location: String): String

/** Removes one file; a missing file counts as success. Throws [StoreFailure.Unavailable] otherwise. */
internal expect fun removeFileIfExists(path: String)

private fun isAsciiLetter(c: Char) = c in 'a'..'z' || c in 'A'..'Z'
private fun isSeparator(c: Char) = c == '\\' || c == '/'

/**
 * Pure path classifier. POSIX: starts with `/`. Windows: `X:\` or `X:/`, or a UNC path
 * (`\\server\share`, `//server/share`, including `\\?\` long-path prefixes). `/a` and `C:a` are not absolute on Windows.
 */
internal fun isAbsoluteLocation(path: String, windows: Boolean): Boolean {
    if (!windows) return path.startsWith("/")
    if (path.length >= 3 && isAsciiLetter(path[0]) && path[1] == ':' && isSeparator(path[2])) return true
    if (path.length >= 2 && isSeparator(path[0]) && isSeparator(path[1])) {
        val serverEnd = (2 until path.length).firstOrNull { isSeparator(path[it]) } ?: return false
        return serverEnd > 2 && serverEnd + 1 < path.length && !isSeparator(path[serverEnd + 1])
    }
    return false
}

internal fun requireAbsoluteLocation(location: String): String {
    require(isAbsoluteLocation(location, usesWindowsPathRules)) { "ktstore requires an absolute location on this platform: $location" }
    return location
}

@OptIn(ExperimentalForeignApi::class)
internal fun posixRemoveIfExists(path: String) {
    if (remove(path) != 0 && errno != ENOENT) throw StoreFailure.Unavailable()
}
