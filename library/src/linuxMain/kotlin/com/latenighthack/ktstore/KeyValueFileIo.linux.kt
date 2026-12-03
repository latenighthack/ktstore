package com.latenighthack.ktstore

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.convert
import kotlinx.cinterop.usePinned
import platform.posix.EEXIST
import platform.posix.EINTR
import platform.posix.ENOENT
import platform.posix.O_CREAT
import platform.posix.O_RDONLY
import platform.posix.O_TRUNC
import platform.posix.O_WRONLY
import platform.posix.close
import platform.posix.errno
import platform.posix.fsync
import platform.posix.mkdir
import platform.posix.open
import platform.posix.read
import platform.posix.rename
import platform.posix.write

private fun failure(action: String, path: String): IllegalStateException =
    IllegalStateException("Key-value store could not $action $path (errno $errno)")

@OptIn(ExperimentalForeignApi::class)
internal actual fun readFileBytes(path: String): ByteArray? {
    var fd: Int
    do { fd = open(path, O_RDONLY) } while (fd < 0 && errno == EINTR)
    if (fd < 0) {
        if (errno == ENOENT) return null
        throw failure("open", path)
    }

    try {
        var result = ByteArray(0)
        val chunk = ByteArray(64 * 1024)

        while (true) {
            val count = chunk.usePinned { read(fd, it.addressOf(0), chunk.size.convert()).toInt() }

            if (count < 0) {
                if (errno == EINTR) continue
                throw failure("read", path)
            }
            if (count == 0) return result

            result += chunk.copyOf(count)
        }
    } finally {
        close(fd)
    }
}

@OptIn(ExperimentalForeignApi::class)
internal actual fun writeFileSynced(path: String, bytes: ByteArray) {
    val fd = open(path, O_WRONLY or O_CREAT or O_TRUNC, 420 /* 0644 */)
    if (fd < 0) throw failure("create", path)

    try {
        var offset = 0

        while (offset < bytes.size) {
            val written = bytes.usePinned { write(fd, it.addressOf(offset), (bytes.size - offset).convert()).toInt() }

            if (written < 0) {
                if (errno == EINTR) continue
                throw failure("write", path)
            }

            offset += written
        }

        if (fsync(fd) != 0) throw failure("sync", path)
    } finally {
        close(fd)
    }
}

internal actual fun replaceFile(from: String, to: String) {
    if (rename(from, to) != 0) throw failure("rename $from to", to)
}

internal actual fun makeDirectory(path: String): Int {
    if (mkdir(path, 493u /* 0755 */) == 0) return MAKE_DIRECTORY_OK

    return when (errno) {
        EEXIST -> MAKE_DIRECTORY_OK
        ENOENT -> MAKE_DIRECTORY_PARENT_MISSING
        else -> throw failure("create directory", path)
    }
}

internal actual fun syncDirectory(path: String) {
    val fd = open(path, O_RDONLY)
    if (fd < 0) return // best effort

    try {
        fsync(fd)
    } finally {
        close(fd)
    }
}
