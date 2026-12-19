// 桌面卡组图导出真身（P2-2；现改为：点导出 → 直接 prepare/save 落盘，不渲染预览、不弹对话框）。
//
// 链路（与 Android 同结构，只把「Canvas + 相册」换成「Skia + 文件对话框」）：
//   DeckExportRequest → buildDeckImageSpec（:shared 同一份组装）→ computeDeckImageLayout(1200) →
//   Coil 并发取卡图（失败 ⇒ 空位 ⇒ 占位块）→ save 内 renderDeckImage（Skia）→
//   StatsPngExporter（同一个落盘器）→ 原子写 PNG → toast（带「打开所在文件夹」）。
//
// 🔴 文件名：`卡组_<卡组名>_yyyyMMdd_HHmm.png`（卡组名非法字符由 StatsExportFileNames 同一套规则清洗）。
// 🔴 Cancelled（用户取消保存对话框）= 没发生：不 toast、不回调。
// 🔴 页脚口径与 Android 一致：不画品牌行（footerBrandLine 保持默认空串）。

package com.gigi.tcg.ui.export

import androidx.compose.material3.SnackbarDuration
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.network.HttpException
import coil3.request.ErrorResult
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import com.gigi.tcg.export.deck.DeckRenderAssets
import com.gigi.tcg.export.deck.MAX_DECK_IMAGE_HEIGHT_PX
import com.gigi.tcg.export.deck.checkDeckRenderBudget
import com.gigi.tcg.export.deck.renderDeckImage
import com.gigi.tcg.export.stats.SkiaTextMeasurer
import com.gigi.tcg.data.cache.DesktopUiPrefsStore
import com.gigi.tcg.ui.export.font.FontChoice
import com.gigi.tcg.ui.export.font.LocalFontRecord
import com.gigi.tcg.ui.export.font.fontChoice
import com.gigi.tcg.ui.export.font.localFontRecordFor
import com.gigi.tcg.platform.GigiLog
import com.gigi.tcg.platform.Platform
import com.gigi.tcg.ui.components.LocalToast
import com.gigi.tcg.ui.components.LocalToastAction
import com.gigi.tcg.ui.dialogs.cardcover.exportDateText
import java.nio.file.Path
import java.nio.file.Paths
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.IOException
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.Codec
import org.jetbrains.skia.Data
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import org.jetbrains.skia.Surface

/** 卡组图文件名前缀（`卡组_<卡组名>_yyyyMMdd_HHmm.png`） */
const val DECK_EXPORT_NAME_PREFIX = "卡组"

/**
 * 桌面卡组导出器（宿主经 `LocalDeckExporter` 注入）。
 * `run` 直接走 prepare/save 落盘流程，不渲染预览、不弹对话框；保存结果经 [onResult] 回到页面。
 */
@Composable
fun rememberDesktopDeckExporter(
    request: DeckExportRequest,
    onResult: DeckExportFeedback,
): DeckExportActionUi {
    val toast = LocalToast.current
    val toastAction = LocalToastAction.current
    val platformContext: PlatformContext = coil3.compose.LocalPlatformContext.current
    val assets = remember { runCatching { DeckRenderAssets.load() }.getOrNull() }
    val measurer = remember { runCatching { SkiaTextMeasurer(bold = true) }.getOrNull() }
    val exporter = remember {
        StatsPngExporter(
            chooseTarget = ::awtChooseSaveTarget,
            dialogTitle = StatsPngExporter.DECK_SAVE_DIALOG_TITLE,
        )
    }
    val scope = rememberCoroutineScope()
    var exporting by remember { mutableStateOf(false) }

    val run: () -> Unit = remember(request.enabled, exporting) {
        {
            if (!request.enabled || exporting) return@remember
            exporting = true
            scope.launch {
                val platform = DesktopDeckExportPlatform(request, assets, measurer, exporter, platformContext)
                val session = try {
                    platform.prepare()
                } catch (cancel: CancellationException) {
                    exporting = false
                    throw cancel
                } catch (t: Throwable) {
                    exporting = false
                    val message = t.message ?: "导出失败"
                    toast(message)
                    onResult(message, emptyList())
                    return@launch
                }
                try {
                    when (val result = session.save()) {
                        is DeckSaveResult.Saved -> {
                            if (result.uris.isNotEmpty()) {
                                val folder = runCatching { Paths.get(result.uris.first()).parent }.getOrNull()
                                toastAction(result.message, OPEN_FOLDER_LABEL, SnackbarDuration.Long) {
                                    folder?.let { Platform.env.openPath(it) }
                                }
                            } else {
                                toast(result.message)
                            }
                            onResult(result.message, result.uris)
                        }
                        is DeckSaveResult.Failed -> {
                            toast(result.message)
                            onResult(result.message, emptyList())
                        }
                        DeckSaveResult.Cancelled -> Unit
                    }
                } finally {
                    session.close()
                    exporting = false
                }
            }
        }
    }

    return DeckExportActionUi(
        enabled = request.enabled,
        exporting = exporting,
        run = run,
    )
}

