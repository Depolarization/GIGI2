// P2-1：桌面统计导出真身 —— 替换 P1-4c 的「P2 待接」提示版。
//
// 链路（与 Android 同结构，只是把「渲染 + 相册」换成「Skia + 文件对话框」）：
//   StatsExportInput → buildChar/ActionTableSpec（:shared 同一份组装）→
//   computeFixedWidthTableLayout(1080) → renderStatsImage（Skia）→ FileDialog(SAVE) → 原子写 PNG →
//   toast（带「打开所在文件夹」action → Platform.openPath）。
//
// 🔴 与 Android 的三点刻意差异（均为桌面定宽 + 用户 P2-1 要求）：
//   1. 画布宽固定 1080（Android 由表格内容反推）；
//   2. 头部账户卡画圆形头像（Coil 取图，失败画昵称首字占位，绝不空白）；
//   3. 页脚是「GIGI 版本 · 日期」（Android 只有「七圣召唤」）。
// 🔴 取消保存对话框时**不回调、不提示**（用户明确口径：取消 = 没发生）。
// 🔴 写盘用 tmp + ATOMIC_MOVE（与 ui_prefs 同一套 DesktopAtomicFile），半截 PNG 不会留在用户目录。

package com.gigi.tcg.ui.export

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.material3.SnackbarDuration
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import com.gigi.tcg.AppConfig
import com.gigi.tcg.data.cache.DesktopAtomicFile
import com.gigi.tcg.desktop.DesktopWork
import com.gigi.tcg.domain.GcgCard
import com.gigi.tcg.domain.GcgSummary
import com.gigi.tcg.export.stats.SkiaTextMeasurer
import com.gigi.tcg.export.stats.StatsRenderAssets
import com.gigi.tcg.export.stats.renderStatsImage
import com.gigi.tcg.platform.Platform
import com.gigi.tcg.ui.components.LocalToast
import com.gigi.tcg.ui.dialogs.cardcover.exportDateText
import com.gigi.tcg.ui.components.LocalToastAction
import com.gigi.tcg.ui.screens.cardstats.StatsExportAction
import com.gigi.tcg.ui.screens.cardstats.StatsExportFeedback
import com.gigi.tcg.ui.screens.cardstats.StatsExportInput
import com.gigi.tcg.ui.screens.cardstats.StatsExportSelection
import com.gigi.tcg.ui.screens.cardstats.StatsExportTexts
import com.gigi.tcg.ui.screens.cardstats.buildActionTableSpec
import com.gigi.tcg.ui.screens.cardstats.buildCharTableSpec
import com.gigi.tcg.ui.screens.cardstats.exportTwoColumnThreshold
import java.awt.EventQueue
import java.awt.FileDialog
import java.awt.Frame
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jetbrains.skia.Surface

/** toast 上的「打开所在文件夹」按钮文案（用户 P2-1 指定入口） */
const val OPEN_FOLDER_LABEL = "打开所在文件夹"

/** 一次保存的结局（取消 ≠ 失败：取消要让调用方静默，失败要提示原因） */
sealed interface StatsSaveResult {
    data class Saved(val file: Path) : StatsSaveResult

    data object Cancelled : StatsSaveResult

    data class Failed(val message: String) : StatsSaveResult
}

/**
 * 单表 PNG 落盘：**与 UI 解耦**，[chooseTarget] 注入（生产 = AWT FileDialog，单测 = 固定路径 / null）。
 * 看不到对话框就能测的三件事：成功落盘、取消静默、写失败带原因。
 */
