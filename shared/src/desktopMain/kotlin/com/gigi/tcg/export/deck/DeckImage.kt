// P2-2：卡组图的**桌面 Skia 渲染器**（Android 对位 = app/ui/export/DeckImageRenderer.kt）。
//
// 版式全部来自 :shared 的纯模型 DeckImageModel.kt（同一份常量、同一个 computeDeckImageLayout），
// 本文件只负责「把矩形画出来」——纸面背景、四角云纹、分区标题、卡框牌阵、页脚。
//
// 🔴 与 Android 的关系（2026-12-15 起严格对齐）：
//   1. 画布宽与 Android 同为 750（[DECK_DESKTOP_CANVAS_WIDTH_PX] 已改指设计基准档），
//      字号、描边、间距因此逐像素同源 —— 此前桌面是 1080，两端并排看比例对不上；
//   2. 卡面贴图改为**整图铺满槽位**（与 app/DeckImageRenderer.drawCards 同一写法），
//      不再是 center-crop；
//   3. 页脚默认不画品牌行（footerBrandLine 默认空串），两列墨迹贴网格左右缘；
//   4. 不满 3 角色 / 30 行动时，缺的格子画虚线空位（[DeckImageLayout.emptySlots]），
//      与 Android 同一份版式模型。
//   唯一保留的差异是编码格式：桌面写 PNG（无损），Android 写 JPEG q95 —— 像素内容一致。
// 🔴 单张卡图取不到（404 / 解码失败 / URL 为空）⇒ 画暖色占位块 + 居中牌名，绝不空白、绝不掀翻整次导出。

package com.gigi.tcg.export.deck

import com.gigi.tcg.ui.export.DECK_COLOR_CORNER_DECO
import com.gigi.tcg.ui.export.DECK_COLOR_FOOTER_TEXT
import com.gigi.tcg.ui.export.DECK_COLOR_PANEL_BORDER
import com.gigi.tcg.ui.export.DECK_COLOR_PANEL_BORDER_INNER
import com.gigi.tcg.ui.export.DECK_COLOR_PAPER_BG
import com.gigi.tcg.ui.export.DECK_COLOR_PLACEHOLDER_BG
import com.gigi.tcg.ui.export.DECK_COLOR_PLACEHOLDER_BORDER
import com.gigi.tcg.ui.export.DECK_COLOR_PILL_TEXT
import com.gigi.tcg.ui.export.DECK_COLOR_SECTION_TITLE
import com.gigi.tcg.ui.export.DeckCardSlot
import com.gigi.tcg.ui.export.DeckImageLayout
import com.gigi.tcg.ui.export.DeckImageSpec
import com.gigi.tcg.ui.export.deckFooterLines
import com.gigi.tcg.ui.export.deckFooterTextOriginX
import com.gigi.tcg.ui.export.deckFooterTextOriginXRight
import com.gigi.tcg.ui.export.ellipsize
import com.gigi.tcg.export.stats.SkiaTextMeasurer
import java.io.IOException
import kotlin.math.ceil
import kotlin.math.roundToInt
import org.jetbrains.skia.Canvas
import org.jetbrains.skia.Font
import org.jetbrains.skia.Image
import org.jetbrains.skia.Paint
import org.jetbrains.skia.PaintMode
import org.jetbrains.skia.Path
import org.jetbrains.skia.PathEffect
import org.jetbrains.skia.Rect
import org.jetbrains.skia.Surface

/** 卡框素材（drawable-nodpi/v38_card_frame.png，300×514，中心透明） */
private const val CARD_FRAME_ASSET_WIDTH = 300f

/** 卡框描边在 750 档下 ≈7px（按槽宽等比缩放，与 Android `CARD_FRAME_BORDER_PX * w / 300 * 300/120` 同式） */
private const val CARD_FRAME_BORDER_BASE_PX = 7f
private const val CARD_FRAME_REFERENCE_WIDTH_PX = 120f

private const val PLACEHOLDER_BORDER_PX = 2f

/** 空位虚线描边宽度（与 Android 同值；750 档下 1.5px 够细，放大也不会变成实线） */
private const val EMPTY_SLOT_BORDER_PX = 1.5f
private const val FOOTER_LINE_GAP_PX = 16f

