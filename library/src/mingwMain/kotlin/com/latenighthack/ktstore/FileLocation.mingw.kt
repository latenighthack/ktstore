package com.latenighthack.ktstore

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.wcstr
import platform.posix.ENOENT
import platform.posix._wremove
import platform.posix.errno

internal actual val usesWindowsPathRules: Boolean = true

/** UTF-16 path so non-ASCII directories work; SQLite itself takes UTF-8 on every platform. */
@OptIn(ExperimentalForeignApi::class)
internal actual fun removeFileIfExists(path: String) {
    memScoped {
        if (_wremove(path.wcstr.ptr) != 0 && errno != ENOENT) throw StoreFailure.Unavailable()
    }
}
