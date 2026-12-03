package com.latenighthack.ktstore

internal actual val usesWindowsPathRules: Boolean = false

internal actual fun removeFileIfExists(path: String) = posixRemoveIfExists(path)