class StatsPngExporter(
    private val chooseTarget: (defaultName: String, title: String) -> Path?,
    private val now: () -> LocalDateTime = { LocalDateTime.now() },
    private val dialogTitle: String = SAVE_DIALOG_TITLE,
) {

    fun save(title: String, pngBytes: ByteArray): StatsSaveResult {
        val defaultName = StatsExportFileNames.defaultFileName(title, now())
        val target = chooseTarget(defaultName, dialogTitle) ?: return StatsSaveResult.Cancelled
        // P2-7：写盘期间登记为活跃任务，关窗确认框据此提示「有导出正在进行」
        // （原子写不可中途取消：这里只是让关窗等待它写完，不登记 cancel）
        return try {
            DesktopWork.begin(title).use {
                DesktopAtomicFile.writeBytes(target, pngBytes)
                StatsSaveResult.Saved(target)
            }
        } catch (t: Throwable) {
            StatsSaveResult.Failed(t.message ?: t::class.simpleName ?: "未知错误")
        }
    }

    companion object {
        const val SAVE_DIALOG_TITLE = "保存统计长图"

        /** 卡组图保存对话框标题（P2-2 复用同一落盘器） */
        const val DECK_SAVE_DIALOG_TITLE = "保存卡组图"
    }
}

/** 文件名口径：`统计_yyyyMMdd_HHmm.png`（用户指定；标题里的非法字符替换为下划线） */
object StatsExportFileNames {

    private val FORMATTER = DateTimeFormatter.ofPattern("yyyyMMdd_HHmm")

    fun defaultFileName(title: String, now: LocalDateTime): String {
        // 先 trim 再替换：纯空白标题要落回「统计」，而不是一串下划线（Windows 可以建但用户看不出是什么）
        val safe = title.trim().replace(ILLEGAL_CHARS, "_").trim('_').ifEmpty { "统计" }
        return "${safe}_${FORMATTER.format(now)}.png"
    }

    private val ILLEGAL_CHARS = Regex("[\\\\/:*?\"<>|\\s]+")
}

/** 生产实现：AWT 保存对话框（桌面端没有 Compose 官方 FileDialog，Android 侧走 MediaStore 不需对位） */
fun awtChooseSaveTarget(defaultName: String, title: String): Path? {
    fun show(): Path? {
        val dialog = FileDialog(null as Frame?, title, FileDialog.SAVE)
        dialog.file = defaultName
        dialog.isVisible = true
        val dir = dialog.directory
        val file = dialog.file
        dialog.dispose()
        return if (dir != null && file != null) Paths.get(dir, file) else null
    }
    // FileDialog 必须在 EDT 上创建；已在 EDT（Compose 主线程）时直接调用，避免自我死锁
    if (EventQueue.isDispatchThread()) return show()
    var picked: Path? = null
    EventQueue.invokeAndWait { picked = show() }
    return picked
}

/**
 * 桌面统计导出器（宿主经 `LocalStatsExporter` 注入）。
 * 两张表都勾选时顺序导出，消息收成一条（与 Android 的「一次点击一条反馈」同口径）。
 */
@Composable
fun rememberDesktopStatsExporter(
    input: StatsExportInput,
    onResult: StatsExportFeedback,
): StatsExportAction {
    val scope = rememberCoroutineScope()
    val toast = LocalToast.current
    val toastAction = LocalToastAction.current
    val platformContext: PlatformContext = coil3.compose.LocalPlatformContext.current
    var exporting by remember { mutableStateOf(false) }
    val assets = remember { runCatching { StatsRenderAssets.load() }.getOrNull() }
    val measurer = remember { runCatching { SkiaTextMeasurer(bold = true) }.getOrNull() }
    val versionBrand = "${AppConfig.VERSION_NAME}（${AppConfig.VERSION_CODE}）"
    val summary = input.summary
    val exporter = remember { StatsPngExporter(chooseTarget = ::awtChooseSaveTarget) }

    val run: (StatsExportSelection) -> Unit = remember(
        input.uid, input.charCards, input.actionCards, summary, input.avatarUrl, exporting, assets, measurer,
    ) {
        { selection: StatsExportSelection ->
            if (summary != null && !exporting && !selection.isEmpty) {
                exporting = true
                scope.launch {
                    try {
                        val saved = mutableListOf<Path>()
                        val failures = mutableListOf<String>()
                        var cancelled = false
                        val jobs = buildList {
                            if (selection.charTable) add(true to input.charCards)
                            if (selection.actionTable) add(false to input.actionCards)
                        }
                        for ((charTable, cards) in jobs) {
                            if (cancelled) break
                            when (val result = exportOneTable(
                                charTable = charTable,
                                cards = cards,
                                summary = summary,
                                uid = input.uid,
                                avatarUrl = input.avatarUrl,
                                assets = assets,
                                measurer = measurer,
                                exporter = exporter,
                                platformContext = platformContext,
                                versionBrand = versionBrand,
                            )) {
                                is StatsSaveResult.Saved -> saved.add(result.file)
                                StatsSaveResult.Cancelled -> cancelled = true
                                is StatsSaveResult.Failed -> failures.add(result.message)
                            }
                        }
                        if (saved.isNotEmpty()) {
                            // 一条消息 + 「打开所在文件夹」（用户 P2-1 要求，复用 Platform.openPath）
                            val folder = saved.first().toAbsolutePath().parent
                            val message = if (failures.isEmpty()) {
                                "已保存 ${saved.size} 张长图：${saved.joinToString("、") { it.fileName.toString() }}"
                            } else {
                                "已保存 ${saved.size} 张长图，${failures.size} 张失败：${failures.first()}"
                            }
                            toastAction(message, OPEN_FOLDER_LABEL, SnackbarDuration.Long) {
                                folder?.let { Platform.env.openPath(it) }
                            }
                            onResult(message, saved.map { it.toString() })
                        } else if (cancelled) {
                            // 取消 = 没发生：不 toast、不回调
                        } else {
                            toast("导出失败：${failures.firstOrNull() ?: "未知错误"}")
                            onResult("导出失败：${failures.firstOrNull() ?: "未知错误"}", emptyList())
                        }
                    } finally {
                        exporting = false
                    }
                }
            }
        }
    }

    return StatsExportAction(
        enabled = summary != null && !exporting,
        exporting = exporting,
        run = run,
    )
}

