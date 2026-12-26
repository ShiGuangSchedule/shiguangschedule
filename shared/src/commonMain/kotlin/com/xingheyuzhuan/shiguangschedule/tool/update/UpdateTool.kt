package com.xingheyuzhuan.shiguangschedule.tool.update

import com.xingheyuzhuan.shiguangschedule.data.di.TargetPlatform
import com.xingheyuzhuan.shiguangschedule.data.di.isPlatformSupported
import io.ktor.client.HttpClient
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import org.koin.core.annotation.Named
import org.koin.core.annotation.Single

enum class UpdatePlatform(val title: String) {
    GITEE("Gitee 镜像 (推荐)"),
    GITHUB("GitHub 官方")
}

sealed class UpdateStatus {
    data class Found(
        val versionName: String,
        val changelog: String,
        val targetUrl: String
    ) : UpdateStatus()

    data class Latest(val currentVersion: String) : UpdateStatus()
    data class Error(val message: String) : UpdateStatus()
    data object Checking : UpdateStatus()
    data object Idle : UpdateStatus()
}

sealed interface UpdateTarget {
    val url: String

    data class Package(
        val name: String,
        override val url: String
    ) : UpdateTarget

    data class ReleasePage(
        override val url: String
    ) : UpdateTarget
}

data class UpdateRelease(
    val versionName: String,
    val changelog: String,
    val targets: List<UpdateTarget>
)

internal interface UpdateChannel {
    val platform: UpdatePlatform

    /**
     * 这个更新渠道面向的系统平台，默认支持所有平台。
     */
    val supportedPlatforms: Set<TargetPlatform>
        get() = TargetPlatform.entries.toSet()

    suspend fun fetchRelease(httpClient: HttpClient): UpdateRelease
}

/**
 * 所有更新渠道都在这里注册，新增渠道时需要同时添加枚举和实现。
 */
internal object UpdateChannels {
    private val channels: Map<UpdatePlatform, UpdateChannel> = mapOf(
        UpdatePlatform.GITEE to GiteeChannel,
        UpdatePlatform.GITHUB to GitHubChannel
    )

    init {
        check(channels.keys == UpdatePlatform.entries.toSet()) {
            "更新渠道未完整注册"
        }
    }

    fun get(platform: UpdatePlatform): UpdateChannel =
        channels.getValue(platform)

    fun supportedPlatforms(): List<UpdatePlatform> =
        UpdatePlatform.entries.filter { platform ->
            isPlatformSupported(channels.getValue(platform).supportedPlatforms)
        }
}

fun supportedUpdatePlatforms(): List<UpdatePlatform> =
    UpdateChannels.supportedPlatforms()

/**
 * 添加 @Single 注解，SharedModule 的 @ComponentScan 会自动发现并注册为单例
 */
@Single
class UpdateChecker(
    @Named("AppVersionName") private val currentVersionName: String,
    private val httpClient: HttpClient = defaultHttpClient
) {
    companion object {
        val defaultHttpClient by lazy {
            HttpClient {
                install(ContentNegotiation) {
                    json(Json {
                        ignoreUnknownKeys = true
                        coerceInputValues = true
                    })
                }
            }
        }
    }

    suspend fun checkUpdate(
        platform: UpdatePlatform
    ): UpdateStatus = withContext(Dispatchers.IO) {
        try {
            val channel = UpdateChannels.get(platform)
            val release = channel.fetchRelease(httpClient)

            if (release.versionName.isBlank()) {
                return@withContext UpdateStatus.Error("远程数据异常，请更换仓库重试")
            }

            val latestVersion = release.versionName.removePrefix("v").removePrefix("V").trim()
            val currentVersion = currentVersionName.removePrefix("v").removePrefix("V").trim()

            if (!isNewerVersion(latestVersion, currentVersion)) {
                return@withContext UpdateStatus.Latest(currentVersionName)
            }

            val targetUrl = PlatformUpdateStrategy.resolveTargetUrl(release.targets)

            UpdateStatus.Found(
                versionName = release.versionName,
                changelog = release.changelog,
                targetUrl = targetUrl
            )

        } catch (_: Exception) {
            UpdateStatus.Error("远程数据异常，请更换仓库重试")
        }
    }

    /**
     * 比较版本号：判断 latest 是否大于 current
     */
    private fun isNewerVersion(latest: String, current: String): Boolean {
        val latestParts = latest.split('.', '-').mapNotNull { it.toIntOrNull() }
        val currentParts = current.split('.', '-').mapNotNull { it.toIntOrNull() }

        val maxLen = maxOf(latestParts.size, currentParts.size)
        for (i in 0 until maxLen) {
            val l = latestParts.getOrElse(i) { 0 }
            val c = currentParts.getOrElse(i) { 0 }
            if (l > c) return true
            if (l < c) return false
        }
        return false
    }
}
