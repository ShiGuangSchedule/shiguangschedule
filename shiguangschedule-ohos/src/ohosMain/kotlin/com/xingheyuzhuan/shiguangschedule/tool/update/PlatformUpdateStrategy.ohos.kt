package com.xingheyuzhuan.shiguangschedule.tool.update

actual object PlatformUpdateStrategy {
    actual fun resolveTargetUrl(targets: List<UpdateTarget>): String =
        targets.releasePageUrl()
}
