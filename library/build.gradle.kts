import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.jetbrains.kotlin.gradle.ExperimentalKotlinGradlePluginApi
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.tasks.CInteropProcess
import org.jetbrains.kotlin.konan.target.KonanTarget
import org.gradle.process.ExecOperations
import javax.inject.Inject

plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.androidLibrary)
    id("com.vanniktech.maven.publish.base")
}

// Unique archive base name so the published jvm/js artifacts are `ktstore-library-*` rather than the
// generic `library-*` (the project name). Otherwise two `:library` modules at the same version (e.g.
// ktstore + ktcrypto both 0.0.8) collide as `library-jvm-<v>.jar` in a consumer's application
// distribution, which Gradle 9 rejects as a duplicate.
base { archivesName.set("ktstore-library") }

// Compile options for the bundled SQLite. See library/src/nativeInterop/sqlite/README.md for the rationale.
val bundledSqliteDefines = listOf(
    "SQLITE_THREADSAFE=1",
    "SQLITE_DQS=0",
    "SQLITE_OMIT_LOAD_EXTENSION",
    "SQLITE_DEFAULT_WAL_SYNCHRONOUS=1",
    "SQLITE_DEFAULT_MEMSTATUS=0",
    "SQLITE_OMIT_AUTORESET",
    "SQLITE_USE_URI=1",
    "SQLITE_ENABLE_MATH_FUNCTIONS",
)
val bundledSqliteDir = layout.projectDirectory.dir("src/nativeInterop/sqlite")

/** Compiles the vendored amalgamation with the Kotlin/Native toolchain's clang and archives it as libsqlite3.a. */
@CacheableTask
abstract class BuildBundledSqlite @Inject constructor(private val exec: ExecOperations) : DefaultTask() {
    @get:InputFile @get:PathSensitive(PathSensitivity.NONE) abstract val source: RegularFileProperty
    @get:InputFile @get:PathSensitive(PathSensitivity.NONE) abstract val header: RegularFileProperty
    /** Kotlin/Native target name as understood by run_konan, e.g. linux_x64. */
    @get:Input abstract val konanTarget: Property<String>
    @get:Input abstract val defines: ListProperty<String>
    @get:Input abstract val extraFlags: ListProperty<String>
    /** Toolchain version participates in the cache key; the path itself does not. */
    @get:Input abstract val toolchainVersion: Property<String>
    @get:Internal abstract val konanHome: Property<String>
    @get:OutputFile abstract val archive: RegularFileProperty

    @TaskAction
    fun build() {
        val windowsHost = System.getProperty("os.name").lowercase().contains("windows")
        val runKonan = File(konanHome.get(), if (windowsHost) "bin/run_konan.bat" else "bin/run_konan").absolutePath
        val work = temporaryDir.also { it.deleteRecursively(); it.mkdirs() }
        val obj = File(work, "sqlite3.o")
        val options = File(work, "sqlite3_options.h")
        options.writeText(defines.get().joinToString("\n", postfix = "\n") { define ->
            val name = define.substringBefore('=')
            "#define $name ${if ('=' in define) define.substringAfter('=') else "1"}"
        })
        exec.exec {
            commandLine(buildList {
                add(runKonan); add("clang"); add("clang"); add(konanTarget.get())
                add("-O2"); add("-c")
                // run_konan swallows -D arguments as JVM options, so pass the defines through a force-included header.
                add("-include"); add(options.absolutePath)
                addAll(extraFlags.get())
                add("-I${header.get().asFile.parentFile.absolutePath}")
                add(source.get().asFile.absolutePath)
                add("-o"); add(obj.absolutePath)
            })
        }
        archive.get().asFile.also { it.parentFile.mkdirs(); it.delete() }
        exec.exec { commandLine(runKonan, "llvm", "llvm-ar", "rcsD", archive.get().asFile.absolutePath, obj.absolutePath) }
    }
}