/** 参考图资源：卡框 + 官方纸面（任一解不出来就退化成占位色块 / 程序化纸面） */
data class DeckRenderAssets(val cardFrame: Image?, val background: Image?) {

    companion object {
        fun load(): DeckRenderAssets = DeckRenderAssets(
            cardFrame = decodeOrNull("/export_assets/deck_card_frame.png"),
            background = decodeOrNull("/export_assets/deck_bg.png"),
        )

        private fun decodeOrNull(resource: String): Image? =
            runCatching {
                val bytes = DeckRenderAssets::class.java.getResourceAsStream(resource)?.use { it.readBytes() }
                    ?: throw IOException("缺少卡组图资源：$resource")
                Image.makeFromEncoded(bytes)
            }.getOrNull()
    }
}

/**
 * 一次渲染的量化结果（测试与探针都读它）。
 * [footerInkLeftPx]/[footerInkRightPx] 是**实际画出来的墨迹边界**（由 measureText 推出），
 * 用来对参考图做 ≤1px 校准断言；[placeholders] 是被画成占位块的卡数。
 */
data class DeckRenderReport(
    val width: Int,
    val height: Int,
    val fontFamily: String,
    val cardsDrawn: Int,
    val placeholders: Int,
    val footerInkLeftPx: Int,
    val footerInkRightPx: Int,
    val ellipsizedTexts: Int,
    val brandDrawn: Boolean,
    val usedBackgroundImage: Boolean,
)

/**
 * 渲染整张卡组图 → PNG 字节。
 *
 * [roleImages] / [actionImages] 与 `spec.roleCards` / `spec.actionCards` 同序等长；
 * 缺项或越界一律当 null 走占位块（不抛）。
 */
