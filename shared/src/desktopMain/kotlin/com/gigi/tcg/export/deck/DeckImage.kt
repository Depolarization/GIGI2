// 卡组图桌面渲染器（Android 对位 = app/ui/export/DeckImageRenderer.kt）。
//
// 按官方卡组分享图（用户示例图 / 仓库 _official_deck_sample.jpg）的实测布局：
//   - 画布 = 底图 PhotoBg 1200×1630 直接复制；
//   - 标题「出战阵容」/「出战牌组」30px #84603D，围绕内容中心 x=584 居中；
//   - 角色 3 槽 144×240 / 行动 30 槽 96×160，槽间距 18；
//   - 有效卡：卡面两步缩放（BICUBIC 到槽位 → LANCZOS 缩到内缩尺寸，角色 8 / 行动 6），
//     套框（cid "3300" 前缀异画框，否则普通框；192×330 用 LANCZOS 缩到槽位尺寸）；
//   - 无效卡：占位图用 BICUBIC 直接缩放到槽位，不内缩、不套框；
//   - 底部左侧 UID/昵称（#E2E2D6，x=150）与右下角官方原神 logo；输出直通道 RGBA PNG。
//
// 缩放与 alpha 合成走 shared 的 DeckImageSoftware（Pillow 13 同口径软件实现），与 Android 端逐像素一致。
package com.gigi.tcg.export.deck

import com.gigi.tcg.export.stats.SkiaTextMeasurer
import com.gigi.tcg.platform.GigiLog
import com.gigi.tcg.platform.Platform
import com.gigi.tcg.ui.export.font.FontChoice
import com.gigi.tcg.ui.export.font.LocalFontRecord
import com.gigi.tcg.ui.export.DECK_FOOTER_LEFT_PX
import com.gigi.tcg.ui.export.DECK_FOOTER_NAME_TEXT_PX
import com.gigi.tcg.ui.export.DECK_FOOTER_NAME_TOP_PX
import com.gigi.tcg.ui.export.DECK_FOOTER_UID_TEXT_PX
import com.gigi.tcg.ui.export.DECK_FOOTER_UID_TOP_PX
import com.gigi.tcg.ui.export.DeckImageLayout
import com.gigi.tcg.ui.export.DeckImageSpec
import com.gigi.tcg.ui.export.DeckPngCodec
import com.gigi.tcg.ui.export.DeckRgbaAssets
import com.gigi.tcg.ui.export.DeckRgbaImage
import com.gigi.tcg.ui.export.deckContentCenterX
import com.gigi.tcg.ui.export.deckFooterLines
import com.gigi.tcg.ui.export.renderDeckRgba
import java.io.IOException
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Font
import org.jetbrains.skia.FontMgr
import org.jetbrains.skia.Paint
import org.jetbrains.skia.Surface
import org.jetbrains.skia.Typeface
import java.nio.file.Files

/** 官方素材（底图 1200×1630 / 占位 280×480 / 普通+异画+金+钻框 192×330 / 右下 logo 219×170） */
data class DeckRenderAssets(
    val background: DeckRgbaImage,
    val placeholder: DeckRgbaImage,
    val frameNormal: DeckRgbaImage,
    val frameEsoteric: DeckRgbaImage,
    val frameGold: DeckRgbaImage,
    val frameDiamond: DeckRgbaImage,
    val logo: DeckRgbaImage,
) {
    companion object {
        fun load(): DeckRenderAssets {
            val normal = decodeRequired("/export_assets/deck_frame_normal.png")
            // 金/钻框加载不到回落普通框，不抛异常（报告 §6.5）
            val gold = runCatching { decodeRequired("/export_assets/deck_frame_gold.png") }.getOrDefault(normal)
            val diamond = runCatching { decodeRequired("/export_assets/deck_frame_diamond.png") }.getOrDefault(normal)
            return DeckRenderAssets(
                background = decodeRequired("/export_assets/deck_bg.png"),
                placeholder = decodeRequired("/export_assets/deck_placeholder.png"),
                frameNormal = normal,
                frameEsoteric = decodeRequired("/export_assets/deck_frame_esoteric.png"),
                frameGold = gold,
                frameDiamond = diamond,
                logo = decodeRequired("/export_assets/deck_logo.png"),
            )
        }

        private fun decodeRequired(resource: String): DeckRgbaImage {
            val bytes = DeckRenderAssets::class.java.getResourceAsStream(resource)?.use { it.readBytes() }
                ?: throw IOException("缺少卡组图资源：$resource")
            return DeckPngCodec.decode(bytes)
        }
    }
}

