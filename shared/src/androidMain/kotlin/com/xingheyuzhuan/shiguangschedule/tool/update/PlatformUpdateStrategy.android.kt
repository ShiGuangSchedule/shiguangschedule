package com.xingheyuzhuan.shiguangschedule.tool.update

import android.os.Build

actual object PlatformUpdateStrategy {
    private val SUPPORTED_ABIS = listOf("arm64-v8a", "armeabi-v7a", "x86_64", "x86", "universal")

    private fun getDeviceAbi(): String {
        val deviceAbis = Build.SUPPORTED_ABIS
        val knownSplits = setOf("arm64-v8a", "armeabi-v7a", "x86_64", "x86")
        return deviceAbis.firstOrNull { it in knownSplits } ?: "universal"
    }

    actual fun resolveTargetUrl(targets: List<UpdateTarget>): String {
        val packages = targets.filterIsInstance<UpdateTarget.Package>()
        val abiUrlMap = mutableMapOf<String, String>()

        // 1. 精准匹配
        for (pkg in packages) {
            val fileName = pkg.name.lowercase()
            if (!fileName.endsWith(".apk")) continue

            for (abi in SUPPORTED_ABIS) {
                if (fileName.contains("-$abi-") || fileName.endsWith("-$abi.apk")) {
                    abiUrlMap[abi] = pkg.url
                    break
                }
            }
        }

        // 2. 宽松匹配
        if (abiUrlMap.isEmpty()) {
            for (pkg in packages) {
                val fileName = pkg.name.lowercase()
                if (!fileName.endsWith(".apk")) continue

                for (abi in SUPPORTED_ABIS) {
                    if (fileName.contains(abi)) {
                        abiUrlMap[abi] = pkg.url
                        break
                    }
                }
            }
        }

        return abiUrlMap[getDeviceAbi()]
            ?: abiUrlMap["universal"]
            ?: targets.releasePageUrl()
    }
}
