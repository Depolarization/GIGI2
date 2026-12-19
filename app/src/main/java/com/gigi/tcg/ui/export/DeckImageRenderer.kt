// 卡组导出渲染图（Android 侧；桌面 = shared/.../export/deck/DeckImage.kt）。
//
// 按官方卡组分享图（用户示例图 / 仓库 _official_deck_sample.jpg）的实测布局：
//   1. 画布 = 底图 PhotoBg 1200×1630，直通道复制；
//   2. 标题只有两行：「出战阵容」/「出战牌组」，30px、#84603D，共用「出战阵容」宽度并围绕内容中心 x=584；
//   3. 角色 3 槽 144×240（y=176，x=350/512/674）、行动 30 槽 96×160（x=251 起，y=519 起，步长 114/178）；
//   4. 有效卡：先 BICUBIC 缩到槽位，再用 LANCZOS 缩到内缩矩形（角色 8 / 行动 6），
//      套卡框（cid 以 "3300" 开头用异画框，否则普通框，192×330 用 LANCZOS 缩到槽位尺寸）；
//   5. 无效卡：占位图直接用 BICUBIC 缩放到槽位贴上，不加内边距、不套卡框；
//   6. 底部左侧 UID / 昵称（#E2E2D6，x=150）与右下角官方原神 logo；输出直通道 RGBA PNG。
//
// 像素级精度：缩放与 alpha 合成走 shared 的 DeckImageSoftware（复刻 Pillow 13 的预乘两趟重采样与
// alpha_composite），不再让 Canvas/Bitmap 双线性滤镜参与卡面/卡框合成；卡图优先从 Coil 磁盘缓存读原始 PNG
// 字节直解，保留 alpha=0 像素的直通道 RGB 以免重采样时出现透明边色差。
package com.gigi.tcg.ui.export

import android.content.Context
import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.net.Uri
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.network.HttpException
import coil3.request.ErrorResult
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.toBitmap
import com.gigi.tcg.R
import com.gigi.tcg.di.AndroidUiPrefsPort
import com.gigi.tcg.platform.GigiLog
import com.gigi.tcg.platform.Platform
import com.gigi.tcg.ui.dialogs.cardcover.CardImageSaver
import com.gigi.tcg.ui.export.font.FontChoice
import com.gigi.tcg.ui.export.font.LocalFontRecord
import com.gigi.tcg.ui.export.font.localFontRecordFor
import com.gigi.tcg.ui.dialogs.cardcover.exportDateText
import com.gigi.tcg.ui.dialogs.cardcover.exportDirName
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okio.Buffer

/** 一次导出的落盘结果 */
data class DeckExportOutcome(val succeeded: Boolean, val uri: Uri?, val error: String? = null)

/** 官方素材（直通道 RGBA：底图 1200×1630 / 占位 280×480 / 普通+异画框 192×330 / 右下 logo 219×170） */
fun loadDeckExportAssets(resources: Resources): DeckRgbaAssets {
    val normal = requirePngResource(resources, R.drawable.v38_deck_frame_normal, "v38_deck_frame_normal")
    // 金/钻框加载不到回落普通框，不抛异常（报告 §6.5）
    val gold = runCatching {
        requirePngResource(resources, R.drawable.v38_deck_frame_gold, "v38_deck_frame_gold")
    }.getOrDefault(normal)
    val diamond = runCatching {
        requirePngResource(resources, R.drawable.v38_deck_frame_diamond, "v38_deck_frame_diamond")
    }.getOrDefault(normal)
    return DeckRgbaAssets(
        background = requirePngResource(resources, R.drawable.v38_deck_bg, "v38_deck_bg"),
        placeholder = requirePngResource(resources, R.drawable.v38_deck_placeholder, "v38_deck_placeholder"),
        frameNormal = normal,
        frameEsoteric = requirePngResource(resources, R.drawable.v38_deck_frame_esoteric, "v38_deck_frame_esoteric"),
        frameGold = gold,
        frameDiamond = diamond,
        logo = requirePngResource(resources, R.drawable.v38_deck_logo, "v38_deck_logo"),
    )
}

