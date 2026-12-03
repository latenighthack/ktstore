package com.latenighthack.ktstore

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.allocArray
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.toKString
import platform.windows.GetTempPathW
import platform.windows.WCHARVar
import kotlin.random.Random

@OptIn(ExperimentalForeignApi::class)
actual fun testTempDirectory(): String = memScoped {
    val buffer = allocArray<WCHARVar>(520)
    GetTempPathW(520u, buffer)

    buffer.toKString().trimEnd('\\') + "\\ktstore-kv-${Random.nextLong().toULong().toString(16)}"
}
