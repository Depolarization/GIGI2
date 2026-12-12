// P2-3：桌面 GIF 通道的常量 / 路由 / LRU / Coil3 装配回归锁。
//
// 覆盖点（与探针对应）：
// - `isAnimatedImageUrl` 只认 URL 字符串（大小写、query、fragment），Coil3 的 ImageRequest 不进 GIF 分支；
// - 帧时长下限 20ms、无限循环常量 0（防「手改常量让某张快 gif 变忙等」）；
// - GifFrameCache 8 条 LRU，超限淘汰最早一条；
// - Coil3 ImageLoader 能在 JVM 上用 OkHttp fetcher 装配起来（单栈启动不崩）。
package com.gigi.tcg.ui.components

import coil3.ImageLoader
import coil3.PlatformContext
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import java.util.Base64
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import okhttp3.OkHttpClient
import org.jetbrains.skia.Image

class GifAnimationTest {

    private val onePixelGif: ByteArray =
        Base64.getDecoder().decode("R0lGODlhAQABAIAAAAAAAP///yH5BAEAAAAALAAAAAABAAEAAAIBRAA7")

    @Test
    fun gifUrlRoutingIsUrlOnlyAndCaseInsensitive() {
        assertTrue(isAnimatedImageUrl("https://a/b/card.gif"))
        assertTrue(isAnimatedImageUrl("https://a/b/card.GIF"))
        assertTrue(isAnimatedImageUrl("https://a/b/card.gif?x=1#frag"))
        assertFalse(isAnimatedImageUrl("https://a/b/card.png"))
        assertFalse(isAnimatedImageUrl("https://a/b/card.gifp"))
        assertFalse(isAnimatedImageUrl(null))
        assertFalse(isAnimatedImageUrl(42))
    }

    @Test
    fun frameConstantLocksAreIntact() {
        assertEquals(20, SkiaGifDecoder.MIN_FRAME_MS, "帧时长下限必须 20ms（防 duration=0 忙等）")
        assertEquals(0, SkiaGifDecoder.INFINITE_LOOP, "GIF 无限循环常量必须是 0")
    }

    @Test
    fun decoderReportsFrameCountAndDurationFloor() {
        val frames = SkiaGifDecoder.decode(onePixelGif)
        assertEquals(1, frames.size, "1×1 单帧 GIF 必须解出 1 帧")
        assertTrue(frames[0].durationMs >= SkiaGifDecoder.MIN_FRAME_MS)
        assertEquals(1, frames[0].width)
    }

    @Test
    fun frameCacheEvictsOldestBeyondCapacity() {
        GifFrameCache.clear()
        val frame = GifFrame(Image.makeFromEncoded(onePixelGif), 20, 1, 1)
        (1..GifFrameCache.MAX_ENTRIES + 1).forEach { GifFrameCache.put("u$it", listOf(frame)) }
        assertEquals(GifFrameCache.MAX_ENTRIES, GifFrameCache.size(), "缓存必须严格封顶 8 条")
        assertEquals(null, GifFrameCache.get("u1"), "最早一条必须被淘汰")
        assertNotNull(GifFrameCache.get("u${GifFrameCache.MAX_ENTRIES + 1}"))
        // 命中要刷新 LRU 顺序：再插一条，被访问过的 u2 必须留、未再访问的 u3 被淘汰
        GifFrameCache.get("u2")
        GifFrameCache.put("u99", listOf(frame))
        assertNotNull(GifFrameCache.get("u2"), "被访问过的条目必须留在缓存里")
        assertEquals(null, GifFrameCache.get("u3"), "未再访问的最早条目被淘汰")
        GifFrameCache.clear()
    }

    /** P2-3：像素预算（8 条×24MB 会到 190MB，30 秒滚动即 OOM） */
    @Test
    fun frameCacheRespectsByteBudget() {
        GifFrameCache.clear()
        val frame = GifFrame(Image.makeFromEncoded(onePixelGif), 20, 1, 1)
        val perEntry = GifFrameCache.MAX_BYTES / 2
        GifFrameCache.put("big1", listOf(frame), perEntry)
        GifFrameCache.put("big2", listOf(frame), perEntry)
        GifFrameCache.put("big3", listOf(frame), perEntry)
        assertTrue(GifFrameCache.totalBytes() <= GifFrameCache.MAX_BYTES, "总占用必须回落到预算内")
        assertNotNull(GifFrameCache.get("big3"), "最新一条必须留")
        assertEquals(null, GifFrameCache.get("big1"), "超预算时先淘汰最旧")
        assertEquals(96L * 1024 * 1024, GifFrameCache.MAX_BYTES)
        GifFrameCache.clear()
    }

    @Test
    fun decoderAccumulatesOnOneBitmap() {
        // 差分帧必须叠在同一张 Bitmap 上（P2-3 实测：每帧新建 ⇒ 第 2 帧起大面积透明，播放像撒雪花）。
        // 用源码文本锁：解码器里只允许出现一次 Bitmap() 分配。
        val src = java.io.File("src/desktopMain/kotlin/com/gigi/tcg/ui/components/SkiaAnimatedGif.kt").readText()
        val allocations = Regex("""(?<![A-Za-z])Bitmap\(\)""").findAll(src).count()
        assertEquals(1, allocations, "SkiaGifDecoder 只能分配一张累积 Bitmap（差分帧依赖前一帧内容）")
        assertTrue(src.contains("canvasBitmap"), "累积画布必须复用同一实例")
        assertTrue(src.contains("readPixels(canvasBitmap, index"), "每帧必须叠在累积画布上")
    }

    private fun transparentPixels(image: Image): Int {
        val bitmap = org.jetbrains.skia.Bitmap().apply { allocN32Pixels(image.width, image.height) }
        image.readPixels(bitmap)
        val bytes = bitmap.readPixels() ?: return -1
        var transparent = 0
        var i = 0
        while (i + 3 < bytes.size) {
            if (bytes[i + 3] == 0.toByte()) transparent++
            i += 4
        }
        return transparent
    }

    @Test
    fun coil3ImageLoaderBuildsWithoutCrash() {
        val loader = ImageLoader.Builder(PlatformContext.INSTANCE)
            .components { add(OkHttpNetworkFetcherFactory(callFactory = { OkHttpClient() })) }
            .build()
        assertNotNull(loader.components, "ImageLoader 必须装配出 components（单栈启动不崩）")
        loader.shutdown()
    }
}