fun renderDeckImage(
    spec: DeckImageSpec,
    layout: DeckImageLayout,
    assets: DeckRenderAssets,
    roleImages: List<Image?> = emptyList(),
    actionImages: List<Image?> = emptyList(),
): Pair<ByteArray, DeckRenderReport> {
    val width = layout.widthPx
    val height = layout.heightPx
    require(width > 0 && height > 0) { "画布尺寸非法：${width}x$height" }

    val surface = Surface.makeRasterN32Premul(width, height)
    val canvas = surface.canvas
    val paint = Paint().apply { isAntiAlias = true }
    val stroke = Paint().apply {
        isAntiAlias = true
        mode = PaintMode.STROKE
    }

    val typeface = SkiaTextMeasurer.pickTypeface(bold = true)
    val regularTypeface = runCatching { SkiaTextMeasurer.pickTypeface(bold = false) }
        .getOrDefault(typeface)
    val sectionFont = Font(typeface, layout.sectionTitleTextPx.toFloat())
    val footerFont = Font(regularTypeface, layout.footerTextPx.toFloat())
    val placeholderFont = Font(regularTypeface, layout.placeholderTextPx.toFloat())
    val brandFont = Font(regularTypeface, (layout.footerTextPx * 0.8f).roundToInt().toFloat())

    // 1) 背景：官方纸面（705×1200 含四角卷草纹）纵向拉伸铺满，与 Android 同策略
    var usedBg = false
    val bg = assets.background
    if (bg != null && bg.width > 0 && bg.height > 0) {
        canvas.clear(DECK_COLOR_PAPER_BG)
        canvas.drawImageRect(
            bg,
            Rect.makeWH(bg.width.toFloat(), bg.height.toFloat()),
            Rect.makeWH(width.toFloat(), height.toFloat()),
        )
        usedBg = true
    } else {
        paint.color = DECK_COLOR_PAPER_BG
        canvas.drawRect(Rect.makeWH(width.toFloat(), height.toFloat()), paint)
        val inset = (8f * layout.scale)
        stroke.color = DECK_COLOR_PANEL_BORDER
        stroke.strokeWidth = 2f * layout.scale
        canvas.drawRect(Rect.makeLTRB(inset, inset, width - inset, height - inset), stroke)
        stroke.color = DECK_COLOR_PANEL_BORDER_INNER
        stroke.strokeWidth = 1.5f * layout.scale
        val inner = 16f * layout.scale
        canvas.drawRect(Rect.makeLTRB(inner, inner, width - inner, height - inner), stroke)
        drawCornerFlourishes(canvas, width.toFloat(), height.toFloat(), layout.scale)
    }

    // 2) 两个金棕分区标题（居中）
    layout.roleLabelTopPx?.let { drawSectionTitle(canvas, spec.roleLabel, sectionFont, it, layout, paint, width) }
    layout.actionLabelTopPx?.let { drawSectionTitle(canvas, spec.actionLabel, sectionFont, it, layout, paint, width) }

    // 3) 牌阵（槽位由纯模型排好，这里只贴图 + 叠卡框）
    val frame = assets.cardFrame
    var drawn = 0
    var placeholders = 0
    var ellipsized = 0
    fun drawSlot(slot: DeckCardSlot, image: Image?, name: String?) {
        val border = (CARD_FRAME_BORDER_BASE_PX * slot.widthPx / CARD_FRAME_REFERENCE_WIDTH_PX)
            .roundToInt().coerceAtLeast(2)
        if (image != null && image.width > 0 && image.height > 0) {
            // 2026-12-15 对齐 Android：**整图铺满槽位**（不裁切、不保比例）。
            // 此前这里是 center-crop，安卓是整图拉伸 ⇒ 同一副牌两端出图卡面构图不同；
            // 用户要求严格对齐安卓，故与 app/DeckImageRenderer.drawCards 同一条写法：
            // srcRect = (0,0,srcW,srcH) → dstRect = 边框内缩后的槽位。
            val dst = Rect.makeLTRB(
                (slot.xPx + border).toFloat(), (slot.yPx + border).toFloat(),
                (slot.xPx + slot.widthPx - border).toFloat(), (slot.yPx + slot.heightPx - border).toFloat(),
            )
            canvas.drawImageRect(
                image,
                Rect.makeWH(image.width.toFloat(), image.height.toFloat()),
                dst,
            )
            drawn++
        } else {
            drawCardPlaceholder(canvas, slot, border, name.orEmpty(), paint, stroke, placeholderFont)
            placeholders++
        }
        if (frame != null && frame.width > 0) {
            canvas.drawImageRect(
                frame,
                Rect.makeWH(frame.width.toFloat(), frame.height.toFloat()),
                Rect.makeXYWH(slot.xPx.toFloat(), slot.yPx.toFloat(), slot.widthPx.toFloat(), slot.heightPx.toFloat()),
            )
        }
    }
    layout.roleSlots.forEachIndexed { index, slot ->
        drawSlot(slot, roleImages.getOrNull(index), spec.roleCards.getOrNull(index)?.name)
    }
    layout.actionSlots.forEachIndexed { index, slot ->
        drawSlot(slot, actionImages.getOrNull(index), spec.actionCards.getOrNull(index)?.name)
    }
    // 3b) 补满模板的空位：不满 3 角色 / 30 行动时画虚线框，把「这套牌还缺几张」摆明白。
    //     不画牌名（没有牌）、不下底色（保持纸面），只留一个 1.5px 的虚线圈。
    layout.emptySlots.forEach { slot ->
        val border = (CARD_FRAME_BORDER_BASE_PX * slot.widthPx / CARD_FRAME_REFERENCE_WIDTH_PX)
            .roundToInt().coerceAtLeast(2)
        drawEmptySlot(canvas, slot, border, stroke)
    }

    // 4) 页脚：左列 UID / 昵称（墨迹贴网格左缘），右列卡组名（墨迹贴网格右缘，同一基线）
    val footerLines = deckFooterLines(spec.authorText, spec.uid)
    val ink = Rect.makeLTRB(0f, 0f, 0f, 0f)
    var inkLeft = layout.footerLeftPx
    var inkRight = layout.footerRightPx
    paint.color = DECK_COLOR_FOOTER_TEXT
    footerLines.forEachIndexed { index, line ->
        val measured = footerFont.measureText(line, null) ?: ink
        val originX = deckFooterTextOriginX(layout.footerLeftPx, measured.left)
        val baseline = (layout.footerTopPx + (index + 1) * layout.footerLineHeightPx).toFloat()
        canvas.drawString(line, originX, baseline, footerFont, paint)
        if (index == 0) inkLeft = (originX + measured.left).roundToInt()
    }
    val deckNameLines = spec.footerTitleLines.ifEmpty { listOf(spec.title) }
        .map { it.trim() }
        .filter { it.isNotEmpty() }
    if (deckNameLines.isNotEmpty()) {
        val leftLineWidth = footerLines.maxOfOrNull { footerFont.measureTextWidth(it) } ?: 0f
        val budget = (layout.footerRightPx - layout.footerLeftPx - leftLineWidth - FOOTER_LINE_GAP_PX * layout.scale)
            .coerceAtLeast(0f)
        deckNameLines.forEachIndexed { index, rawLine ->
            if (index >= 2) return@forEachIndexed
            val lineText = ellipsize(rawLine, budget) { footerFont.measureTextWidth(it) }
            if (lineText.isEmpty()) return@forEachIndexed
            if (lineText != rawLine) ellipsized++
            val measured = footerFont.measureText(lineText, null) ?: ink
            val originX = deckFooterTextOriginXRight(layout.footerRightPx, measured.right)
            val baseline = (layout.footerTopPx + (index + 1) * layout.footerLineHeightPx).toFloat()
            canvas.drawString(lineText, originX, baseline, footerFont, paint)
            if (index == 0) inkRight = (originX + measured.right).roundToInt()
        }
    }

    // 5) 品牌行（桌面新增）：分隔线 + 居中「GIGI 版本 · 七圣召唤 · 日期」
    var brandDrawn = false
    if (layout.footerDividerTopPx > 0 && spec.footerBrandLine.isNotBlank()) {
        paint.color = DECK_COLOR_PANEL_BORDER
        paint.alpha = 150
        val dividerY = layout.footerDividerTopPx.toFloat()
        canvas.drawRect(
            Rect.makeLTRB(layout.footerLeftPx.toFloat(), dividerY, layout.footerRightPx.toFloat(), dividerY + 1f),
            paint,
        )
        paint.color = DECK_COLOR_FOOTER_TEXT
        paint.alpha = 210
        val brandWidth = brandFont.measureTextWidth(spec.footerBrandLine)
        val brandX = (width - brandWidth) / 2f
        canvas.drawString(
            spec.footerBrandLine,
            brandX,
            (layout.footerTopPx + layout.footerBrandBaselinePx).toFloat(),
            brandFont,
            paint,
        )
        paint.alpha = 255
        brandDrawn = true
    }

    val image = surface.makeImageSnapshot()
    val data = image.encodeToData() ?: throw IOException("卡组图编码失败")
    val bytes = data.bytes

    return bytes to DeckRenderReport(
        width = width,
        height = height,
        fontFamily = runCatching { regularTypeface.familyName }.getOrDefault(""),
        cardsDrawn = drawn,
        placeholders = placeholders,
        footerInkLeftPx = inkLeft,
        footerInkRightPx = inkRight,
        ellipsizedTexts = ellipsized,
        brandDrawn = brandDrawn,
        usedBackgroundImage = usedBg,
    )
}