private fun requirePngResource(resources: Resources, resId: Int, name: String): DeckRgbaImage {
    val bytes = try {
        resources.openRawResource(resId).use { it.readBytes() }
    } catch (e: Exception) {
        throw IllegalStateException("缺少卡组图素材：$name", e)
    }
    return try {
        DeckPngCodec.decode(bytes)
    } catch (e: Exception) {
        throw IllegalStateException("卡组图素材解码失败：$name", e)
    }
}

/**
 * 从私有目录加载字体文件；文件缺失或加载失败回落系统字体并记日志，不中断导出。
 * 不做任何缺字预检；系统字体（prefs=system）直接回落。本地字体加载 `local/` 私有副本，
 * 单文件同时用于标题与页脚；失败回落系统。
 */
private fun loadTypeface(
    role: String,
    choice: FontChoice,
    localRecord: LocalFontRecord?,
): Typeface? = when (choice) {
    FontChoice.NotoSansCjkSc -> runCatching {
        val file = Platform.env.dataDir.resolve("fonts")
            .resolve(if (role == "bold") "bold.otf" else "regular.otf").toFile()
        if (!file.exists()) return@runCatching null
        Typeface.createFromFile(file)
    }.onFailure { GigiLog.w(TAG, "字体 $role 加载失败回落系统字体：${it.message}", it) }.getOrNull()
    is FontChoice.Local -> runCatching {
        val record = localRecord ?: return@runCatching null
        val file = Platform.env.dataDir.resolve("fonts").resolve("local").resolve(record.file).toFile()
        if (!file.exists()) return@runCatching null
        Typeface.createFromFile(file)
    }.onFailure { GigiLog.w(TAG, "本地字体 $role 加载失败回落系统字体：${it.message}", it) }.getOrNull()
    FontChoice.System -> null
}

/**
 * 用系统字体绘制两行标题与底部 UID/昵称到透明位图，再取 alpha 作为蒙版（颜色统一在软件合成器里混合）。
 * 字体本身允许与官方原字体不同；位置/字号/中心 x 按官方分享图实测坐标。
 */
private fun createTextMasks(
    spec: DeckImageSpec,
    layout: DeckImageLayout,
    fontChoice: FontChoice,
    localRecord: LocalFontRecord?,
): Pair<DeckRgbaImage, DeckRgbaImage?> {
    val width = layout.widthPx
    val height = layout.heightPx
    val titleTypeface = loadTypeface("bold", fontChoice, localRecord)
    val footerTypeface = loadTypeface("regular", fontChoice, localRecord)
    val titleBitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val titleMask = try {
        val canvas = Canvas(titleBitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = layout.sectionTitleTextPx.toFloat()
            // 标题用 Bold 字体文件；不做伪粗体（isFakeBoldText=false），加载失败回落系统粗体
            typeface = titleTypeface ?: Typeface.DEFAULT_BOLD
            isFakeBoldText = false
            textAlign = Paint.Align.LEFT
        }
        // 系统字体与桌面 Skia 字体的 ascent/字宽略有差异，按官方样本实测微调 1px 水平与 2px 垂直。
        val titleX = deckContentCenterX(width) - paint.measureText(spec.roleLabel) / 2f - 1f
        val titleYOffset = 2f
        canvas.drawText(spec.roleLabel, titleX, layout.roleLabelTopPx - paint.ascent() + titleYOffset, paint)
        canvas.drawText(spec.actionLabel, titleX, layout.actionLabelTopPx - paint.ascent() + titleYOffset, paint)
        val pixels = IntArray(width * height)
        titleBitmap.getPixels(pixels, 0, width, 0, 0, width, height)
        DeckRgbaImage(width, height, pixels)
    } finally {
        titleBitmap.recycle()
    }

    val lines = deckFooterLines(spec.authorText, spec.uid)
    if (lines.isEmpty()) return titleMask to null
    val footerBitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val footerMask = try {
        val canvas = Canvas(footerBitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            // 页脚用 Regular 字体文件；不做伪粗体，加载失败回落系统常规体
            typeface = footerTypeface ?: Typeface.DEFAULT
            isFakeBoldText = false
            textAlign = Paint.Align.LEFT
        }
        val uidLine = lines.firstOrNull { it.startsWith("UID:") }
        if (uidLine != null) {
            paint.textSize = DECK_FOOTER_UID_TEXT_PX.toFloat()
            canvas.drawText(uidLine, DECK_FOOTER_LEFT_PX.toFloat(), DECK_FOOTER_UID_TOP_PX - paint.ascent(), paint)
        }
        val nameLine = lines.lastOrNull()?.takeIf { it != uidLine }
        if (nameLine != null) {
            paint.textSize = DECK_FOOTER_NAME_TEXT_PX.toFloat()
            canvas.drawText(nameLine, DECK_FOOTER_LEFT_PX.toFloat(), DECK_FOOTER_NAME_TOP_PX - paint.ascent(), paint)
        }
        val pixels = IntArray(width * height)
        footerBitmap.getPixels(pixels, 0, width, 0, 0, width, height)
        DeckRgbaImage(width, height, pixels)
    } finally {
        footerBitmap.recycle()
    }
    return titleMask to footerMask
}

