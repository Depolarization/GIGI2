// 动图（GIF）解码与播放（P0-D）。
//
// 🔴 为什么不用 Coil 的 gif 解码器：Coil 3.2.0 的 `coil-gif` 只有 Android aar，桌面 JVM 没有实现，
//    拖动图进来只会一直走 error/占位。桌面侧唯一稳的路径是 Skia 的 Codec（skiko 自带）：
//    `Codec.makeFromData` → 逐帧 `readPixels` → `Image.makeFromBitmap`。
// 内存：帧序列按 URL 做 LRU（8 条），一屏图鉴最多同时可见十几张，超出就淘汰最早的。

package com.gigi.tcg.ui.p0

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.layout.ContentScale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.Codec
import org.jetbrains.skia.Data
import org.jetbrains.skia.Image as SkiaImage

/** 一帧：已解码的 Skia 图 + 该帧停留时长（毫秒，已套下限） */
data class GifFrame(
    val image: SkiaImage,
    val durationMs: Int,
    val width: Int,
    val height: Int,
)

/**
 * 纯解码器（无 Compose 依赖，desktopTest 可直接驱动）。
 * GIF 帧是**差分**的：`readPixels(bitmap, i, i-1)` 表示"在第 i-1 帧的基础上叠加第 i 帧"，
 * 首帧用 -1。直接读第 i 帧而不给前一帧会得到半透明残帧。
 */
object SkiaGifDecoder {

    /** 帧时长下限：GIF 里 duration=0 的帧在浏览器里按 100ms 处理，这里统一压到 20ms 防忙等 */
    const val MIN_FRAME_MS = 20

    fun decode(bytes: ByteArray): List<GifFrame> {
        val codec = Codec.makeFromData(Data.makeFromBytes(bytes))
        val width = codec.imageInfo.width
        val height = codec.imageInfo.height
        val count = codec.frameCount.coerceAtLeast(1)
        val frames = ArrayList<GifFrame>(count)
        for (index in 0 until count) {
            val bitmap = Bitmap().apply { allocN32Pixels(width, height) }
            codec.readPixels(bitmap, index, if (index == 0) -1 else index - 1)
            val raw = runCatching { codec.getFrameInfo(index).duration }.getOrDefault(0)
            frames += GifFrame(
                image = SkiaImage.makeFromBitmap(bitmap),
                durationMs = raw.coerceAtLeast(MIN_FRAME_MS),
                width = width,
                height = height,
            )
        }
        return frames
    }
}

/** 帧序列的 URL → 帧表 LRU（最多 8 张 gif），同步访问 */
object GifFrameCache {

    private const val MAX_ENTRIES = 8

    private val cache = HashMap<String, List<GifFrame>>()

    /** 最近使用顺序（尾部最新）；显式淘汰，不用 LinkedHashMap 匿名子类（Kotlin IR 对其泛型重写有 stub 缺陷） */
    private val order = ArrayDeque<String>()

    fun get(url: String): List<GifFrame>? = synchronized(cache) {
        val hit = cache[url]
        if (hit != null) {
            order.remove(url)
            order.addLast(url)
        }
        hit
    }

    fun put(url: String, frames: List<GifFrame>) {
        synchronized(cache) {
            cache[url] = frames
            order.remove(url)
            order.addLast(url)
            while (order.size > MAX_ENTRIES) {
                cache.remove(order.removeFirst())
            }
        }
    }

    /** 拉取 + 解码 + 入缓存；失败返回空列表（调用方画占位） */
    fun load(url: String, http: OkHttpClient): List<GifFrame> {
        get(url)?.let { return it }
        val bytes = http.newCall(Request.Builder().url(url).build()).execute().use { response ->
            if (!response.isSuccessful) error("HTTP ${response.code}")
            response.body?.bytes() ?: error("响应为空")
        }
        val frames = SkiaGifDecoder.decode(bytes)
        put(url, frames)
        return frames
    }
}

/**
 * 自绘 GIF 播放器：解码在 IO 线程，按每帧 duration 循环切换。
 * 解码失败/未就绪画深灰占位块，绝不抛给 Compose（一张坏图不能带崩整页）。
 */
@Composable
fun SkiaAnimatedGif(
    url: String,
    http: OkHttpClient,
    modifier: Modifier = Modifier,
) {
    val frames by produceState<List<GifFrame>?>(initialValue = GifFrameCache.get(url), key1 = url) {
        if (value == null) {
            value = withContext(Dispatchers.IO) { runCatching { GifFrameCache.load(url, http) }.getOrNull() }
        }
    }

    val list = frames
    if (list.isNullOrEmpty()) {
        Box(modifier.background(Color(0xFF2A2A2A)))
        return
    }

    var index by remember(url) { mutableStateOf(0) }
    LaunchedEffect(list) {
        if (list.size <= 1) return@LaunchedEffect
        while (true) {
            val current = list[index % list.size]
            delay(current.durationMs.toLong().coerceAtLeast(SkiaGifDecoder.MIN_FRAME_MS.toLong()))
            index = (index + 1) % list.size
        }
    }
    val bitmap = remember(index, list) { list[index % list.size].image.toComposeImageBitmap() }
    Image(bitmap = bitmap, contentDescription = null, modifier = modifier, contentScale = ContentScale.Fit)
}
