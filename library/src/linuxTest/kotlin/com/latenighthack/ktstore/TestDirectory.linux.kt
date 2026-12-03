package com.latenighthack.ktstore

import platform.posix.F_OK
import platform.posix.access
import platform.posix.rmdir

actual fun removeEmptyTestDirectory(path: String) { rmdir(path) }

actual fun fileExists(path: String): Boolean = access(path, F_OK) == 0
