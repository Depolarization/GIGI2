// P0-D：桌面 GIF 解码的最小验证（风险①）。
// 用内联的 1×1 透明 GIF（Base64，68 字节）驱动真实 Skia Codec，不依赖网络/文件。

package com.gigi.tcg.ui.components

import java.util.Base64
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class GifCodecTest {

    /** 1×1 透明 GIF89a（标准最小样本） */
    private val onePixelGif: ByteArray =
        Base64.getDecoder().decode("R0lGODlhAQABAIAAAAAAAP///yH5BAEAAAAALAAAAAABAAEAAAIBRAA7")

    @Test
    fun `Skia 能解码内置 GIF 且给出帧数、尺寸与帧时长`() {
        val frames = SkiaGifDecoder.decode(onePixelGif)

        assertTrue(frames.isNotEmpty(), "帧数必须 >= 1")
        assertEquals(1, frames[0].width)
        assertEquals(1, frames[0].height)
        assertTrue(frames[0].durationMs > 0, "帧时长必须 > 0（已套 20ms 下限）")
        assertTrue(frames.size >= 1)
    }

    @Test
    fun `畸形字节流抛错而不是返回空帧表`() {
        val broken = "not-a-gif".toByteArray()
        val failed = runCatching { SkiaGifDecoder.decode(broken) }.isFailure
        assertTrue(failed, "非 GIF 字节流必须抛错，由调用方画占位（SkiaAnimatedGif 里 runCatching 兜住）")
    }
}
