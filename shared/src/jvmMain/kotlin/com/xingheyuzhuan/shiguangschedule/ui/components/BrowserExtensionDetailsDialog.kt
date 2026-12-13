package com.xingheyuzhuan.shiguangschedule.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.window.core.layout.WindowSizeClass
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import org.jetbrains.compose.resources.vectorResource
import shiguangschedule.shared.generated.resources.Res
import shiguangschedule.shared.generated.resources.a11y_close
import shiguangschedule.shared.generated.resources.chrome_24px
import shiguangschedule.shared.generated.resources.close_24px
import shiguangschedule.shared.generated.resources.desc_browser_extension_feature_dev
import shiguangschedule.shared.generated.resources.desc_browser_extension_feature_export
import shiguangschedule.shared.generated.resources.desc_browser_extension_intro
import shiguangschedule.shared.generated.resources.desc_download_package
import shiguangschedule.shared.generated.resources.desc_install_chrome
import shiguangschedule.shared.generated.resources.desc_install_edge
import shiguangschedule.shared.generated.resources.desc_install_firefox
import shiguangschedule.shared.generated.resources.edge_24px
import shiguangschedule.shared.generated.resources.firefox_24px
import shiguangschedule.shared.generated.resources.github_24px
import shiguangschedule.shared.generated.resources.title_download_package
import shiguangschedule.shared.generated.resources.title_install_to_chrome
import shiguangschedule.shared.generated.resources.title_install_to_edge
import shiguangschedule.shared.generated.resources.title_install_to_firefox
import shiguangschedule.shared.generated.resources.title_shiguang_extension

private data class BrowserExtensionInfo(
    val titleRes: StringResource,
    val descriptionRes: StringResource,
    val icon: DrawableResource,
    val storeUrl: String
)

private const val CHROME_EXTENSION_URL = "" // 未上架，没有链接
private const val EDGE_EXTENSION_URL = "https://microsoftedge.microsoft.com/addons/detail/idomomcoibblfbjkcmejkcjhfahchoml"
private const val FIREFOX_EXTENSION_URL = "https://addons.mozilla.org/firefox/addon/shiguang-extension/"
private const val GITHUB_RELEASES_URL = "https://github.com/ShiGuangSchedule/shiguang-extension/releases/"

private val browserExtensions = listOf(
    BrowserExtensionInfo(Res.string.title_install_to_chrome, Res.string.desc_install_chrome, Res.drawable.chrome_24px, CHROME_EXTENSION_URL),
    BrowserExtensionInfo(Res.string.title_install_to_edge, Res.string.desc_install_edge, Res.drawable.edge_24px, EDGE_EXTENSION_URL),
    BrowserExtensionInfo(Res.string.title_install_to_firefox, Res.string.desc_install_firefox, Res.drawable.firefox_24px, FIREFOX_EXTENSION_URL),
    BrowserExtensionInfo(Res.string.title_download_package, Res.string.desc_download_package, Res.drawable.github_24px, GITHUB_RELEASES_URL)
)

/** 浏览器扩展详情弹窗。 */
@Composable
fun BrowserExtensionDetailsDialog(
    onDismissRequest: () -> Unit,
) {
    val uriHandler = LocalUriHandler.current

    val windowSize: IntSize = LocalWindowInfo.current.containerSize
    val windowDp = with(LocalDensity.current) { windowSize.toSize().toDpSize() }
    val availableWidth = (windowDp.width - 56.dp * 2).coerceAtLeast(0.dp)
    val availableHeight = (windowDp.height - 56.dp * 2).coerceAtLeast(0.dp)
    val dialogWidth = minOf(availableWidth, 740.dp)
    val dialogHeightLimit = minOf(availableHeight, 740.dp)

    val twoPane = dialogWidth >= WindowSizeClass.WIDTH_DP_MEDIUM_LOWER_BOUND.dp

    Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(
            dismissOnClickOutside = true,
            usePlatformDefaultWidth = false
        )
    ) {
        Surface(
            modifier = Modifier
                .width(dialogWidth)
                .heightIn(max = dialogHeightLimit)
                .clip(RoundedCornerShape(28.dp)),
            shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
            tonalElevation = 6.dp
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(24.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    IconButton(
                        onClick = onDismissRequest,
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape),
                        colors = IconButtonDefaults.iconButtonColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
                        )
                    ) {
                        Icon(
                            imageVector = vectorResource(Res.drawable.close_24px),
                            contentDescription = stringResource(Res.string.a11y_close),
                            modifier = Modifier.size(24.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                if (twoPane) {
                    Row(modifier = Modifier.fillMaxWidth()) {
                        ExtensionIntro(
                            modifier = Modifier
                                .weight(1f)
                                .padding(end = 16.dp)
                        )
                        ExtensionOptions(
                            modifier = Modifier.weight(1.15f),
                            onOpen = { uriHandler.openUri(it) }
                        )
                    }
                } else {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        ExtensionIntro(modifier = Modifier.fillMaxWidth())
                        Spacer(modifier = Modifier.height(24.dp))
                        ExtensionOptions(
                            modifier = Modifier.fillMaxWidth(),
                            onOpen = { uriHandler.openUri(it) }
                        )
                    }
                }
            }
        }
    }
}

/** 扩展简介。 */
@Composable
private fun ExtensionIntro(
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier) {
        Text(
            text = stringResource(Res.string.title_shiguang_extension),
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface
        )
        Spacer(modifier = Modifier.height(12.dp))
        Text(
            text = stringResource(Res.string.desc_browser_extension_intro),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(modifier = Modifier.height(12.dp))
        BulletText(stringResource(Res.string.desc_browser_extension_feature_export))
        Spacer(modifier = Modifier.height(8.dp))
        BulletText(stringResource(Res.string.desc_browser_extension_feature_dev))
    }
}

/** 带圆点的要点文字。 */
@Composable
private fun BulletText(text: String) {
    Row(verticalAlignment = Alignment.Top) {
        Box(
            modifier = Modifier
                .padding(top = 8.dp)
                .size(6.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primary)
        )
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f)
        )
    }
}

/** 浏览器安装卡片列。 */
@Composable
private fun ExtensionOptions(
    modifier: Modifier = Modifier,
    onOpen: (String) -> Unit,
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        browserExtensions
            .filter { it.storeUrl.isNotBlank() }
            .forEach { extension ->
                BrowserExtensionCard(
                    info = extension,
                    onClick = { onOpen(extension.storeUrl) }
                )
            }
    }
}

/** 单个浏览器安装卡片。 */
@Composable
private fun BrowserExtensionCard(
    info: BrowserExtensionInfo,
    onClick: () -> Unit,
) {
    val cardShape = RoundedCornerShape(12.dp)
    OutlinedCard(
        modifier = Modifier
            .fillMaxWidth()
            .clip(cardShape)
            .clickable(onClick = onClick),
        shape = cardShape
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Start
        ) {
            Icon(
                imageVector = vectorResource(info.icon),
                contentDescription = null,
                modifier = Modifier.size(24.dp),
                tint = MaterialTheme.colorScheme.primary
            )
            Spacer(modifier = Modifier.width(16.dp))
            Column {
                Text(
                    text = stringResource(info.titleRes),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = stringResource(info.descriptionRes),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
