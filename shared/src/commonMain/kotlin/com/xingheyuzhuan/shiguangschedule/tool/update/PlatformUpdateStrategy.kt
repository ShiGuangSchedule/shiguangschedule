package com.xingheyuzhuan.shiguangschedule.tool.update

expect object PlatformUpdateStrategy {
    fun resolveTargetUrl(targets: List<UpdateTarget>): String
}

internal fun List<UpdateTarget>.releasePageUrl(): String =
    filterIsInstance<UpdateTarget.ReleasePage>().firstOrNull()?.url
        ?: error("更新渠道缺少发布页")
