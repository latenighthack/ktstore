package com.latenighthack.ktstore

import kotlinx.cinterop.ExperimentalForeignApi
import platform.windows.RemoveDirectoryW

@OptIn(ExperimentalForeignApi::class)
actual fun removeEmptyTestDirectory(path: String) { RemoveDirectoryW(path) }
