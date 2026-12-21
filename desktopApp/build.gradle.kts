import dev.nucleusframework.desktop.application.dsl.GraalvmChannel
import dev.nucleusframework.desktop.application.dsl.NativeImageOptimization
import dev.nucleusframework.desktop.application.dsl.TargetFormat

plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.compose.multiplatform)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.koin.compiler)
    alias(libs.plugins.nucleus)
}

kotlin {
    jvmToolchain(25)
}

val appVersion = "2.2.0"

dependencies {

    implementation(project(":shared"))
    implementation(libs.compose.components.resources)
    implementation(project.dependencies.platform(libs.koin.bom))
    implementation(libs.koin.core)
    implementation(libs.koin.compose)
    implementation(libs.koin.compose.viewmodel)
    implementation(libs.koin.annotations)

    implementation(compose.desktop.currentOs)
    implementation(libs.kotlinx.coroutines.swing)
    implementation(libs.kotlinx.datetime)
    implementation(libs.compose.material3)
    implementation(libs.compose.ui.tooling.preview)
    implementation(libs.nucleus.core.runtime)
    implementation(libs.nucleus.application)
    implementation(libs.nucleus.decorated.window.core)
    implementation(libs.nucleus.decorated.window.tao)
    implementation(libs.nucleus.composenativetray)
    implementation(libs.nucleus.notification.common)
    implementation(libs.nucleus.autolaunch)
}

nucleus.application {
    mainClass = "com.xingheyuzhuan.shiguangschedule.MainKt"

    graalvm {
        isEnabled = true
        imageName = "shiguangschedule"

        toolchain {
            autoDownload = true
            channel = GraalvmChannel.INNOVATION
        }

        optimization = NativeImageOptimization.SIZE
        buildArgs.add("-H:IncludeLocales=zh,zh_CN,zh_TW,en")

        windows {
            bundleCRuntime = true
        }
    }

    buildTypes.release.proguard {
        isEnabled.set(false)
    }

    nativeDistributions {
        enableAotCache = true
        targetFormats(
            // Windows
            TargetFormat.Nsis,
            TargetFormat.Portable,

            // macOS
            TargetFormat.Dmg,
            // TargetFormat.Pkg, // 需要 Apple 开发者证书

            // Linux
            TargetFormat.Deb,
            TargetFormat.Rpm,
            TargetFormat.AppImage,
        )
        appName = "拾光课程表"
        packageName = "shiguangschedule"
        packageVersion = appVersion

        homepage = "https://github.com/ShiGuangSchedule/shiguangschedule"
        vendor = "XingHeYuZhuan"
        copyright = "Copyright (C) 2025 XingHeYuZhuan"
        description = "拾光课程表"
        licenseFile.set(project.file("LICENSE"))
        artifactName = $$"${name}-v${version}-${os}-${arch}.${ext}"

        modules(
            "jdk.unsupported",
            "jdk.localedata"
        )

        macOS {
            bundleID = "com.xingheyuzhuan.shiguangschedule"
            iconFile.set(project.file("icons/ic_launcher.icns"))
            dockName = "拾光课程表"
        }

        windows {
            iconFile.set(project.file("icons/ic_launcher.ico"))
            nsis {
                oneClick = false
                allowElevation = true
                perMachine = false
                allowToChangeInstallationDirectory = true
                createDesktopShortcut = true
                runAfterFinish = true
                multiLanguageInstaller = true
                installerLanguages = listOf("en_US", "zh_CN","zh_TW")
            }
        }

        linux {
            iconFile.set(project.file("icons/ic_launcher.png"))
            debMaintainer = "XingHeYuZhuan <GH_XingHeYuZhuan@qq.com>"
        }
    }
}

tasks.withType<JavaExec>().configureEach {
    systemProperty("file.encoding", "UTF-8")
    systemProperty("sun.stdout.encoding", "UTF-8")
    systemProperty("sun.stderr.encoding", "UTF-8")
}
