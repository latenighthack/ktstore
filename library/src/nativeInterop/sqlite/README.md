# Bundled SQLite

The SQLite amalgamation (`sqlite3.c`, `sqlite3.h`) used by the Linux and Windows native targets. Apple targets keep using the
system SQLite (`../cinterop/sqlite3.def`). The upstream files are unmodified.

- Version: see `VERSION` (3.54.1)
- Source: https://sqlite.org/2026/sqlite-amalgamation-3540100.zip
- SHA3-256 of the zip: `92281c86e2957f9b9305890f9ac04204caa7b677cc868dc326d942689df28e30` (from https://sqlite.org/download.html)

## Upgrade rule

Upgrading SQLite is a ktstore release with a note in the changelog. To upgrade: download the new amalgamation into an empty
temp directory, verify the SHA3-256 against sqlite.org/download.html, copy only `sqlite3.c` and `sqlite3.h` here, update
`VERSION`, this file, and the version asserted in `library/src/desktopTest/.../BundledSqliteVersionTest.kt`.

## Build

`library/build.gradle.kts` registers `buildBundledSqlite<Target>` (clang and llvm-ar from the Kotlin/Native toolchain), which
produces `build/bundled-sqlite/<target>/libsqlite3.a`. It is referenced by `../cinterop/sqlite3-bundled.def`
(`staticLibraries`), so Kotlin/Native embeds it in the klib. Linux builds add `-fvisibility=hidden` and
`SQLITE_API=__attribute__((visibility("hidden")))` so no `sqlite3_*` symbol is exported (no clash with another SQLite in the process).

Compile options (defined through a force-included header, because `run_konan` consumes `-D` arguments):

| Option | Reason |
| --- | --- |
| `SQLITE_THREADSAFE=1` | Serialized mode; safe regardless of driver threading. |
| `SQLITE_DQS=0` | No double-quoted string literals; ktstore SQL only uses single-quoted literals. |
| `SQLITE_OMIT_LOAD_EXTENSION` | Matches Apple; no dlopen dependency. |
| `SQLITE_DEFAULT_WAL_SYNCHRONOUS=1` | Matches Apple's WAL behavior (does not affect file format). |
| `SQLITE_DEFAULT_MEMSTATUS=0` | Matches Apple; avoids a global mutex on every allocation. |
| `SQLITE_OMIT_AUTORESET` | Matches Apple statement semantics the driver was written against. |
| `SQLITE_USE_URI=1` | Matches Apple (`file:` names are URIs). |
| `SQLITE_ENABLE_MATH_FUNCTIONS` | Matches Apple; only adds functions. |

File-format defaults (page size 4096, file format 4, auto_vacuum off) are upstream defaults and equal Apple's.
