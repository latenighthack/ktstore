package com.latenighthack.ktstore

/** Desktop has no app container: callers must supply an absolute location. */
internal actual fun resolveLocation(location: String): String = requireAbsoluteLocation(location)
