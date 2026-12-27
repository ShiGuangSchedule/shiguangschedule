package com.xingheyuzhuan.shiguangschedule.ui.components

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asSkiaBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import org.jetbrains.skia.Rect
import org.jetbrains.skia.Surface
import org.jetbrains.skia.impl.use
import org.koin.core.annotation.Singleton

/**
 * OHOS 平台实现：利用底层 Skia 引擎进行物理裁剪并导出为 JPEG ByteArray 字节流
 */
@Singleton
class OhosImageCropSupport : ImageCropSupport {
    override suspend fun cropImageBitmap(
        source: ImageBitmap,
        srcLeft: Int,
        srcTop: Int,
        cropWidth: Int,
        cropHeight: Int
    ): ByteArray = withContext(Dispatchers.IO) {
        val sourceImage = Image.makeFromBitmap(source.asSkiaBitmap())

        // 边界安全坐标计算，防止极值出界引发崩溃
        val safeLeft = srcLeft.coerceIn(0, (source.width - 1).coerceAtLeast(0))
        val safeTop = srcTop.coerceIn(0, (source.height - 1).coerceAtLeast(0))
        val safeWidth = cropWidth.coerceAtLeast(1).coerceAtMost(source.width - safeLeft)
        val safeHeight = cropHeight.coerceAtLeast(1).coerceAtMost(source.height - safeTop)

        val srcRect = Rect.makeXYWH(
            safeLeft.toFloat(),
            safeTop.toFloat(),
            safeWidth.toFloat(),
            safeHeight.toFloat()
        )
        val dstRect = Rect.makeWH(safeWidth.toFloat(), safeHeight.toFloat())

        sourceImage.use { image ->
            val surface = Surface.makeRasterN32Premul(safeWidth, safeHeight)

            surface.use {
                it.canvas.drawImageRect(image, srcRect, dstRect, null)

                val data = it.makeImageSnapshot()
                    .encodeToData(EncodedImageFormat.JPEG, 90, 0)
                    ?: throw IllegalStateException("OHOS image cropping/encoding failed")
                data.bytes
            }
        }
    }
}
