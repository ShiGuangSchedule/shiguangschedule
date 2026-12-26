plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.compose.multiplatform)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.koin.compiler)
    alias(libs.plugins.androidx.room3)
    alias(libs.plugins.wire)
    alias(libs.plugins.akinterop)
    // alias(libs.plugins.aboutLibraries)  // OHOS 未适配
}

kotlin {
    applyDefaultHierarchyTemplate()
    compilerOptions {
        freeCompilerArgs.add("-Xexpect-actual-classes")
        freeCompilerArgs.add("-Xskip-prerelease-check") // 为multiplatform-markdown-renderer库特殊添加
        optIn.addAll(
            "kotlinx.cinterop.ExperimentalForeignApi",
            "kotlin.experimental.ExperimentalNativeApi",
        )
    }

    // OHOS 目标
    listOf(
        ohosArm64(),
        ohosX64(),
    ).forEach { ohosTarget ->
        ohosTarget.binaries.sharedLib {
            baseName = "kn"
            export(libs.compose.multiplatform.export)
            linkerOpts("-lz")
            // 渲染后端链接选项
 	             val rendererBackend = rootProject.findProperty("rendererBackend")?.toString() ?: "skia"
                    if (rendererBackend == "fusion-renderer") {
  	                 linkerOpts(
  	                     "-lnative_drawing",    // OH_Drawing_*（字体、绘制）
  	                     "-limage_source",       // OH_ImageSourceNative_*（图像解码）
  	                     "-lpixelmap",           // OH_PixelMap_*
  	                     "-lpixelmap_ndk.z",     // OH_PixelMapNdk_*
  	                     "-lnative_window",      // OH_NativeWindow_*
  	                     "-lace_napi.z",         // N-API
  	                     "-lhilog_ndk.z",        // HiLog 日志
  	                     "-lhitrace_ndk.z",      // HiTrace 性能追踪
  	                     "-luv",                 // libuv 事件循环
  	                     "-lunwind",             // 栈展开
  	                     "-licu",               // ICU 文本处理
  	                 )
  	             }
        }
    }

    sourceSets {
        commonMain {
            kotlin.srcDirs(
                "../shared/src/commonMain/kotlin"
            )
        }
        getByName("ohosMain") {
            kotlin.setSrcDirs(emptyList<String>())
        }
        getByName("ohosX64Main") {
            kotlin.srcDir("src/ohosMain/kotlin")
        }
        getByName("ohosArm64Main") {
            kotlin.srcDir("src/ohosMain/kotlin")
        }
        commonMain.dependencies {
            // Compose Multiplatform 核心 UI 库
            implementation(libs.compose.runtime)
            implementation(libs.compose.foundation)
            implementation(libs.compose.material3)
            implementation(libs.compose.material3.adaptive)
            implementation(libs.compose.material3.adaptive.navigation.suite)
            implementation(libs.compose.ui)
            implementation(libs.compose.animation)
            implementation(libs.compose.components.resources)
            implementation(libs.compose.ui.tooling.preview)

            // material颜色库
            implementation(libs.material.kolor.material3)

            // Lifecycle & Navigation3 导航体系
            implementation(libs.androidx.lifecycle.viewmodel.compose)
            implementation(libs.androidx.lifecycle.runtime.compose)
            implementation(libs.androidx.navigation3.ui)
            implementation(libs.androidx.lifecycle.viewmodel.navigation3)

            // UI 补充库
            implementation(libs.coil.compose)
            implementation(libs.markdown.renderer.m3)
            // implementation(libs.aboutlibraries.compose.m3)  // OHOS 未适配

            // Koin 依赖注入
            implementation(libs.koin.core)
            implementation(libs.koin.compose)
            implementation(libs.koin.compose.viewmodel)
            implementation(libs.koin.annotations)

            // Serialization & 工具库
            implementation(libs.kotlinx.serialization.json)
            implementation(libs.kotlinx.serialization.cbor)
            implementation(libs.kotlinx.datetime)
            implementation(libs.kgit)
            implementation(libs.okio)
            implementation(libs.wire.runtime)
            implementation(libs.filekit.dialogs.compose)
            implementation(libs.xmlutil.serialization)

            // Ktor 核心网络库
            implementation(libs.ktor.client.core)
            implementation(libs.ktor.client.logging)
            implementation(libs.ktor.client.content.negotiation)
            implementation(libs.ktor.serialization.kotlinx.json)
            implementation(libs.ktor.client.auth)

            // Room 3.0 & DataStore 存储
            implementation(libs.androidx.room3.runtime)
            implementation(libs.androidx.datastore.preferences)
            implementation(libs.androidx.datastore.core)
        }

        ohosMain.dependencies {
            api(libs.compose.multiplatform.export)
            implementation(libs.ktor.client.curl)
            implementation(libs.androidx.sqlite.bundled)
        }
    }
}

