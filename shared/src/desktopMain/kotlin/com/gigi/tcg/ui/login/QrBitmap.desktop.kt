// P1-3b：encodeQrBitmap 的桌面实现 —— 没有 android.graphics，直接用 Skia 画点。
//
// 与 Android 实现语义等价：同一 ZXing 参数（QR_CODE / size×size / MARGIN=1）→
// 同样逐像素黑（0xFF000000）白（0xFFFFFFFF）→ Compose ImageBitmap。
// 只写 N32 像素缓冲（不逐模块 drawRect：560×560 会有 30 万次绘制调用）。

package com.gigi.tcg.ui.login

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asComposeImageBitmap
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.ImageInfo

actual fun encodeQrBitmap(text: String, size: Int): ImageBitmap {
    val matrix = QRCodeWriter().encode(
        text,
        BarcodeFormat.QR_CODE,
        size,
        size,
        mapOf(EncodeHintType.MARGIN to 1),
    )
    val width = matrix.width
    val height = matrix.height
    // N32 little-endian = B,G,R,A；黑白两色的三通道相同，故字节序不影响结果
    val bytes = ByteArray(width * height * 4)
    var i = 0
    for (y in 0 until height) {
        for (x in 0 until width) {
            val dark = matrix.get(x, y)
            bytes[i++] = if (dark) 0 else -1 // B
            bytes[i++] = if (dark) 0 else -1 // G
            bytes[i++] = if (dark) 0 else -1 // R
            bytes[i++] = -1 // A（不透明）
        }
    }
    val info = ImageInfo.makeN32Premul(width, height)
    val bitmap = Bitmap()
    bitmap.allocPixels(info)
    bitmap.installPixels(info, bytes, width * 4)
    return bitmap.asComposeImageBitmap()
}