/** 桌面导出平台：prepare 只做一次（拉卡图 + 解码素材），之后按样式重复渲染命中缓存 */
class DesktopDeckExportPlatform(
    private val request: DeckExportRequest,
    private val assets: DeckRenderAssets?,
    private val measurer: SkiaTextMeasurer?,
    private val exporter: StatsPngExporter,
    private val platformContext: PlatformContext,
) : DeckExportPlatform {
    override suspend fun prepare(): DeckExportSession {
        if (assets == null || measurer == null) {
            throw IllegalStateException("本机缺少卡组图资源或中文字体")
        }
        val spec = buildDeckImageSpec(
            deck = request.deck,
            deckTitle = request.deckTitle,
            nickname = request.nickname,
            uid = request.uid,
            dateText = exportDateText(),
            footerTitleLines = request.footerTitleLines,
            texts = DeckExportTexts.Chinese,
        )
        // 导出会话 prepare() 读一次两项导出样式（唯一读取封装）：行动牌槽位 / 角色牌槽位分别盖档
        val prefs = DesktopUiPrefsStore(Platform.env.dataDir)
        val styledSpec = spec.withFrameStyles(
            actionStyle = prefs.frameStyleActionExport(),
            characterStyle = prefs.frameStyleCharacterExport(),
        )
        val fontChoice = prefs.fontChoice()
        val localRecord = (fontChoice as? FontChoice.Local)?.let { prefs.localFontRecordFor(it.id) }
        val layout = computeDeckImageLayout(styledSpec, measurer)
        checkDeckRenderBudget(layout.widthPx, layout.heightPx)
        if (layout.heightPx > MAX_DECK_IMAGE_HEIGHT_PX) {
            throw IllegalStateException("卡组图尺寸超过桌面单图上限")
        }
        val (roleImages, actionImages) = withContext(Dispatchers.IO) {
            val roles = loadDeckImages(platformContext, styledSpec.roleCards.map { it.imageUrl })
            val actions = loadDeckImages(platformContext, styledSpec.actionCards.map { it.imageUrl })
            roles to actions
        }
        return DesktopDeckExportSession(styledSpec, layout, assets, roleImages, actionImages, exporter, request.deckTitle, fontChoice, localRecord)
    }
}

private class DesktopDeckExportSession(
    private val spec: DeckImageSpec,
    private val layout: DeckImageLayout,
    private val assets: DeckRenderAssets,
    private val roleImages: List<DeckRgbaImage?>,
    private val actionImages: List<DeckRgbaImage?>,
    private val exporter: StatsPngExporter,
    private val deckTitle: String,
    private val fontChoice: com.gigi.tcg.ui.export.font.FontChoice = com.gigi.tcg.ui.export.font.FontChoice.System,
    private val localRecord: LocalFontRecord? = null,
) : DeckExportSession {
    private var rendered: ImageBitmap? = null
    private var renderedPng: ByteArray? = null
    private var closed = false

    private suspend fun renderInternal(): Pair<ImageBitmap, ByteArray> = withContext(Dispatchers.Default) {
        synchronized(renderedLock) {
            if (rendered != null && renderedPng != null) return@withContext rendered!! to renderedPng!!
        }
        val (png, _) = renderDeckImage(spec, layout, assets, roleImages, actionImages, fontChoice, localRecord)
        val image = Image.makeFromEncoded(png)
        val compose = image.toComposeImageBitmap()
        synchronized(renderedLock) {
            if (closed) throw IllegalStateException("导出会话已关闭")
            rendered = compose
            renderedPng = png
        }
        compose to png
    }

    override suspend fun render(): ImageBitmap = renderInternal().first

    override suspend fun save(): DeckSaveResult = withContext(Dispatchers.IO) {
        try {
            val png = renderInternal().second
            when (val result = exporter.save("${DECK_EXPORT_NAME_PREFIX}_$deckTitle", png)) {
                is StatsSaveResult.Saved -> DeckSaveResult.Saved(
                    message = "已保存卡组图：${result.file.fileName}",
                    uris = listOf(result.file.toString()),
                )
                StatsSaveResult.Cancelled -> DeckSaveResult.Cancelled
                is StatsSaveResult.Failed -> DeckSaveResult.Failed("导出失败：${result.message}")
            }
        } catch (t: Throwable) {
            DeckSaveResult.Failed("导出失败：${t.message ?: t::class.simpleName ?: "渲染失败"}")
        }
    }

    override fun close() {
        synchronized(renderedLock) {
            if (closed) return
            closed = true
            rendered = null
            renderedPng = null
        }
    }

    private val renderedLock = Any()
}

