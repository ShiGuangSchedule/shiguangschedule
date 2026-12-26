package com.xingheyuzhuan.shiguangschedule.tool.update

import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.get
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
private data class GitHubReleaseResponse(
    @SerialName("tag_name") val tagName: String = "",
    @SerialName("body") val body: String = "",
    @SerialName("assets") val assets: List<GitHubAsset> = emptyList()
)

@Serializable
private data class GitHubAsset(
    @SerialName("name") val name: String = "",
    @SerialName("browser_download_url") val downloadUrl: String = ""
)

internal object GitHubChannel : UpdateChannel {
    override val platform: UpdatePlatform = UpdatePlatform.GITHUB

    private const val REPO = "XingHeYuZhuan/shiguangschedule"

    override suspend fun fetchRelease(httpClient: HttpClient): UpdateRelease {
        val response = httpClient
            .get("https://api.github.com/repos/$REPO/releases/latest")
            .body<GitHubReleaseResponse>()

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
                url = "https://github.com/$REPO/releases/tag/${response.tagName}"
            )
        )
    }
}