private const val TAG = "GIGI.DeckImageRenderer"

/**
 * 一次导出的完整会话：prepare 拉一次卡图（按 URL 去重）与官方素材，render() 软件合成整张图并缓存，
 * save() 输出直通道 PNG 字节落盘。
 */
class AndroidDeckExportSession internal constructor(
    private val appContext: Context,
    private val spec: DeckImageSpec,
    private val layout: DeckImageLayout,
    private val roleImages: List<DeckRgbaImage?>,
    private val actionImages: List<DeckRgbaImage?>,
    private val assets: DeckRgbaAssets,
    private val uid: String?,
    private val deckLabel: String,
    private val fontChoice: FontChoice = FontChoice.System,
) : DeckExportSession {
    private val lock = Any()
    private var renderedImage: DeckRgbaImage? = null
    private var previewBitmap: Bitmap? = null
    private var renderedPng: ByteArray? = null
    private var closed = false

    internal suspend fun renderRgba(): DeckRgbaImage = withContext(Dispatchers.Default) {
        synchronized(lock) {
            renderedImage?.let { return@withContext it }
        }
        val localRecord = (fontChoice as? FontChoice.Local)?.let {
            AndroidUiPrefsPort(appContext).localFontRecordFor(it.id)
        }
        val (titleMask, footerMask) = createTextMasks(spec, layout, fontChoice, localRecord)
        val result = renderDeckRgba(spec, layout, assets, roleImages, actionImages, titleMask, footerMask)
        synchronized(lock) {
            if (closed) throw IOException("导出会话已关闭")
            renderedImage = result.image
            result.image
        }
    }

    override suspend fun render(): ImageBitmap {
        val image = renderRgba()
        val bitmap = synchronized(lock) {
            previewBitmap?.takeIf { !it.isRecycled }
                ?: Bitmap.createBitmap(image.pixels, image.width, image.height, Bitmap.Config.ARGB_8888)
                    .also { previewBitmap = it }
        }
        return bitmap.asImageBitmap()
    }

    override suspend fun save(): DeckSaveResult = withContext(Dispatchers.IO) {
        try {
            val image = renderRgba()
            val png = synchronized(lock) { renderedPng } ?: try {
                DeckPngCodec.encode(image).also { encoded ->
                    synchronized(lock) { if (!closed) renderedPng = encoded }
                }
            } catch (e: OutOfMemoryError) {
                throw IOException("卡组图编码内存不足", e)
            }
            val uri = CardImageSaver(appContext).saveEncodedImage(
                bytes = png,
                baseName = deckExportBaseName(deckLabel, spec.title, exportDateText()),
                extension = "png",
                mimeType = "image/png",
                subDir = exportDirName(EXPORT_DIR_DECK),
                accountUid = uid?.takeIf { it.isNotBlank() },
            )
            DeckSaveResult.Saved(
                message = deckExportFeedback(succeeded = true, error = null),
                uris = listOfNotNull(uri?.toString()),
            )
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (e: Exception) {
            DeckSaveResult.Failed(deckExportFeedback(succeeded = false, error = e.message))
        } catch (e: OutOfMemoryError) {
            DeckSaveResult.Failed(deckExportFeedback(succeeded = false, error = e.message))
        }
    }

    override fun close() {
        synchronized(lock) {
            if (closed) return
            closed = true
            previewBitmap?.takeIf { !it.isRecycled }?.recycle()
            previewBitmap = null
            renderedImage = null
            renderedPng = null
        }
    }
}

/** 准备一次会话（拉卡图 + 解码官方素材），全程在后台线程 */
suspend fun prepareAndroidDeckExport(
    appContext: Context,
    spec: DeckImageSpec,
    uid: String? = null,
    deckLabel: String = "卡组",
    fontChoice: FontChoice = FontChoice.System,
): AndroidDeckExportSession = withContext(Dispatchers.Default) {
    // 导出会话 prepare() 读一次两项导出样式（唯一读取封装）：行动牌槽位 / 角色牌槽位分别盖档
    val prefs = AndroidUiPrefsPort(appContext)
    val styledSpec = spec.withFrameStyles(
        actionStyle = prefs.frameStyleActionExport(),
        characterStyle = prefs.frameStyleCharacterExport(),
    )
    val layout = computeDeckImageLayout(styledSpec, paintTextMeasurer())
    val roleImages = fetchDeckCardImages(appContext, styledSpec.roleCards)
    val actionImages = fetchDeckCardImages(appContext, styledSpec.actionCards)
    val assets = loadDeckExportAssets(appContext.resources)
    AndroidDeckExportSession(
        appContext, styledSpec, layout, roleImages, actionImages, assets, uid, deckLabel, fontChoice,
    )
}

/**
 * 拉一组卡图（按候选 URL 去重，避免同种卡重复下载/解码）。
 *
 * 真机取证口径：复现的占位背图根因是导出快照时卡牌目录尚未解析进 deck、卡面 URL 为空（日志 `空URL=30/33`）；
 * 全程未观测到卡图拉取的 4xx/5xx/超时/Coil 异常，接口请求均 HTTP 200。下列 ①②③ 属防御性加固，
 * 尚未针对一次真实冷 HTTP 失败得到真机验证：
 *  ① 有界并发：[DECK_IMAGE_FETCH_MAX_CONCURRENCY] 路 Semaphore，避免全并发压连接池 / DNS；
 *  ② 失败重试：超时 / 5xx / 429 / 连接错误按指数退避重试 [DECK_IMAGE_FETCH_MAX_ATTEMPTS] 次；4xx 不重试；
 *  ③ URL 回退：原图直链失败回退缩略串（原始带缩放参数 URL），而不是直接占位；全失败才占位并写日志，
 *     不抛异常、不阻塞导出，Snackbar 仍走成功。
 */
private suspend fun fetchDeckCardImages(context: Context, faces: List<DeckCardFace>): List<DeckRgbaImage?> =
    coroutineScope {
        val semaphore = Semaphore(DECK_IMAGE_FETCH_MAX_CONCURRENCY)
        val nonNullCount = faces.count { !it.imageUrl.isNullOrBlank() }
        GigiLog.i(
            TAG,
            "导出取图开始 faces=${faces.size} 含URL=$nonNullCount 空URL=${faces.size - nonNullCount}",
        )
        // 候选顺序 [原图, 缩略]；跨卡按 URL 去重
        val uniqueCandidates = faces.flatMap { deckImageUrlCandidates(it.imageUrl) }.distinct()
        val loaded = uniqueCandidates
            .associateWith { url ->
                async(Dispatchers.IO) { semaphore.withPermit { fetchCandidateWithRetry(context, url) } }
            }
            .mapValues { (_, deferred) -> deferred.await() }
        faces.map { face ->
            deckImageUrlCandidates(face.imageUrl).firstNotNullOfOrNull { loaded[it] }
        }
    }

/** 单个候选 URL 取图：首发 + 退避重试；分类不重试或重试用尽后记录失败并返回 null。 */
private suspend fun fetchCandidateWithRetry(context: Context, url: String): DeckRgbaImage? {
    repeat(DECK_IMAGE_FETCH_MAX_ATTEMPTS) { attempt ->
        val outcome = runCatching { decodeCardImageOnce(context, url) }
        outcome.getOrNull()?.let { return it }
        val failure = outcome.exceptionOrNull()
        if (failure is CancellationException) throw failure
        val retryable = failure?.let { classifyDeckImageFailure(it) } ?: false
        if (!retryable || attempt == DECK_IMAGE_FETCH_MAX_ATTEMPTS - 1) {
            logCardImageFailure(url, failure)
            return null
        }
        logCardImageRetry(url, attempt + 1, failure)
        delay(deckImageBackoffMillis(attempt + 1))
    }
    return null
}

/** 单次 Coil 取图 + 解码；非成功结果抛 [DeckImageFetchException]（带原始 cause），解码失败回落 null。 */
private suspend fun decodeCardImageOnce(context: Context, url: String): DeckRgbaImage? {
    val loader: ImageLoader = SingletonImageLoader.get(context)
    val result = loader.execute(ImageRequest.Builder(context).data(url).build())
    if (result !is SuccessResult) {
        throw DeckImageFetchException("Coil 非成功结果：${result::class.simpleName}", (result as? ErrorResult)?.throwable)
    }
    // 优先读 Coil 磁盘缓存里的原始 PNG 字节：直通道解码保留 alpha=0 像素 RGB，与 Pillow 输入完全一致
    val rawBytes = readDiskCacheBytes(loader, result.diskCacheKey)
    if (rawBytes != null) {
        runCatching { DeckPngCodec.decode(rawBytes) }.getOrNull()?.let { return it }
    }
    return result.image.toBitmap().toDeckRgbaImageOrNull()
}

/** 失败分类：4xx 不重试；其余（超时 / 连接错误 / 5xx / 429 / 网络层异常）可重试。取消异常向上抛。 */
private fun classifyDeckImageFailure(t: Throwable): Boolean {
    var current: Throwable? = t
    while (current != null) {
        when (current) {
            is CancellationException -> return false
            is HttpException -> return classifyDeckImageHttpCode(current.response.code) == DeckImageHttpRetry.Retryable
            is IOException -> return true
        }
        current = current.cause
    }
    return false
}

/** 导出取图失败诊断日志：结果类型 / HTTP 码 / host / 完整 URL。只记录不抛异常，不阻塞导出流程。 */
private fun logCardImageFailure(url: String, throwable: Throwable?) {
    val host = runCatching { java.net.URL(url).host }.getOrNull() ?: "<bad-url>"
    val code = (throwable as? HttpException)?.response?.code
    GigiLog.w(
        TAG,
        "导出卡图取图失败 host=$host http=${code ?: "-"} " +
            "type=${throwable?.let { it::class.simpleName } ?: "ErrorResult"} url=$url",
        throwable,
    )
}

/** 退避重试前的诊断日志（第 retryAttempt 次重试，1-based）。 */
private fun logCardImageRetry(url: String, retryAttempt: Int, throwable: Throwable?) {
    val host = runCatching { java.net.URL(url).host }.getOrNull() ?: "<bad-url>"
    val code = (throwable as? HttpException)?.response?.code
    GigiLog.i(
        TAG,
        "导出卡图取图重试#$retryAttempt host=$host http=${code ?: "-"} " +
            "type=${throwable?.let { it::class.simpleName } ?: "-"} url=$url",
        throwable,
    )
}

/** Coil 非成功结果包装：保留原始异常 cause，便于分类与日志。 */
private class DeckImageFetchException(message: String, cause: Throwable?) : RuntimeException(message, cause)

private fun readDiskCacheBytes(loader: ImageLoader, key: String?): ByteArray? {
    if (key.isNullOrEmpty()) return null
    return runCatching {
        val disk = loader.diskCache ?: return@runCatching null
        val snapshot = disk.openSnapshot(key) ?: return@runCatching null
        try {
            val source = disk.fileSystem.source(snapshot.data)
            try {
                val buffer = okio.Buffer()
                buffer.writeAll(source)
                buffer.readByteArray()
            } finally {
                source.close()
            }
        } finally {
            snapshot.close()
        }
    }.getOrNull()
}

/** 兜底：拿不到原始字节时从 Bitmap 取直通道 ARGB（getPixels 返回非预乘色） */
private fun Bitmap.toDeckRgbaImageOrNull(): DeckRgbaImage? {
    if (isRecycled || width <= 0 || height <= 0) return null
    val software = if (config == Bitmap.Config.HARDWARE) {
        runCatching { copy(Bitmap.Config.ARGB_8888, false) }.getOrNull() ?: return null
    } else {
        this
    }
    try {
        if (software.isRecycled || software.width <= 0 || software.height <= 0) return null
        val w = software.width
        val h = software.height
        val pixels = IntArray(w * h)
        software.getPixels(pixels, 0, w, 0, 0, w, h)
        return DeckRgbaImage(w, h, pixels)
    } catch (_: Throwable) {
        return null
    } finally {
        if (software !== this && !software.isRecycled) software.recycle()
    }
}