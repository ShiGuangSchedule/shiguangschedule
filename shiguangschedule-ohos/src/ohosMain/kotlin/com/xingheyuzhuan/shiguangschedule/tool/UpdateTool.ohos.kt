package com.xingheyuzhuan.shiguangschedule.tool

actual object PlatformUpdateStrategy {
    actual val isUpdateSupported: Boolean
        get() = TODO("Not yet implemented")

    actual fun parseTargetUrl(response: ApiReleaseResponse): String? {
        TODO("Not yet implemented")
    }

    actual fun openUrl(url: String) {
    }
}