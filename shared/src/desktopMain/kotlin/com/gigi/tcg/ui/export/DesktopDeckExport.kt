// P2-2：桌面卡组图导出真身 —— 替换 P1-4c 的「P2 待接」提示版。
//
// 链路（与 Android 同结构，只把「Canvas + 相册」换成「Skia + 文件对话框」）：
//   DeckExportRequest → buildDeckImageSpec（:shared 同一份组装）→ computeDeckImageLayout(1080) →
//   Coil 并发取 33 张卡图（失败 ⇒ 空位 ⇒ 占位块）→ renderDeckImage（Skia）→
//   StatsPngExporter（P2-1 同一个落盘器，改标题/文件名前缀）→ 原子写 PNG →
//   toast（带「打开所在文件夹」→ Platform.openPath）。
//
// 🔴 文件名：`卡组_<卡组名>_yyyyMMdd_HHmm.png`（用户 P2-2 指定；卡组名的非法字符由
//    StatsExportFileNames 同一套替换规则清洗）。
// 🔴 取消保存对话框 = 没发生：不 toast、不回调。
// 🔴 页脚品牌行：`GIGI 1.0.5（6） · 七圣召唤 · 2026-12-12`（Android 无此行，桌面新增）。

package com.gigi.tcg.ui.export

import androidx.compose.material3.SnackbarDuration
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import com.gigi.tcg.AppConfig
import com.gigi.tcg.export.deck.DeckRenderAssets
import com.gigi.tcg.export.deck.MAX_DECK_IMAGE_HEIGHT_PX
import com.gigi.tcg.export.deck.checkDeckRenderBudget
import com.gigi.tcg.export.deck.renderDeckImage
import com.gigi.tcg.export.stats.SkiaTextMeasurer
import com.gigi.tcg.platform.Platform
import com.gigi.tcg.ui.components.LocalToast
import com.gigi.tcg.ui.components.LocalToastAction
import com.gigi.tcg.ui.dialogs.cardcover.exportDateText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jetbrains.skia.Image
import org.jetbrains.skia.Surface
import java.nio.file.Path

/** 卡组图文件名前缀（`卡组_<卡组名>_yyyyMMdd_HHmm.png`） */
const val DECK_EXPORT_NAME_PREFIX = "卡组"

/**
 * 桌面卡组导出器（宿主经 `LocalDeckExporter` 注入）。
 * 一次点击 = 一张图 = 一条反馈（与 Android「一次点击一条反馈」同口径）。
 */
@Composable
fun rememberDesktopDeckExporter(
    request: DeckExportRequest,
    onResult: DeckExportFeedback,
): DeckExportActionUi {
    val scope = rememberCoroutineScope()
    val toast = LocalToast.current
    val toastAction = LocalToastAction.current
    val platformContext: PlatformContext = coil3.compose.LocalPlatformContext.current
    var exporting by remember { mutableStateOf(false) }
    val assets = remember { runCatching { DeckRenderAssets.load() }.getOrNull() }
    val measurer = remember { runCatching { SkiaTextMeasurer(bold = true) }.getOrNull() }
    val exporter = remember {
        StatsPngExporter(
            chooseTarget = ::awtChooseSaveTarget,
            dialogTitle = StatsPngExporter.DECK_SAVE_DIALOG_TITLE,
        )
    }
    val versionBrand = "${AppConfig.VERSION_NAME}（${AppConfig.VERSION_CODE}）"

    val run: () -> Unit = remember(request, exporting, assets, measurer, versionBrand) {
        {
            if (request.enabled && !exporting) {
                exporting = true
                scope.launch {
                    try {
                        when (val result = exportDeck(
                            request = request,
                            assets = assets,
                            measurer = measurer,
                            exporter = exporter,
                            platformContext = platformContext,
                            versionBrand = versionBrand,
                        )) {
                            is StatsSaveResult.Saved -> {
                                val folder = result.file.toAbsolutePath().parent
                                val message = "已保存卡组图：${result.file.fileName}"
                                toastAction(message, OPEN_FOLDER_LABEL, SnackbarDuration.Long) {
                                    folder?.let { Platform.env.openPath(it) }
                                }
                                onResult(message, listOf(result.file.toString()))
                            }
                            StatsSaveResult.Cancelled -> Unit // 取消 = 没发生
                            is StatsSaveResult.Failed -> {
                                val message = "导出失败：${result.message}"
                                toast(message)
                                onResult(message, emptyList())
                            }
                        }
                    } finally {
                        exporting = false
                    }
                }
            }
        }
    }

    return DeckExportActionUi(
        enabled = request.enabled && !exporting,
        exporting = exporting,
        run = run,
    )
}