private const val TAG = "GIGI.DeckImage"

/** 渲染量化结果（测试/探针用） */
data class DeckRenderReport(
    val width: Int,
    val height: Int,
    val cardsDrawn: Int,
    val placeholders: Int,
    val framedCards: Int,
    val usedBackgroundImage: Boolean,
    val framedEsoteric: Int = 0,
    val framedNormal: Int = 0,
    val brandDrawn: Boolean = false,
)

/** 从私有目录加载字体文件；缺失或加载失败回落系统字体并记日志，不中断导出。不做缺字预检。本地字体加载 `local/` 私有副本。 */
private fun loadTypeface(
    role: String,
    choice: FontChoice,
    localRecord: LocalFontRecord?,
): Typeface? = when (choice) {
    FontChoice.NotoSansCjkSc -> runCatching {
        val file = Platform.env.dataDir.resolve("fonts")
            .resolve(if (role == "bold") "bold.otf" else "regular.otf")
        if (!Files.exists(file)) return@runCatching null
        // style 位掩码：0 = NORMAL；字重由 OTF 自身承担，加载失败回落系统字体
        FontMgr.default.makeFromFile(file.toAbsolutePath().toString(), 0)
    }.onFailure { GigiLog.w(TAG, "字体 $role 加载失败回落系统字体：${it.message}", it) }.getOrNull()
    is FontChoice.Local -> runCatching {
        val record = localRecord ?: return@runCatching null
        val file = Platform.env.dataDir.resolve("fonts").resolve("local").resolve(record.file)
        if (!Files.exists(file)) return@runCatching null
        FontMgr.default.makeFromFile(file.toAbsolutePath().toString(), 0)
    }.onFailure { GigiLog.w(TAG, "本地字体 $role 加载失败回落系统字体：${it.message}", it) }.getOrNull()
    FontChoice.System -> null
}

/** 用 Skia 系统字体画两行标题与底部 UID/昵称到透明画布，取 alpha 蒙版交给软件合成器统一混色 */
private fun createTextMasks(
    spec: DeckImageSpec,
    layout: DeckImageLayout,
    fontChoice: FontChoice,
    localRecord: LocalFontRecord?,
): Pair<DeckRgbaImage, DeckRgbaImage?> {
    val width = layout.widthPx
    val height = layout.heightPx
    val surface = Surface.makeRasterN32Premul(width, height)
    val canvas = surface.canvas
    val paint = Paint().apply {
        isAntiAlias = true
        color = 0xFFFFFFFF.toInt()
    }
    val titleTypeface = loadTypeface("bold", fontChoice, localRecord) ?: SkiaTextMeasurer.pickTypeface(bold = true)
    val titleFont = Font(titleTypeface, layout.sectionTitleTextPx.toFloat())
    val titleWidth = titleFont.measureTextWidth(spec.roleLabel)
    val titleX = deckContentCenterX(width) - titleWidth / 2f
    val roleBaseline = layout.roleLabelTopPx - titleFont.metrics.ascent
    val actionBaseline = layout.actionLabelTopPx - titleFont.metrics.ascent
    canvas.drawString(spec.roleLabel, titleX, roleBaseline, titleFont, paint)
    canvas.drawString(spec.actionLabel, titleX, actionBaseline, titleFont, paint)
    val titlePng = surface.makeImageSnapshot().encodeToData(EncodedImageFormat.PNG, 100)
        ?: throw IOException("标题蒙版编码失败")
    val titleMask = DeckPngCodec.decode(titlePng.bytes)

    val lines = deckFooterLines(spec.authorText, spec.uid)
    if (lines.isEmpty()) return titleMask to null
    val footerSurface = Surface.makeRasterN32Premul(width, height)
    val footerCanvas = footerSurface.canvas
    val footerTypeface = loadTypeface("regular", fontChoice, localRecord) ?: SkiaTextMeasurer.pickTypeface(bold = false)
    val uidLine = lines.firstOrNull { it.startsWith("UID:") }
    if (uidLine != null) {
        val font = Font(footerTypeface, DECK_FOOTER_UID_TEXT_PX.toFloat())
        footerCanvas.drawString(uidLine, DECK_FOOTER_LEFT_PX.toFloat(), DECK_FOOTER_UID_TOP_PX - font.metrics.ascent, font, paint)
    }
    val nameLine = lines.lastOrNull()?.takeIf { it != uidLine }
    if (nameLine != null) {
        val font = Font(footerTypeface, DECK_FOOTER_NAME_TEXT_PX.toFloat())
        footerCanvas.drawString(nameLine, DECK_FOOTER_LEFT_PX.toFloat(), DECK_FOOTER_NAME_TOP_PX - font.metrics.ascent, font, paint)
    }
    val footerPng = footerSurface.makeImageSnapshot().encodeToData(EncodedImageFormat.PNG, 100)
        ?: throw IOException("页脚文字蒙版编码失败")
    return titleMask to DeckPngCodec.decode(footerPng.bytes)
}