/** 分区标题：在 [topPx] 起的 [DeckImageLayout.sectionTitleBoxHeightPx] 高盒子内垂直居中 */
private fun drawSectionTitle(
    canvas: Canvas,
    label: String,
    font: Font,
    topPx: Int,
    layout: DeckImageLayout,
    paint: Paint,
    width: Int,
) {
    if (label.isEmpty()) return
    paint.color = DECK_COLOR_SECTION_TITLE
    val textWidth = font.measureTextWidth(label)
    val baseline = topPx + layout.sectionTitleBoxHeightPx / 2f - (font.metrics.ascent + font.metrics.descent) / 2f
    canvas.drawString(label, (width - textWidth) / 2f, baseline, font, paint)
}

/** 补满模板的空位：只画一圈虚线（纸面不留底色，视觉上就是「这里还能放一张」） */
private fun drawEmptySlot(canvas: Canvas, slot: DeckCardSlot, insetPx: Int, stroke: Paint) {
    val left = (slot.xPx + insetPx).toFloat()
    val top = (slot.yPx + insetPx).toFloat()
    val right = (slot.xPx + slot.widthPx - insetPx).toFloat()
    val bottom = (slot.yPx + slot.heightPx - insetPx).toFloat()
    stroke.color = DECK_COLOR_PLACEHOLDER_BORDER
    stroke.strokeWidth = EMPTY_SLOT_BORDER_PX
    // 短划线 8px / 间隙 6px：小槽位（96×160@750）也能数清段数，不糊成实线
    stroke.pathEffect = PathEffect.makeDash(floatArrayOf(8f, 6f), 0f)
    canvas.drawRect(Rect.makeLTRB(left, top, right, bottom), stroke)
    stroke.pathEffect = null
}

