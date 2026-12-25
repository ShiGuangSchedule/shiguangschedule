rootProject.name = "shared"

gradle.rootProject {
    group = "shiguangschedule"
}

pluginManagement {
    repositories {
        maven { url = uri("https://maven.eazytec-cloud.com/nexus/repository/maven-public/") }
        maven { url = uri("https://maven.eazytec-cloud.com/nexus/repository/maven-inner/") }
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositories {
        maven { url = uri("https://maven.eazytec-cloud.com/nexus/repository/maven-public/") }
        maven { url = uri("https://maven.eazytec-cloud.com/nexus/repository/maven-inner/") }
    }
}

fun tag(k: String) = rootDir.resolve("gradle/libs.versions.toml").readLines()
    .dropWhile { it.trim() != "[versions]" }.drop(1)
    .first { it.trim().startsWith("$k =") }.substringAfter('"').substringBefore('"')

fun repo(url: String, dir: String, t: String) {
    val d = rootDir.resolve("thirdparty/$dir")
    if (!d.resolve(".git").exists()) d.parentFile.mkdirs()
    val cmd = if (!d.resolve(".git").exists()) listOf("git", "clone", "-b", t, url, d.path)
              else listOf("git", "-C", d.path, "fetch", "origin", "+refs/tags/$t:refs/tags/$t")
    check(ProcessBuilder(cmd).inheritIO().start().waitFor() == 0) { "git failed: $dir @ $t" }
    check(ProcessBuilder("git", "-C", d.path, "checkout", t).inheritIO().start().waitFor() == 0) { "checkout failed: $dir @ $t" }
}

repo("https://github.com/XingHeYuZhuan/kgit.git", "kgit", tag("kgit"))
repo("https://github.com/XingHeYuZhuan/MaterialKolor.git", "MaterialKolor", tag("materialKolor"))

includeBuild("thirdparty/kgit/kgit-ohos")
includeBuild("thirdparty/MaterialKolor/materialkolor-ohos")