// Compose 资源
compose.resources {
    publicResClass = true
    customDirectory(
        sourceSetName = "commonMain",
        directoryProvider = provider { layout.projectDirectory.dir("../shared/src/commonMain/composeResources") }
    )
}

// Room compiler
dependencies {
    add("kspOhosArm64", libs.androidx.room3.compiler)
    add("kspOhosX64", libs.androidx.room3.compiler)
}

// aboutLibraries 配置
// aboutLibraries {
//     export {
//         outputPath = file("../shared/src/commonMain/composeResources/files/aboutlibraries.json")
//         prettyPrint = true
//     }
//     library {
//         duplicationMode = com.mikepenz.aboutlibraries.plugin.DuplicateMode.MERGE
//     }
// }

// Room schema 导出路径
room3 {
    schemaDirectory("$projectDir/../shared/schemas")
}

// Wire 编译配置
wire {
    sourcePath {
        srcDir("../shared/src/commonMain/proto")
    }
    kotlin {
        escapeKotlinKeywords = true
        enumMode = "enum_class"
        rpcRole = "none"
    }
}

// 打包离线适配资源
val packSchoolsZip = tasks.register<Zip>("packSchoolsZip") {
    group = "build"
    description = "将离线适配资源打包为 composeResources ZIP 资源文件。"

    from(layout.projectDirectory.dir("../shared/assets/offline_repo"))
    destinationDirectory.set(layout.projectDirectory.dir("../shared/src/commonMain/composeResources/files"))
    archiveFileName.set("offline_schools.zip")
}

// 绑定生成 Task 至 Compose Resources 编译生命周期
// val exportLibraryDefinitions = tasks.named("exportLibraryDefinitions")
tasks.matching {
    it.name.startsWith("generateComposeResClass") ||
            it.name.startsWith("copyNonXmlValueResources") ||
            it.name.startsWith("prepareComposeResources")
}.configureEach {
    dependsOn(packSchoolsZip)
    // dependsOn(exportLibraryDefinitions)
}

ffi {
    // AKInterop 声明与共享库输出路径
    dtsOutput.set(rootProject.projectDir.resolve("harmonyApp/entry/src/main/cpp/types/libentry/ffi_export.d.ts"))
    // 配置目录以 /arm64-v8a 结尾时，x64 产物自动落位同级 x86_64/
    debugSoOutputDir.set(rootProject.projectDir.resolve("harmonyApp/entry/libs/arm64-v8a"))
    releaseSoOutputDir.set(rootProject.projectDir.resolve("harmonyApp/entry/libs/arm64-v8a"))
}

// 调用 hvigor 任务生成 ArkTS → Kotlin 代理类
val runArktsFfiConverter = tasks.register<Exec>("runArktsFfiConverter") {
    workingDir = rootProject.file("harmonyApp")
    val ext = if (System.getProperty("os.name").startsWith("Windows")) ".bat" else ""
    val hvigorw = System.getenv("DevEco Studio")
        ?.let { file("$it/../tools/hvigor/bin/hvigorw$ext").absolutePath }
        ?: "hvigorw$ext"
    commandLine(hvigorw, "runArktsFfiConverter")
}

tasks.matching {
    it.name == "compileKotlinOhosX64" || it.name == "compileKotlinOhosArm64"
}.configureEach {
    dependsOn(runArktsFfiConverter)
}

// Harmony App 输出目录
val harmonyAppDir: File = run {
    val cliPath = project.findProperty("harmonyAppPath") as String?
    if (cliPath.isNullOrBlank()) {
        rootProject.file("harmonyApp")
    } else {
        file(cliPath)
    }
}

// 字符串首字母大写工具函数
fun String.capitalizeUS(): String = this.replaceFirstChar { 
    if (it.isLowerCase()) it.titlecase() else it.toString() 
}

// 发布构建产物到 Harmony App
arrayOf("debug", "release").forEach { type ->
    tasks.register<Copy>("publish${type.capitalizeUS()}BinariesToHarmonyApp") {
        group = "harmony"
        dependsOn(
            "link${type.capitalizeUS()}SharedOhosArm64",
            "link${type.capitalizeUS()}SharedOhosX64",
            "prepareComposeResourcesTaskForCommonMain"
        )

        duplicatesStrategy = DuplicatesStrategy.INCLUDE
        into(harmonyAppDir)

        // libkn.so 由 ffi 插件拷贝，此处复制 Compose 资源
        val composeResourcePackage = "shiguangschedule.shared.generated.resources"
        from(layout.buildDirectory.dir("generated/compose/resourceGenerator/preparedResources/commonMain/composeResources")) {
            into("entry/src/main/resources/rawfile/composeResources/$composeResourcePackage/")
        }
    }
}