/** 卡图取不到时的兜底：暖色块 + 描边 + 居中牌名（信息不丢，版式不塌） */
private fun drawCardPlaceholder(
    canvas: Canvas,
    slot: DeckCardSlot,
    insetPx: Int,
    name: String,
    paint: Paint,
    stroke: Paint,
    font: Font,
) {
    val left = (slot.xPx + insetPx).toFloat()
    val top = (slot.yPx + insetPx).toFloat()
    val right = (slot.xPx + slot.widthPx - insetPx).toFloat()
    val bottom = (slot.yPx + slot.heightPx - insetPx).toFloat()
    paint.color = DECK_COLOR_PLACEHOLDER_BG
    canvas.drawRect(Rect.makeLTRB(left, top, right, bottom), paint)
    stroke.color = DECK_COLOR_PLACEHOLDER_BORDER
    stroke.strokeWidth = PLACEHOLDER_BORDER_PX
    canvas.drawRect(Rect.makeLTRB(left, top, right, bottom), stroke)
    if (name.isBlank()) return
    val text = ellipsize(name, (right - left - 8f).coerceAtLeast(0f)) { font.measureTextWidth(it) }
    // 牌名颜色与 Android 占位块一致（DECK_COLOR_PILL_TEXT），此前用页脚色，两端深浅不同
    paint.color = DECK_COLOR_PILL_TEXT
    val textWidth = font.measureTextWidth(text)
    val baseline = (top + bottom) / 2f - (font.metrics.ascent + font.metrics.descent) / 2f
    canvas.drawString(text, (left + right) / 2f - textWidth / 2f, baseline, font, paint)
}

/**
 * 四角云纹（仅在纸面素材缺失时程序化补）：与 Android 同构——外圈双弧 + 内侧 S 形卷草 + 末端涡卷，
 * 笔画 5px、颜色 #BCAF9E、四角镜像。坐标按 750 档写死，乘 [scale] 适配 1080。
 */
private fun drawCornerFlourishes(canvas: Canvas, width: Float, height: Float, scale: Float) {
    val deco = Paint().apply {
        isAntiAlias = true
        mode = PaintMode.STROKE
        strokeWidth = 5f * scale
        color = DECK_COLOR_CORNER_DECO
        alpha = 235
    }
    val motif = Path().apply {
        addArc(Rect.makeLTRB(20f, 20f, 150f, 150f), 0f, 90f)
        addArc(Rect.makeLTRB(34f, 34f, 122f, 122f), 0f, 90f)
        moveTo(58f, 30f)
        cubicTo(92f, 30f, 104f, 56f, 84f, 72f)
        cubicTo(70f, 83f, 52f, 76f, 55f, 62f)
        addArc(Rect.makeLTRB(78f, 96f, 126f, 144f), 300f, 250f)
        moveTo(20f, 168f)
        lineTo(168f, 20f)
    }
    val margin = 22f * scale
    listOf(
        floatArrayOf(margin, margin, 1f, 1f),
        floatArrayOf(width - margin, margin, -1f, 1f),
        floatArrayOf(margin, height - margin, 1f, -1f),
        floatArrayOf(width - margin, height - margin, -1f, -1f),
    ).forEach { (tx, ty, sx, sy) ->
        canvas.save()
        canvas.translate(tx, ty)
        canvas.scale(sx * scale, sy * scale)
        canvas.drawPath(motif, deco)
        canvas.restore()
    }
}

/** 画布高度上界的粗略预算（卡组图恒 1~3 千像素，这里只防病态输入） */
const val MAX_DECK_IMAGE_HEIGHT_PX = 12000

fun checkDeckRenderBudget(width: Int, height: Int) {
    if (height > MAX_DECK_IMAGE_HEIGHT_PX || width > MAX_DECK_IMAGE_HEIGHT_PX) {
        throw IOException("卡组图尺寸超过桌面单图上限：${width}x$height")
    }
}

/** 供测试断言用：按槽位宽推卡框描边（与渲染同式） */
fun deckCardFrameBorderPx(slotWidthPx: Int): Int =
    ceil(CARD_FRAME_BORDER_BASE_PX * slotWidthPx / CARD_FRAME_REFERENCE_WIDTH_PX).toInt()