/**
 * 严格按报告渲染整张卡组图 → PNG 字节。
 * [roleImages]/[actionImages] 与 `spec.roleCards`/`spec.actionCards` 同序等长（33 项）；null 表示下载失败。
 */
fun renderDeckImage(
    spec: DeckImageSpec,
    layout: DeckImageLayout,
    assets: DeckRenderAssets,
    roleImages: List<DeckRgbaImage?> = emptyList(),
    actionImages: List<DeckRgbaImage?> = emptyList(),
    fontChoice: FontChoice = FontChoice.System,
    localRecord: LocalFontRecord? = null,
): Pair<ByteArray, DeckRenderReport> {
    val width = layout.widthPx
    val height = layout.heightPx
    require(width > 0 && height > 0) { "画布尺寸非法：${width}x$height" }
    if (assets.background.width != width || assets.background.height != height) {
        throw IOException(
            "底图尺寸必须等于画布 ${width}x$height，实际 ${assets.background.width}x${assets.background.height}"
        )
    }
    val (titleMask, footerMask) = createTextMasks(spec, layout, fontChoice, localRecord)
    val result = renderDeckRgba(
        spec = spec,
        layout = layout,
        assets = DeckRgbaAssets(
            background = assets.background,
            placeholder = assets.placeholder,
            frameNormal = assets.frameNormal,
            frameEsoteric = assets.frameEsoteric,
            frameGold = assets.frameGold,
            frameDiamond = assets.frameDiamond,
            logo = assets.logo,
        ),
        roleImages = roleImages,
        actionImages = actionImages,
        titleMask = titleMask,
        footerMask = footerMask,
    )
    val png = DeckPngCodec.encode(result.image)
    return png to DeckRenderReport(
        width = width,
        height = height,
        cardsDrawn = result.stats.cardsDrawn,
        placeholders = result.stats.placeholders,
        framedCards = result.stats.framedCards,
        usedBackgroundImage = true,
        framedEsoteric = result.stats.framedEsoteric,
        framedNormal = result.stats.framedNormal,
    )
}

/** 画布高度上界的粗略预算（卡组图恒 1200×1630，这里只防病态输入） */
const val MAX_DECK_IMAGE_HEIGHT_PX = 12000

fun checkDeckRenderBudget(width: Int, height: Int) {
    if (height > MAX_DECK_IMAGE_HEIGHT_PX || width > MAX_DECK_IMAGE_HEIGHT_PX) {
        throw IOException("卡组图尺寸超过桌面单图上限：${width}x$height")
    }
}

/** 供测试断言用：按槽位宽推卡框描边（旧版式口径，保留给既有调用点） */
fun deckCardFrameBorderPx(slotWidthPx: Int): Int =
    kotlin.math.ceil(7f * slotWidthPx / 120f).toInt()