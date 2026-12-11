// 二维码编码（桌面）：ZXing 纯 JVM 生成位矩阵 → AWT BufferedImage → PNG 字节。
// 桌面 UI（Compose）要位图时用 [encodeSkiaImage]（PNG → org.jetbrains.skia.Image），
// 避免在 CMP 里引 awt 图像类型。白底黑块、静区 1 模块（margin=1）。

package com.gigi.tcg.platform

import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import javax.imageio.ImageIO

object QrEncoder {

    private const val BLACK = 0xFF000000.toInt()
    private const val WHITE = 0xFFFFFFFF.toInt()

    /** 内容上限：QR 版本 40 / 纠错 M 的字节容量远小于此，4096 只是"明显荒谬"的护栏 */
    private const val MAX_TEXT_LENGTH = 4096

    /**
     * 生成正方形二维码 PNG。
     * @param text 二维码内容（非空，上游保证）
     * @param size 边长像素（含静区）
     * @throws IllegalArgumentException 内容为空/过长、尺寸越界
     */
    fun encodePng(text: String, size: Int = 512): ByteArray {
        require(text.isNotEmpty()) { "二维码内容不得为空" }
        require(text.length <= MAX_TEXT_LENGTH) { "二维码内容过长：${text.length} 字符" }
        require(size in 32..4096) { "二维码尺寸越界：$size" }

        val hints = mapOf<EncodeHintType, Any>(
            EncodeHintType.CHARACTER_SET to "UTF-8",
            EncodeHintType.MARGIN to 1,
            EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M,
        )
        val matrix = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, size, size, hints)

        val image = BufferedImage(matrix.width, matrix.height, BufferedImage.TYPE_INT_RGB)
        for (x in 0 until matrix.width) {
            for (y in 0 until matrix.height) {
                image.setRGB(x, y, if (matrix.get(x, y)) BLACK else WHITE)
            }
        }
        val out = ByteArrayOutputStream()
        check(ImageIO.write(image, "png", out)) { "PNG 编码器缺失（ImageIO 无 writer）" }
        return out.toByteArray()
    }

    /** 直接给 Compose Desktop 用的 Skia 图像（PNG 解码回 Skia，避免 awt 类型泄漏到 UI 层） */
    fun encodeSkiaImage(text: String, size: Int = 512): org.jetbrains.skia.Image =
        org.jetbrains.skia.Image.makeFromEncoded(encodePng(text, size))
}
