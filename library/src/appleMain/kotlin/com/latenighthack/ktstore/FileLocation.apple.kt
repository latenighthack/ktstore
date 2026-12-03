package com.latenighthack.ktstore

import platform.Foundation.NSDocumentDirectory
import platform.Foundation.NSSearchPathForDirectoriesInDomains
import platform.Foundation.NSUserDomainMask

internal actual val usesWindowsPathRules: Boolean = false

/** Absolute paths are app-owned. Relative paths retain the legacy Documents convention. */
internal actual fun resolveLocation(location: String): String =
    if (isAbsoluteLocation(location, windows = false)) location
    else "${NSSearchPathForDirectoriesInDomains(NSDocumentDirectory, NSUserDomainMask, true).first() as String}/$location"

internal actual fun removeFileIfExists(path: String) = posixRemoveIfExists(path)