/** 单张卡组图：组装 spec → 定宽布局 → 取 33 张卡图 → Skia 渲染 → 落盘（全程 IO 线程） */
private suspend fun exportDeck(
    request: DeckExportRequest,
    assets: DeckRenderAssets?,
    measurer: SkiaTextMeasurer?,
    exporter: StatsPngExporter,
    platformContext: PlatformContext,
    versionBrand: String,
): StatsSaveResult = withContext(Dispatchers.IO) {
    try {
        if (assets == null || measurer == null) {
            return@withContext StatsSaveResult.Failed("本机缺少卡组图资源或中文字体")
        }
        val dateText = exportDateText()
        val spec = buildDeckImageSpec(
            deck = request.deck,
            deckTitle = request.deckTitle,
            nickname = request.nickname,
            uid = request.uid,
            dateText = dateText,
            footerTitleLines = request.footerTitleLines,
            texts = DeckExportTexts.Chinese,
            footerBrandLine = "GIGI $versionBrand · ${DeckExportTexts.Chinese.brand} · $dateText",
        )
        val layout = computeDeckImageLayout(spec, measurer, DECK_DESKTOP_CANVAS_WIDTH_PX)
        checkDeckRenderBudget(layout.widthPx, layout.heightPx)
        if (layout.heightPx > MAX_DECK_IMAGE_HEIGHT_PX) {
            return@withContext StatsSaveResult.Failed("卡组图尺寸超过桌面单图上限")
        }
        val roleImages = loadDeckImages(platformContext, spec.roleCards.map { it.imageUrl })
        val actionImages = loadDeckImages(platformContext, spec.actionCards.map { it.imageUrl })
        val (png, _) = renderDeckImage(spec, layout, assets, roleImages, actionImages)
        exporter.save("${DECK_EXPORT_NAME_PREFIX}_${request.deckTitle}", png)
    } catch (t: Throwable) {
        StatsSaveResult.Failed(t.message ?: t::class.simpleName ?: "渲染失败")
    }
}

/**
 * 并发取一组卡图（30 张串行会拖到数秒）：任何一张失败只让它自己变占位块。
 * 与页面 `AppImage` 走同一个 SingletonImageLoader / 连接池。
 */
private suspend fun loadDeckImages(context: PlatformContext, urls: List<String?>): List<Image?> =
    coroutineScope {
        urls.map { url -> async(Dispatchers.IO) { loadDeckImage(context, url) } }.awaitAll()
    }

private suspend fun loadDeckImage(context: PlatformContext, url: String?): Image? {
    if (url.isNullOrBlank()) return null
    return runCatching {
        val loader: ImageLoader = SingletonImageLoader.get(context)
        val result = loader.execute(ImageRequest.Builder(context).data(url).build())
        val image = (result as? SuccessResult)?.image ?: return@runCatching null
        // coil3.Image 是 Skia 底：画进等尺寸 Surface 再快照（渲染器只认 org.jetbrains.skia.Image）
        val surface = Surface.makeRasterN32Premul(image.width, image.height)
        image.draw(surface.canvas)
        surface.makeImageSnapshot()
    }.getOrNull()
}

/** 供单测用：默认文件名（不走对话框） */
fun deckExportDefaultFileName(deckTitle: String, now: java.time.LocalDateTime = java.time.LocalDateTime.now()): String =
    StatsExportFileNames.defaultFileName("${DECK_EXPORT_NAME_PREFIX}_$deckTitle", now)

/** 清掉导出器在测试里可能留下的半成品（仅测试用；生产走原子写） */
internal fun deckExportTmpSibling(target: Path): Path = target.resolveSibling("${target.fileName}.tmp")
