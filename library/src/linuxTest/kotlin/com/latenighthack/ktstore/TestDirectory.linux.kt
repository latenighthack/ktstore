package com.latenighthack.ktstore

import platform.posix.rmdir

actual fun removeEmptyTestDirectory(path: String) { rmdir(path) }
