package com.latenighthack.ktstore

/** Result of [makeDirectory]. */
internal const val MAKE_DIRECTORY_OK = 0 // created, or already a directory
internal const val MAKE_DIRECTORY_PARENT_MISSING = 1

/** Reads a whole file, or null if it does not exist. Throws [IllegalStateException] on other failures. */
internal expect fun readFileBytes(path: String): ByteArray?

/** Creates or truncates [path], writes [bytes], then flushes them to stable storage (fsync / FlushFileBuffers). */
internal expect fun writeFileSynced(path: String, bytes: ByteArray)

/** Atomically replaces [to] with [from] (rename / MoveFileExW with REPLACE_EXISTING | WRITE_THROUGH). */
internal expect fun replaceFile(from: String, to: String)

/** Creates one directory level. */
internal expect fun makeDirectory(path: String): Int

/** Makes the rename itself durable where the platform needs it (fsync of the parent directory on Linux). */
internal expect fun syncDirectory(path: String)

private fun isSeparator(c: Char) = c == '\\' || c == '/'

/** The containing directory of [path], or null when [path] is a root (or has no parent). */
internal fun parentDirectory(path: String, windows: Boolean = usesWindowsPathRules): String? {
    val trimmed = path.trimEnd { isSeparator(it) }
    val index = trimmed.indexOfLast { if (windows) isSeparator(it) else it == '/' }

    if (index < 0) return null
    if (!windows) return if (index == 0) (if (trimmed.isEmpty()) null else "/") else trimmed.substring(0, index)

    // Windows: "C:\" is a root; UNC parents shorter than \\server\share are not absolute.
    if (index == 2 && trimmed[1] == ':') return if (trimmed.length == 3) null else trimmed.substring(0, 3)

    val parent = trimmed.substring(0, index)

    return if (isAbsoluteLocation(parent, true)) parent else null
}

internal fun createDirectories(path: String) {
    when (makeDirectory(path)) {
        MAKE_DIRECTORY_OK -> return
        else -> {
            val parent = parentDirectory(path) ?: throw IllegalStateException("Cannot create directory $path")

            createDirectories(parent)

            if (makeDirectory(path) != MAKE_DIRECTORY_OK) throw IllegalStateException("Cannot create directory $path")
        }
    }
}
