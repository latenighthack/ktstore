package com.latenighthack.ktstore

/** Removes an empty directory; a non-empty or missing directory is ignored (best-effort test cleanup). */
expect fun removeEmptyTestDirectory(path: String)

/** A unique, created directory per test instance. [cleanup] removes every database file handed out and the directory. */
class TestDirectory(name: String = "") {
    private val separator = if (usesWindowsPathRules) "\\" else "/"
    val path: String = testTempDirectory() + name
    private val files = mutableListOf<String>()

    init { createDirectories(path) }

    fun file(name: String): String = (path + separator + name).also { files += it }

    fun database(name: String): String = file("$name.db").also { base -> files += listOf("-wal", "-shm", "-journal").map { base + it } }

    fun cleanup() {
        files.forEach { removeFileIfExists(it) }
        removeEmptyTestDirectory(path)
    }
}

/** Existence check that never opens the file (opening a database SQLite holds open can violate sharing rules on Windows). */
expect fun fileExists(path: String): Boolean