private const val TAG = "GIGI.DesktopDeckExport"

/**
 * 并发取一组卡图（30 张串行会拖到数秒）：任何一张失败只让它自己变占位块。
 *
 * 防御性加固（与 Android [DeckImageRenderer] 同构；真机未观测到卡图 HTTP 失败，未针对真实冷 HTTP 失败验证）：
 *  ① 有界并发 [DECK_IMAGE_FETCH_MAX_CONCURRENCY] 路 Semaphore，避免全并发压连接池 / DNS；
 *  ② 超时 / 5xx / 429 / 连接错误按指数退避重试 [DECK_IMAGE_FETCH_MAX_ATTEMPTS] 次；4xx 不重试；
 *  ③ 原图直链失败回退缩略串（原始带缩放参数 URL），而不是直接占位；全失败才占位并写日志，
 *     不抛异常、不阻塞导出。与页面 `AppImage` 走同一个 SingletonImageLoader / 连接池。
 */
internal suspend fun loadDeckImages(context: PlatformContext, urls: List<String?>): List<DeckRgbaImage?> =
    coroutineScope {
        val semaphore = Semaphore(DECK_IMAGE_FETCH_MAX_CONCURRENCY)
        val uniqueCandidates = urls.flatMap { deckImageUrlCandidates(it) }.distinct()
        val loaded = uniqueCandidates
            .associateWith { url ->
                async(Dispatchers.IO) { semaphore.withPermit { loadDeckCandidateWithRetry(context, url) } }
            }
            .mapValues { (_, deferred) -> deferred.await() }
        urls.map { url -> deckImageUrlCandidates(url).firstNotNullOfOrNull { loaded[it] } }
    }

/** 单张卡图：候选顺序 [原图, 缩略]，逐个尝试；全部失败回落 null。 */
internal suspend fun loadDeckImage(context: PlatformContext, url: String?): DeckRgbaImage? {
    val candidates = deckImageUrlCandidates(url)
    for (candidate in candidates) {
        loadDeckCandidateWithRetry(context, candidate)?.let { return it }
    }
    GigiLog.w(TAG, "桌面导出卡图全部候选失败（${candidates.size} 个候选）")
    return null
}

/** 单个候选 URL 取图：首发 + 退避重试；分类不重试或重试用尽后记录失败并返回 null。 */
private suspend fun loadDeckCandidateWithRetry(context: PlatformContext, url: String): DeckRgbaImage? {
    repeat(DECK_IMAGE_FETCH_MAX_ATTEMPTS) { attempt ->
        val outcome = runCatching { loadDeckImageOnce(context, url) }
        outcome.getOrNull()?.let { return it }
        val failure = outcome.exceptionOrNull()
        if (failure is CancellationException) throw failure
        val retryable = failure?.let { classifyDesktopDeckImageFailure(it) } ?: false
        if (!retryable || attempt == DECK_IMAGE_FETCH_MAX_ATTEMPTS - 1) {
            logDeckImageFailure(url, failure)
            return null
        }
        logDeckImageRetry(url, attempt + 1, failure)
        delay(deckImageBackoffMillis(attempt + 1))
    }
    return null
}