/** Minimal ELF64 little-endian reader: names of the symbols in the first section of the given type (SHT_DYNSYM=11, SHT_SYMTAB=2). */
object Elf {
    fun symbols(file: File, sectionType: Int): List<Triple<String, Boolean, Int>> {
        val buffer = ByteBuffer.wrap(file.readBytes()).order(ByteOrder.LITTLE_ENDIAN)
        require(buffer.getInt(0) == 0x464c457f && buffer.get(4).toInt() == 2 && buffer.get(5).toInt() == 1) { "$file is not a little-endian ELF64 file" }
        val sectionTable = buffer.getLong(0x28).toInt()
        val entrySize = buffer.getShort(0x3A).toInt()
        val count = buffer.getShort(0x3C).toInt()
        fun header(index: Int) = sectionTable + index * entrySize
        val symbolSection = (0 until count).firstOrNull { buffer.getInt(header(it) + 4) == sectionType } ?: return emptyList()
        val h = header(symbolSection)
        val offset = buffer.getLong(h + 0x18).toInt()
        val size = buffer.getLong(h + 0x20).toInt()
        val strings = buffer.getLong(header(buffer.getInt(h + 0x28)) + 0x18).toInt()
        return (0 until size / 24).map { i ->
            val entry = offset + i * 24
            var end = strings + buffer.getInt(entry)
            val start = end
            while (buffer.get(end).toInt() != 0) end++
            val info = buffer.get(entry + 4).toInt() and 0xff
            Triple(String(buffer.array(), start, end - start, Charsets.UTF_8), buffer.getShort(entry + 6).toInt() != 0, info shr 4)
        }
    }
}

/**
 * Links the bundled static SQLite into a shared library with the Kotlin/Native toolchain (the same clang/lld the real Linux
 * binaries use) and asserts that none of its sqlite3_* symbols end up in the dynamic symbol table, so a ktstore shared
 * library cannot clash with the host process's own SQLite. A control symbol with default visibility must be exported,
 * and the sqlite3 symbols must be present in the static symbol table, so the check cannot pass vacuously.
 * (The toolchain ships no llvm-nm, hence the ELF reader above.)
 */
@CacheableTask
abstract class VerifyBundledSqliteSymbolsHidden @Inject constructor(private val exec: ExecOperations) : DefaultTask() {
    @get:InputFile @get:PathSensitive(PathSensitivity.NONE) abstract val archive: RegularFileProperty
    @get:InputFile @get:PathSensitive(PathSensitivity.NONE) abstract val kotlinSharedLibrary: RegularFileProperty
    @get:Input abstract val konanTarget: Property<String>
    @get:Input abstract val toolchainVersion: Property<String>
    @get:Internal abstract val konanHome: Property<String>
    @get:OutputFile abstract val report: RegularFileProperty

    @TaskAction
    fun verify() {
        val windowsHost = System.getProperty("os.name").lowercase().contains("windows")
        val runKonan = File(konanHome.get(), if (windowsHost) "bin/run_konan.bat" else "bin/run_konan").absolutePath
        val work = temporaryDir.also { it.deleteRecursively(); it.mkdirs() }
        val control = File(work, "control.c").apply { writeText("__attribute__((visibility(\"default\"))) int ktstore_control_symbol(void) { return 0; }\n") }
        val library = File(work, "libverify.so")
        exec.exec {
            commandLine(runKonan, "clang", "clang", konanTarget.get(), "-shared", "-fPIC", "-fuse-ld=lld",
                control.absolutePath, "-Wl,--whole-archive", archive.get().asFile.absolutePath, "-Wl,--no-whole-archive", "-o", library.absolutePath)
        }
        val summary = StringBuilder()
        // 1) the static archive, linked whole into a plain C shared library
        summary.append(inspect(library, "ktstore_control_symbol", "static archive (--whole-archive)"))
        // 2) the real Kotlin/Native shared library built from ktstore's compiled code (test-only compilation)
        summary.append(inspect(kotlinSharedLibrary.get().asFile, "ktstore_symbolcheck_probe", "Kotlin/Native shared library"))
        report.get().asFile.writeText(summary.toString())
    }

    private fun inspect(library: File, control: String, label: String): String {
        val exported = Elf.symbols(library, 11).filter { it.second && it.third != 0 }.map { it.first }
        val linked = Elf.symbols(library, 2).filter { it.second }.map { it.first }
        check(control in exported) { "$label: control symbol $control is not exported; the check would be vacuous. Exported: ${exported.take(20)}" }
        check("sqlite3_open_v2" in linked) { "$label: bundled SQLite was not linked into the verification library" }
        val leaked = exported.filter { it.startsWith("sqlite3") }
        check(leaked.isEmpty()) { "$label: bundled SQLite symbols are exported from a shared library: ${leaked.take(10)} (${leaked.size} total)" }
        return "$label: ${exported.size} exported dynamic symbols (control $control present), ${linked.count { it.startsWith("sqlite3") }} sqlite3 symbols linked, 0 exported\n"
    }
}

