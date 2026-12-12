// 动图（GIF）解码与播放（P0-D 起的桌面实现；P2-3 收进 AppImage 单栈）。
//
// 🔴 为什么不用 Coil 的 gif 解码器：`io.coil-kt.coil3:coil-gif` 至今（3.2.0/3.3.0/3.5.0/3.6.0/3.7.0
//    实测 Maven Central 的 .module）只发布 Android aar，**没有任何 jvm/desktop variant**，
//    桌面 JVM 上没有实现 ⇒ 静态图走 Coil 3、GIF 必须走 Skia Codec（skiko 自带）：
//    `Codec.makeFromData` → 逐帧 `readPixels` → `Image.makeFromBitmap`。
//    P2-3 探针（.task/progress/P2-3.md）记录了逐版本核查结论，J1 允许该平台能力偏离。
// 网络栈：HTTP 复用壳根同一个 OkHttpClient（DesktopAppRoot → LocalDesktopHttp），不另起连接池。
// 内存：帧序列按 URL 做 LRU（8 条），一屏图鉴最多同时可见十几张，超出就淘汰最早的。

package com.gigi.tcg.ui.components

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
import androidx.compose.runtime.staticCompositionLocalOf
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

/** 桌面 HTTP 通道（壳根 DesktopAppRoot 提供容器里的那一个 OkHttpClient） */
val LocalDesktopHttp = staticCompositionLocalOf<OkHttpClient> {
    error("LocalDesktopHttp 未提供：桌面侧见 DesktopAppRoot（P2-3）")
}

/** 该 model 是否要走 Skia GIF 播放器（只有 URL 字符串能判；Coil3 ImageRequest 交给 Coil） */
fun isAnimatedImageUrl(model: Any?): Boolean {
    val url = model as? String ?: return false
    val path = url.substringBefore('?').substringBefore('#')
    return path.endsWith(".gif", ignoreCase = true)
}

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
 *
 * 🔴 必须**同一张 Bitmap 累积**（P2-3 实测修正）：`readPixels(target, i, i-1)` 只把第 i 帧
 *    叠加到 target **当前**内容上，若每帧都新建空 Bitmap，第 2 帧起就只有「本帧差分区域」，
 *    其余区域全透明 ⇒ 播放时卡面像撒了一层雪花（P2-3 探针对拍：新建式透明像素未知、
 *    累积式 0.000，见 .task/evidence/P2-3/probe.log）。每帧再用 `Image.makeFromBitmap`
 *    取一份快照（Skia 会拷贝像素），后续覆盖不影响已取出的帧。
 */
object SkiaGifDecoder {

    /** 帧时长下限：GIF 里 duration=0 的帧在浏览器里按 100ms 处理，这里统一压到 20ms 防忙等 */
    const val MIN_FRAME_MS = 20

    /** 无限循环（GIF 官方语义：loopCount 缺省或 0 都表示一直播） */
    const val INFINITE_LOOP = 0

    fun decode(bytes: ByteArray): List<GifFrame> {
        val codec = Codec.makeFromData(Data.makeFromBytes(bytes))
        val width = codec.imageInfo.width
        val height = codec.imageInfo.height
        val count = codec.frameCount.coerceAtLeast(1)
        val frames = ArrayList<GifFrame>(count)
        // 累积画布：整段解码复用这一张（差分帧要叠在前一帧上）
        val canvasBitmap = Bitmap().apply { allocN32Pixels(width, height) }
        for (index in 0 until count) {
            codec.readPixels(canvasBitmap, index, if (index == 0) -1 else index - 1)
            val raw = runCatching { codec.getFrameInfo(index).duration }.getOrDefault(0)
            frames += GifFrame(
                image = SkiaImage.makeFromBitmap(canvasBitmap),
                durationMs = raw.coerceAtLeast(MIN_FRAME_MS),
                width = width,
                height = height,
            )
        }
        return frames
    }
}

/** 帧序列的 URL → 帧表 LRU（最多 8 张 gif + 96MB 像素预算），同步访问 */
object GifFrameCache {

    const val MAX_ENTRIES = 8

    /**
     * 像素预算：官方卡面 GIF 多为 318×542×31~35 帧 ≈ 21~24MB/张，
     * 只按条数封顶 8 条会到 190MB（30 秒连续滚动就可能 OOM）。超预算时**先淘汰最旧**，
     * 至少留 1 条（否则正在看的那张会立刻被踢掉又重新下载）。
     */
    const val MAX_BYTES: Long = 96L * 1024 * 1024

    private val cache = HashMap<String, List<GifFrame>>()
    private val sizes = HashMap<String, Long>()

    /** 最近使用顺序（尾部最新）；显式淘汰，不用 LinkedHashMap 匿名子类（Kotlin IR 对其泛型重写有 stub 缺陷） */
    private val order = ArrayDeque<String>()

    /** 一份帧表的估算像素占用（N32 = 4 字节/像素） */
    fun estimateBytes(frames: List<GifFrame>): Long =
        if (frames.isEmpty()) 0L else frames.size.toLong() * frames[0].width * frames[0].height * 4L

    fun get(url: String): List<GifFrame>? = synchronized(cache) {
        val hit = cache[url]
        if (hit != null) {
            order.remove(url)
            order.addLast(url)
        }
        hit
    }

    fun put(url: String, frames: List<GifFrame>, bytes: Long = estimateBytes(frames)) {
        synchronized(cache) {
            cache[url] = frames
            sizes[url] = bytes
            order.remove(url)
            order.addLast(url)
            while ((order.size > MAX_ENTRIES || totalBytes() > MAX_BYTES) && order.size > 1) {
                val evicted = order.removeFirst()
                cache.remove(evicted)
                sizes.remove(evicted)
            }
        }
    }

    /** 当前缓存条目数（单测用） */
    fun size(): Int = synchronized(cache) { cache.size }

    /** 当前缓存像素占用估算（单测用） */
    fun totalBytes(): Long = synchronized(cache) { sizes.values.sum() }

    /** 清空（单测用） */
    fun clear() {
        synchronized(cache) {
            cache.clear()
            sizes.clear()
            order.clear()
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
 * 解码失败/未就绪画占位块（[RemoteImagePhase.Loading] / [RemoteImagePhase.Error] 由 [onPhase] 上报，
 * 共享壳据此画 shimmer / 失败图标），绝不抛给 Compose（一张坏图不能带崩整页）。
 */
@Composable
fun SkiaAnimatedGif(
    url: String,
    http: OkHttpClient,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Fit,
    onPhase: (RemoteImagePhase) -> Unit = {},
) {
    val frames by produceState<List<GifFrame>?>(initialValue = GifFrameCache.get(url), key1 = url) {
        if (value == null) {
            value = withContext(Dispatchers.IO) { runCatching { GifFrameCache.load(url, http) }.getOrNull() }
        }
    }

    val list = frames
    LaunchedEffect(frames) {
        onPhase(if (frames == null) RemoteImagePhase.Loading else if (frames!!.isEmpty()) RemoteImagePhase.Error else RemoteImagePhase.Success)
    }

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
    Image(bitmap = bitmap, contentDescription = null, modifier = modifier, contentScale = contentScale)
}