/** 单次 Coil 取图 + 解码；非成功结果抛 [DesktopDeckFetchException]（带原始 cause），解码失败回落 null。 */
private suspend fun loadDeckImageOnce(context: PlatformContext, url: String): DeckRgbaImage? {
    val loader: ImageLoader = SingletonImageLoader.get(context)
    val result = loader.execute(ImageRequest.Builder(context).data(url).build())
    if (result !is SuccessResult) {
        throw DesktopDeckFetchException("Coil 非成功结果：${result::class.simpleName}", (result as? ErrorResult)?.throwable)
    }
    // 优先读 Coil 磁盘缓存里的原始 PNG 字节（直通道保留 alpha=0 RGB，与 Pillow 输入一致）
    val rawBytes = readDiskCacheBytes(loader, result.diskCacheKey)
    if (rawBytes != null) {
        // GIF 只取首帧（不做逐帧导出）：Skia Codec 帧 0 累积解码后快照编码成 PNG
        if (isGifBytes(rawBytes)) {
            decodeGifFirstFrame(rawBytes)?.let { return it }
        } else {
            runCatching { DeckPngCodec.decode(rawBytes) }.getOrNull()?.let { return it }
        }
    }
    val image = result.image
    // 兜底：coil3.Image 是 Skia 底，画进等尺寸 Surface 再快照编码成 PNG 后直通道解码
    val surface = Surface.makeRasterN32Premul(image.width, image.height)
    image.draw(surface.canvas)
    val data = surface.makeImageSnapshot().encodeToData(EncodedImageFormat.PNG, 100)
        ?: return null
    return DeckPngCodec.decode(data.bytes)
}

/** 失败分类：4xx 不重试；其余（超时 / 连接错误 / 5xx / 429 / 网络层异常）可重试。取消异常向上抛。 */
private fun classifyDesktopDeckImageFailure(t: Throwable): Boolean {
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
private fun logDeckImageFailure(url: String, throwable: Throwable?) {
    val host = runCatching { java.net.URL(url).host }.getOrNull() ?: "<bad-url>"
    val code = (throwable as? HttpException)?.response?.code
    GigiLog.w(
        TAG,
        "桌面导出卡图取图失败 host=$host http=${code ?: "-"} " +
            "type=${throwable?.let { it::class.simpleName } ?: "ErrorResult"} url=$url",
        throwable,
    )
}

/** 退避重试前的诊断日志（第 retryAttempt 次重试，1-based）。 */
private fun logDeckImageRetry(url: String, retryAttempt: Int, throwable: Throwable?) {
    val host = runCatching { java.net.URL(url).host }.getOrNull() ?: "<bad-url>"
    val code = (throwable as? HttpException)?.response?.code
    GigiLog.i(
        TAG,
        "桌面导出卡图取图重试#$retryAttempt host=$host http=${code ?: "-"} " +
            "type=${throwable?.let { it::class.simpleName } ?: "-"} url=$url",
        throwable,
    )
}

/** Coil 非成功结果包装：保留原始异常 cause，便于分类与日志。 */
private class DesktopDeckFetchException(message: String, cause: Throwable?) : RuntimeException(message, cause)

/** GIF 文件头 `GIF8`；其余按静态图处理 */
private fun isGifBytes(bytes: ByteArray): Boolean =
    bytes.size >= 4 && bytes[0] == 'G'.code.toByte() && bytes[1] == 'I'.code.toByte() &&
        bytes[2] == 'F'.code.toByte() && bytes[3] == '8'.code.toByte()

/** GIF 首帧解码：Codec 帧 0 累积到同一张 Bitmap，快照编码成 PNG 后直通道解码；取不到返回 null */
private fun decodeGifFirstFrame(bytes: ByteArray): DeckRgbaImage? {
    val codec = Codec.makeFromData(Data.makeFromBytes(bytes))
    val width = codec.imageInfo.width
    val height = codec.imageInfo.height
    val bitmap = Bitmap().apply { allocN32Pixels(width, height) }
    codec.readPixels(bitmap, 0, -1)
    val snap = Image.makeFromBitmap(bitmap)
    val surface = Surface.makeRasterN32Premul(width, height)
    surface.canvas.drawImage(snap, 0f, 0f)
    val data = surface.makeImageSnapshot().encodeToData(EncodedImageFormat.PNG, 100) ?: return null
    return DeckPngCodec.decode(data.bytes)
}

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

/** 供单测用：默认文件名（不走对话框） */
fun deckExportDefaultFileName(deckTitle: String, now: java.time.LocalDateTime = java.time.LocalDateTime.now()): String =
    StatsExportFileNames.defaultFileName("${DECK_EXPORT_NAME_PREFIX}_$deckTitle", now)

/** 清掉导出器在测试里可能留下的半成品（仅测试用；生产走原子写） */
internal fun deckExportTmpSibling(target: Path): Path = target.resolveSibling("${target.fileName}.tmp")