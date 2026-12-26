package com.xingheyuzhuan.shiguangschedule.tool.update

import com.xingheyuzhuan.shiguangschedule.data.di.TargetPlatform
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.get
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
private data class GiteeReleaseResponse(
    @SerialName("tag_name") val tagName: String = "",
    @SerialName("body") val body: String = "",
    @SerialName("assets") val assets: List<GiteeAsset> = emptyList()
)

@Serializable
private data class GiteeAsset(
    @SerialName("name") val name: String = "",
    @SerialName("browser_download_url") val downloadUrl: String = ""
)

internal object GiteeChannel : UpdateChannel {
    override val platform: UpdatePlatform = UpdatePlatform.GITEE
    override val supportedPlatforms: Set<TargetPlatform> = setOf(TargetPlatform.ANDROID)

    private const val REPO = "XingHeYuZhuan-gh/shiguangschedule"

    override suspend fun fetchRelease(httpClient: HttpClient): UpdateRelease {
        val response = httpClient
            .get("https://gitee.com/api/v5/repos/$REPO/releases/latest")
            .body<GiteeReleaseResponse>()

        return UpdateRelease(
            versionName = response.tagName,
            changelog = response.body,
            targets = response.assets.mapNotNull { asset ->
                if (asset.name.isBlank() || asset.downloadUrl.isBlank()) {
                    null
                } else {
                    UpdateTarget.Package(
                        name = asset.name,
                        url = asset.downloadUrl
                    )
                }
            } + UpdateTarget.ReleasePage(
                url = "https://gitee.com/$REPO/releases/tag/${response.tagName}"
            )
        )
    }
}
