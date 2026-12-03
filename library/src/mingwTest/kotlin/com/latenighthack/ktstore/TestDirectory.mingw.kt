package com.latenighthack.ktstore

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.wcstr
import platform.posix._waccess
import platform.windows.RemoveDirectoryW

@OptIn(ExperimentalForeignApi::class)
actual fun removeEmptyTestDirectory(path: String) { RemoveDirectoryW(path) }

@OptIn(ExperimentalForeignApi::class)
actual fun fileExists(path: String): Boolean = memScoped { _waccess(path.wcstr.ptr, 0) == 0 }
