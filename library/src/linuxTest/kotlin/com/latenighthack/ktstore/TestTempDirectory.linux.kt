package com.latenighthack.ktstore

import kotlinx.cinterop.ExperimentalForeignApi
import platform.posix.getenv
import platform.posix.getpid
import kotlinx.cinterop.toKString
import kotlin.random.Random

@OptIn(ExperimentalForeignApi::class)
actual fun testTempDirectory(): String {
    val base = getenv("TMPDIR")?.toKString()?.takeIf { it.startsWith("/") } ?: "/tmp"

    return base.trimEnd('/') + "/ktstore-kv-${getpid()}-${Random.nextLong().toULong().toString(16)}"
}