fun org.jetbrains.kotlin.gradle.plugin.mpp.KotlinNativeTarget.bundleSqlite(konanName: String, hiddenVisibility: Boolean) {
    val capitalized = targetName.replaceFirstChar { it.uppercase() }
    val libDir = layout.buildDirectory.dir("bundled-sqlite/$targetName")
    val extraFlags = if (hiddenVisibility) listOf("-fvisibility=hidden") else emptyList()
    val defines = bundledSqliteDefines + if (hiddenVisibility) listOf("SQLITE_API=__attribute__((visibility(\"hidden\")))") else emptyList()
    val build = tasks.register<BuildBundledSqlite>("buildBundledSqlite$capitalized") {
        source.set(bundledSqliteDir.file("sqlite3.c"))
        header.set(bundledSqliteDir.file("sqlite3.h"))
        konanTarget.set(konanName)
        this.defines.set(defines)
        this.extraFlags.set(extraFlags)
        toolchainVersion.set(libs.versions.kotlin)
        archive.set(libDir.map { it.file("libsqlite3.a") })
    }
    compilations["main"].cinterops.create("sqlite3") {
        definitionFile.set(layout.projectDirectory.file("src/nativeInterop/cinterop/sqlite3-bundled.def"))
        extraOpts("-libraryPath", libDir.get().asFile.absolutePath)
        compilerOpts("-I${bundledSqliteDir.asFile.absolutePath}")
    }
    val cinteropTask = tasks.named<CInteropProcess>("cinteropSqlite3$capitalized")
    // The KGP-resolved Kotlin/Native distribution (honours konan.data.dir/overrides, no machine paths in the build).
    @Suppress("DEPRECATION")
    build.configure {
        konanHome.set(cinteropTask.flatMap { it.konanHome })
        // run_konan only exists once KGP has provisioned the distribution (and its llvm/sysroot dependencies), which KGP does in
        // downloadKotlinNativeDistribution; cinterop/compile tasks get that dependency from KGP, these custom exec tasks do not.
        dependsOn("downloadKotlinNativeDistribution")
    }
    cinteropTask.configure { dependsOn(build) }

    if (hiddenVisibility) {
        // Test-only: a Kotlin/Native shared library over the real compiled ktstore code and its cinterop. It lives in its own
        // compilation, so it is not part of the published klib or metadata.
        val mainCompilation = this@bundleSqlite.compilations["main"]
        val probe = this@bundleSqlite.compilations.create("symbolCheck") {
            associateWith(mainCompilation)
            defaultSourceSet.kotlin.srcDir("src/symbolCheckLinux/kotlin")
            cinterops.create("sqlite3") {
                definitionFile.set(layout.projectDirectory.file("src/nativeInterop/cinterop/sqlite3-bundled.def"))
                extraOpts("-libraryPath", libDir.get().asFile.absolutePath)
                compilerOpts("-I${bundledSqliteDir.asFile.absolutePath}")
            }
        }
        tasks.withType<CInteropProcess>().configureEach { if (name == "cinteropSqlite3SymbolCheck$capitalized") dependsOn(build) }
        binaries.sharedLib("symbolCheck", setOf(org.jetbrains.kotlin.gradle.plugin.mpp.NativeBuildType.RELEASE)) { compilation = probe }
        val verify = tasks.register<VerifyBundledSqliteSymbolsHidden>("verifyBundledSqliteSymbolsHidden$capitalized") {
            group = "verification"
            description = "Checks that the bundled SQLite's symbols are not exported from a $targetName shared library."
            archive.set(build.flatMap { it.archive })
            kotlinSharedLibrary.set(layout.buildDirectory.file("bin/$targetName/symbolCheckReleaseShared/libsymbolCheck.so"))
            dependsOn("linkSymbolCheckReleaseShared$capitalized")
            konanTarget.set(konanName)
            toolchainVersion.set(libs.versions.kotlin)
            konanHome.set(cinteropTask.flatMap { it.konanHome })
            dependsOn("downloadKotlinNativeDistribution")
            report.set(libDir.map { it.file("symbol-check.txt") })
        }
        tasks.named("check") { dependsOn(verify) }
    }
}