/** 单表：组装 spec → 定宽布局 → 取头像 → Skia 渲染 → 落盘（全部在 IO 线程，UI 不阻塞） */
private suspend fun exportOneTable(
    charTable: Boolean,
    cards: List<GcgCard>,
    summary: GcgSummary,
    uid: String,
    avatarUrl: String?,
    assets: StatsRenderAssets?,
    measurer: SkiaTextMeasurer?,
    exporter: StatsPngExporter,
    platformContext: PlatformContext,
    versionBrand: String,
): StatsSaveResult = withContext(Dispatchers.IO) {
    try {
        if (assets == null || measurer == null) {
            return@withContext StatsSaveResult.Failed("本机缺少导出图资源或中文字体")
        }
        val texts = StatsExportTexts.Chinese
        val dateText = exportDateText()
        val baseSpec = if (charTable) {
            buildCharTableSpec(summary, uid, cards, texts)
        } else {
            buildActionTableSpec(summary, uid, cards, texts)
        }
        val spec = baseSpec.copy(
            exportDateText = dateText,
            footerBrand = "GIGI $versionBrand",
            footerText = "${texts.footer} · $dateText",
            avatarUrl = avatarUrl,
        )
        val layout = computeFixedWidthTableLayout(spec, measurer, STATS_CANVAS_WIDTH_PX, exportTwoColumnThreshold(charTable))
        val avatar = loadAvatar(platformContext, avatarUrl)
        val (png, _) = renderStatsImage(spec, layout, assets, avatar)
        exporter.save(spec.title, png)
    } catch (t: Throwable) {
        StatsSaveResult.Failed(t.message ?: t::class.simpleName ?: "渲染失败")
    }
}

/** 头像走 Coil 单例（= 页面 AppImage 那条取图链路 / 同一个 OkHttp 连接池），失败返回 null ⇒ 画占位 */
private suspend fun loadAvatar(context: PlatformContext, url: String?): org.jetbrains.skia.Image? {
    if (url.isNullOrBlank()) return null
    return runCatching {
        val loader: ImageLoader = SingletonImageLoader.get(context)
        val result = loader.execute(ImageRequest.Builder(context).data(url).build())
        val image = (result as? SuccessResult)?.image ?: return@runCatching null
        // coil3.Image 是 Skia 底：画进等尺寸 Surface 再快照，渲染器只认 org.jetbrains.skia.Image
        val surface = Surface.makeRasterN32Premul(image.width, image.height)
        image.draw(surface.canvas)
        surface.makeImageSnapshot()
    }.getOrNull()
}
