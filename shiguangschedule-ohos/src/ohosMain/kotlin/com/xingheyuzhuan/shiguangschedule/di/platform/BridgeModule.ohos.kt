package com.xingheyuzhuan.shiguangschedule.di.platform

import androidx.compose.runtime.Composable
import io.github.vinceglb.filekit.PlatformFile
import io.github.vinceglb.filekit.dialogs.compose.rememberShareFileLauncher
import org.koin.core.annotation.Module
import org.koin.core.annotation.Singleton

@Module
actual class PlatformBridgeModule

/** OHOS 文件分享实现。 */
@Singleton
class OhosShareFileSupport : ShareFileSupport {
    @Composable
    override fun rememberShareAction(): (filePath: String) -> Unit {
        val launcher = rememberShareFileLauncher(
            onError = { failure -> failure.printStackTrace() }
        )
        return { filePath -> launcher.launch(PlatformFile(filePath)) }
    }
}