kotlin {
    js {
        browser { testTask { useKarma { useChromeHeadless() } } }
    }
    androidTarget {
        publishLibraryVariants("release")
        @OptIn(ExperimentalKotlinGradlePluginApi::class)
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_1_8)
        }
    }
    jvm {
    }
    iosX64 {
        compilations["main"].cinterops.create("sqlite3")
    }
    iosArm64 {
        compilations["main"].cinterops.create("sqlite3")
    }
    iosSimulatorArm64 {
        compilations["main"].cinterops.create("sqlite3")
    }
    macosX64 {
        compilations["main"].cinterops.create("sqlite3")
    }
    macosArm64 {
        compilations["main"].cinterops.create("sqlite3")
    }

    // Desktop targets embed the vendored SQLite amalgamation (src/nativeInterop/sqlite) as a static library.
    linuxX64 { bundleSqlite("linux_x64", hiddenVisibility = true) }
    linuxArm64 { bundleSqlite("linux_arm64", hiddenVisibility = true) }
    mingwX64 { bundleSqlite("mingw_x64", hiddenVisibility = false) }

    // Extends the default hierarchy template: native { apple, desktop { linux, mingw } }.
    @OptIn(ExperimentalKotlinGradlePluginApi::class)
    applyDefaultHierarchyTemplate {
        common {
            group("native") {
                group("desktop") {
                    group("linux") { withLinux() }
                    group("mingw") { withMingw() }
                }
            }
        }
    }

    sourceSets {
        val commonMain by getting {
            dependencies {
                //put your multiplatform dependencies here
                implementation(libs.kotlinx.coroutines.core)
            }
        }
        val commonTest by getting {
            kotlin.srcDir("../migration-example-spec/src/commonMain/kotlin")
            kotlin.srcDir("../migration-example/src/migrations/main")
            kotlin.srcDir("../migration-example/src/migrations/test")
            dependencies {
                implementation(libs.kotlin.test)
                implementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.9.0")
            }
        }
        val androidInstrumentedTest by getting {
            kotlin.srcDir("src/commonTest/kotlin")
            kotlin.srcDir("../migration-example-spec/src/commonMain/kotlin")
            kotlin.srcDir("../migration-example/src/migrations/main")
            kotlin.srcDir("../migration-example/src/migrations/test")
            dependencies {
                implementation(kotlin("test-junit"))
                implementation("androidx.test:runner:1.5.2")
                implementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.9.0")
            }
        }
        val jvmTest by getting { dependencies { implementation("org.xerial:sqlite-jdbc:3.45.3.0"); implementation("org.jetbrains.kotlin:kotlin-compiler-embeddable:2.3.10") } }
        val jvmMain by getting {
            dependencies {
                implementation(libs.postgresql)
                implementation(libs.hikari)
            }
        }
    }
}

android {
    namespace = "com.latenighthack.ktstore"
    compileSdk = libs.versions.android.compileSdk.get().toInt()
    defaultConfig {
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        minSdk = libs.versions.android.minSdk.get().toInt()
    }
}

mavenPublishing {
    coordinates("com.latenighthack.ktstore", "ktstore-library", version.toString())

    pom {
        name.set("ktstore")
        description.set("A native Kotlin implementation for indexed storage")
        inceptionYear.set("2024")
        url.set("https://github.com/latenighthack/ktstore/")
        licenses {
            license {
                name.set("The Apache License, Version 2.0")
                url.set("http://www.apache.org/licenses/LICENSE-2.0.txt")
                distribution.set("http://www.apache.org/licenses/LICENSE-2.0.txt")
            }
        }
        developers {
            developer {
                id.set("mproberts")
                name.set("Mike Roberts")
                url.set("https://github.com/mproberts/")
            }
        }
        scm {
            url.set("https://github.com/latenighthack/ktstore/")
            connection.set("scm:git:git://github.com/latenighthack/ktstore.git")
            developerConnection.set("scm:git:ssh://git@github.com/latenighthack/ktstore.git")
        }
    }
}

