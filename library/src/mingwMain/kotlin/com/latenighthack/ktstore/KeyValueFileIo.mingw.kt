package com.latenighthack.ktstore

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.convert
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.usePinned
import kotlinx.cinterop.value
import platform.windows.CloseHandle
import platform.windows.CreateDirectoryW
import platform.windows.CreateFileW
import platform.windows.CREATE_ALWAYS
import platform.windows.DWORDVar
import platform.windows.ERROR_ALREADY_EXISTS
import platform.windows.ERROR_FILE_NOT_FOUND
import platform.windows.ERROR_PATH_NOT_FOUND
import platform.windows.FILE_ATTRIBUTE_NORMAL
import platform.windows.FILE_SHARE_READ
import platform.windows.FlushFileBuffers
import platform.windows.GENERIC_READ
import platform.windows.GENERIC_WRITE
import platform.windows.GetLastError
import platform.windows.INVALID_HANDLE_VALUE
import platform.windows.MOVEFILE_REPLACE_EXISTING
import platform.windows.MOVEFILE_WRITE_THROUGH
import platform.windows.MoveFileExW
import platform.windows.OPEN_EXISTING
import platform.windows.ReadFile
import platform.windows.WriteFile

private fun failure(action: String, path: String): IllegalStateException =
    IllegalStateException("Key-value store could not $action $path (Win32 error ${GetLastError()})")

@OptIn(ExperimentalForeignApi::class)
internal actual fun readFileBytes(path: String): ByteArray? {
    val handle = CreateFileW(path, GENERIC_READ, FILE_SHARE_READ.toUInt(), null, OPEN_EXISTING.toUInt(), FILE_ATTRIBUTE_NORMAL.toUInt(), null)

    if (handle == INVALID_HANDLE_VALUE) {
        val error = GetLastError()
        if (error == ERROR_FILE_NOT_FOUND.toUInt() || error == ERROR_PATH_NOT_FOUND.toUInt()) return null
        throw failure("open", path)
    }

    try {
        var result = ByteArray(0)
        val chunk = ByteArray(64 * 1024)

        while (true) {
            val count = memScoped {
                val read = alloc<DWORDVar>()
                val ok = chunk.usePinned { ReadFile(handle, it.addressOf(0), chunk.size.convert(), read.ptr, null) }

                if (ok == 0) throw failure("read", path)

                read.value.toInt()
            }

            if (count == 0) return result

            result += chunk.copyOf(count)
        }
    } finally {
        CloseHandle(handle)
    }
}

@OptIn(ExperimentalForeignApi::class)
internal actual fun writeFileSynced(path: String, bytes: ByteArray) {
    val handle = CreateFileW(path, GENERIC_WRITE.toUInt(), 0u, null, CREATE_ALWAYS.toUInt(), FILE_ATTRIBUTE_NORMAL.toUInt(), null)

    if (handle == INVALID_HANDLE_VALUE) throw failure("create", path)

    try {
        var offset = 0

        while (offset < bytes.size) {
            val written = memScoped {
                val count = alloc<DWORDVar>()
                val ok = bytes.usePinned { WriteFile(handle, it.addressOf(offset), (bytes.size - offset).convert(), count.ptr, null) }

                if (ok == 0) throw failure("write", path)

                count.value.toInt()
            }

            offset += written
        }

        if (FlushFileBuffers(handle) == 0) throw failure("sync", path)
    } finally {
        CloseHandle(handle)
    }
}

@OptIn(ExperimentalForeignApi::class)
internal actual fun replaceFile(from: String, to: String) {
    if (MoveFileExW(from, to, (MOVEFILE_REPLACE_EXISTING or MOVEFILE_WRITE_THROUGH).toUInt()) == 0) {
        throw failure("replace", to)
    }
}

@OptIn(ExperimentalForeignApi::class)
internal actual fun makeDirectory(path: String): Int {
    if (CreateDirectoryW(path, null) != 0) return MAKE_DIRECTORY_OK

    return when (GetLastError()) {
        ERROR_ALREADY_EXISTS.toUInt() -> MAKE_DIRECTORY_OK
        ERROR_PATH_NOT_FOUND.toUInt() -> MAKE_DIRECTORY_PARENT_MISSING
        else -> throw failure("create directory", path)
    }
}

// MOVEFILE_WRITE_THROUGH already makes the rename durable on Windows.
internal actual fun syncDirectory(path: String) {}
