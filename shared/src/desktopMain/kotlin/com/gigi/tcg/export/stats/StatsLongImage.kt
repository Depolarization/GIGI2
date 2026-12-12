// P2-1：统计长图的**桌面 Skia 渲染器**（Android 对位实现 = app/ui/export/TableImageRenderer.kt）。
//
// 与 Android 版共用同一套纯布局模型（:shared ui/export/TableLayoutModel.kt）：
// 字号 20 / 行高 50 / 内边距 10・15 / 斑马 #E2E8F0 / 表盒 2px #EBEBEB + radius 6 /
// 页边距 24 / 双栏间距 15 / 页眉档位 5・10・13・25・28 / 标题带 80 + 30 / 页脚 67・22・22
// —— 全部来自同一组常量，本文件只负责「把这些数画出来」。
//
// 差异（刻意，均为桌面定宽 1080 带来的）：
//   1. 画布宽固定 1080（Android 由表格内容反推）⇒ 列宽由 computeFixedWidthTableLayout 等比伸缩；
//   2. 头部账户卡多画一个圆形头像（Android 版无头像；用户 P2-1 要求「头像/昵称/uid/总对局/胜率」）；
//   3. 页脚画「GIGI 版本 · 日期」，Android 只画「七圣召唤」。
// 🔴 头像取图走 Coil（与页面 AppImage 同一个 SingletonImageLoader / 同一个 OkHttp 连接池），
//    失败时画「昵称首字」圆形占位 —— 导出图绝不能因为一张头像而空白。

package com.gigi.tcg.export.stats

import com.gigi.tcg.ui.export.AVATAR_GAP_PX
import com.gigi.tcg.ui.export.AVATAR_SIZE_PX
import com.gigi.tcg.ui.export.BADGE_BOTTOM_MARGIN_PX
import com.gigi.tcg.ui.export.BADGE_HEIGHT_PX
import com.gigi.tcg.ui.export.BADGE_HORIZONTAL_PADDING_PX
import com.gigi.tcg.ui.export.BADGE_RADIUS_PX
import com.gigi.tcg.ui.export.BADGE_RIGHT_MARGIN_PX
import com.gigi.tcg.ui.export.BADGE_ROW_BOTTOM_MARGIN_PX
import com.gigi.tcg.ui.export.BADGE_TEXT_SIZE_PX
import com.gigi.tcg.ui.export.BAND_GAP_PX
import com.gigi.tcg.ui.export.BANNER_BOTTOM_MARGIN_PX
import com.gigi.tcg.ui.export.BANNER_HEIGHT_PX
import com.gigi.tcg.ui.export.BANNER_LETTER_SPACING_PX
import com.gigi.tcg.ui.export.BANNER_TEXT_SIZE_PX
import com.gigi.tcg.ui.export.CELL_PADDING_PX
import com.gigi.tcg.ui.export.COLOR_AVATAR_FALLBACK_BG
import com.gigi.tcg.ui.export.COLOR_BADGE_BG
import com.gigi.tcg.ui.export.COLOR_BADGE_TEXT
import com.gigi.tcg.ui.export.COLOR_BODY_TEXT
import com.gigi.tcg.ui.export.COLOR_BORDER_LINE
import com.gigi.tcg.ui.export.COLOR_MUTED_TEXT
import com.gigi.tcg.ui.export.COLOR_PAGE_BG
import com.gigi.tcg.ui.export.COLOR_ROW_STRIPE
import com.gigi.tcg.ui.export.COLOR_TABLE_BG
import com.gigi.tcg.ui.export.CellAlign
import com.gigi.tcg.ui.export.DATE_BELOW_LOGO_GAP_PX
import com.gigi.tcg.ui.export.DATE_TEXT_SIZE_PX
import com.gigi.tcg.ui.export.DIVIDER_HEIGHT_PX
import com.gigi.tcg.ui.export.DIVIDER_INSET_PX
import com.gigi.tcg.ui.export.FIRST_CELL_LEFT_PADDING_PX
import com.gigi.tcg.ui.export.FOOTER_BOTTOM_MARGIN_PX
import com.gigi.tcg.ui.export.FOOTER_LINE_HEIGHT_PX
import com.gigi.tcg.ui.export.FOOTER_TEXT_SIZE_PX
import com.gigi.tcg.ui.export.FOOTER_TOP_MARGIN_PX
import com.gigi.tcg.ui.export.HEADER_BOTTOM_MARGIN_PX
import com.gigi.tcg.ui.export.HEADER_HEIGHT_PX
import com.gigi.tcg.ui.export.HEADER_TOP_PADDING_PX
import com.gigi.tcg.ui.export.LEVEL_BOTTOM_MARGIN_PX
import com.gigi.tcg.ui.export.LEVEL_LINE_HEIGHT_PX
import com.gigi.tcg.ui.export.LEVEL_TEXT_SIZE_PX
import com.gigi.tcg.ui.export.LOGO_HEIGHT_PX
import com.gigi.tcg.ui.export.LOGO_RIGHT_INSET_PX
import com.gigi.tcg.ui.export.LOGO_TOP_PX
import com.gigi.tcg.ui.export.LOGO_WIDTH_PX
import com.gigi.tcg.ui.export.NICKNAME_BOTTOM_MARGIN_PX
import com.gigi.tcg.ui.export.NICKNAME_LINE_HEIGHT_PX
import com.gigi.tcg.ui.export.NICKNAME_TEXT_SIZE_PX
import com.gigi.tcg.ui.export.NICKNAME_TOP_MARGIN_PX
import com.gigi.tcg.ui.export.PAGE_MARGIN_PX
import com.gigi.tcg.ui.export.ROW_HEIGHT_PX
import com.gigi.tcg.ui.export.TABLE_BORDER_PX
import com.gigi.tcg.ui.export.TABLE_CORNER_RADIUS_PX
import com.gigi.tcg.ui.export.TEXT_SIZE_BODY_PX
import com.gigi.tcg.ui.export.TEXT_SIZE_HEADER_PX
import com.gigi.tcg.ui.export.TableLayout
import com.gigi.tcg.ui.export.TableSpec
import com.gigi.tcg.ui.export.computeHeaderBlockHeight
import com.gigi.tcg.ui.export.TextMeasurer
import com.gigi.tcg.ui.export.ellipsize
import java.io.IOException
import kotlin.math.ceil
import kotlin.math.roundToInt
import org.jetbrains.skia.Canvas
import org.jetbrains.skia.ClipMode
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Font
import org.jetbrains.skia.FontMgr
import org.jetbrains.skia.FontStyle
import org.jetbrains.skia.Image
import org.jetbrains.skia.Paint
import org.jetbrains.skia.Path
import org.jetbrains.skia.Rect
import org.jetbrains.skia.Surface
import org.jetbrains.skia.Typeface

/** 三张参考图资源（与 Android 同一批文件，放 :shared 的 desktopMain/resources/export_assets） */
data class StatsRenderAssets(
    val divider: Image,
    val sectionBg: Image,
    val logo: Image,
) {
    companion object {
        /** 解一次：类路径资源，桌面主 jar 与 desktopTest 运行时都能取到 */
        fun load(): StatsRenderAssets = StatsRenderAssets(
            divider = decode("/export_assets/export_divider.png"),
            sectionBg = decode("/export_assets/export_section_bg.png"),
            logo = decode("/export_assets/export_logo.png"),
        )

        private fun decode(resource: String): Image {
            val bytes = StatsRenderAssets::class.java.getResourceAsStream(resource)?.use { it.readBytes() }
                ?: throw IOException("缺少导出图资源：$resource")
            return Image.makeFromEncoded(bytes)
        }
    }
}

/**
 * Skia 文本测量（与 Android 的 `paintTextMeasurer()` 同口径）：
 * Android 用 fakeBold 的 Paint 量**全部**列 ⇒ 列宽只会略富；
 * Skia 没有 synthetic bold，用 BOLD 字形近似（同样偏宽），保证两端列宽/换行行为一致。
 */
class SkiaTextMeasurer(bold: Boolean = true) : TextMeasurer {

    private val font = Font(pickTypeface(bold), TEXT_SIZE_BODY_PX)

    override fun measure(text: String, textSizePx: Float): Float {
        font.size = textSizePx
        return font.measureTextWidth(text)
    }

    companion object {
        /** 优先微软雅黑（P0 已实测可用）；取不到回落系统默认字形 */
        const val PREFERRED_FAMILY = "Microsoft YaHei"

        fun pickTypeface(bold: Boolean): Typeface {
            val manager = FontMgr.default
            val style = if (bold) FontStyle.BOLD else FontStyle.NORMAL
            val preferred = runCatching { manager.matchFamilyStyle(PREFERRED_FAMILY, style) }.getOrNull()
            if (preferred?.familyName?.contains("YaHei", ignoreCase = true) == true) return preferred
            return runCatching { manager.matchFamilyStyle(null, style) }.getOrNull()
                ?: error("本机没有可用字体（FontMgr 取不到默认字形）")
        }
    }
}

/**
 * 一次渲染的量化结果（测试与探针都读它：宽高 / 字体族 / 头像是否画进去）。
 * width 恒等于 layout.widthPx（桌面 = 1080），height 由行数决定。
 */
data class StatsRenderReport(
    val width: Int,
    val height: Int,
    val fontFamily: String,
    val avatarDrawn: Boolean,
    val ellipsizedCells: Int,
)

/**
 * 画整张长图。返回 PNG 编码后的字节 + 量化报告（不想让调用方再碰 Surface 生命周期）。
 *
 * [avatar] 由调用方同步取好（Coil `Image`）；null = 画「昵称首字」圆形占位。
 */
fun renderStatsImage(
    spec: TableSpec,
    layout: TableLayout,
    assets: StatsRenderAssets,
    avatar: Image? = null,
): Pair<ByteArray, StatsRenderReport> {
    checkStatsRenderBudget(layout.widthPx, layout.heightPx)
    val surface = Surface.makeRasterN32Premul(layout.widthPx, layout.heightPx)
    val canvas = surface.canvas
    val paint = Paint().apply { isAntiAlias = true }

    val regularFamily = SkiaTextMeasurer.pickTypeface(bold = false)
    val boldFamily = SkiaTextMeasurer.pickTypeface(bold = true)
    fun font(size: Float, bold: Boolean = false) = Font(if (bold) boldFamily else regularFamily, size)

    val nicknameFont = font(NICKNAME_TEXT_SIZE_PX, bold = true)
    val levelFont = font(LEVEL_TEXT_SIZE_PX)
    val badgeFont = font(BADGE_TEXT_SIZE_PX)
    val bannerFont = font(BANNER_TEXT_SIZE_PX, bold = true)
    val dateFont = font(DATE_TEXT_SIZE_PX)
    val headerFont = font(TEXT_SIZE_HEADER_PX, bold = true)
    val indexFont = font(TEXT_SIZE_BODY_PX, bold = true)
    val bodyFont = font(TEXT_SIZE_BODY_PX)
    val footerFont = font(FOOTER_TEXT_SIZE_PX)
    val avatarFallbackFont = font(20f, bold = true)

    var ellipsized = 0

    // 1. 页面底色
    canvas.clear(COLOR_PAGE_BG)

    // 2. 页眉块（返回页眉块底 = 分隔虚线底）
    val left = PAGE_MARGIN_PX.toFloat()
    var y = HEADER_TOP_PADDING_PX + NICKNAME_TOP_MARGIN_PX

    // 2.0 头像（桌面新增）：垂直居中在昵称行上，昵称从它右侧起排
    val avatarTop = y + (NICKNAME_LINE_HEIGHT_PX - AVATAR_SIZE_PX) / 2f
    val avatarDrawn = drawAvatar(canvas, paint, avatar, spec, left, avatarTop, avatarFallbackFont)
    val textLeft = if (spec.avatarUrl != null || avatar != null) left + AVATAR_SIZE_PX + AVATAR_GAP_PX else left

    paint.color = COLOR_MUTED_TEXT
    canvas.drawString(
        spec.nickname, textLeft,
        y + baselineInBox(nicknameFont, NICKNAME_LINE_HEIGHT_PX.toFloat()), nicknameFont, paint,
    )
    y += NICKNAME_LINE_HEIGHT_PX + NICKNAME_BOTTOM_MARGIN_PX

    val levelText = spec.levelText
    if (!levelText.isNullOrEmpty()) {
        canvas.drawString(
            levelText, left, y + baselineInBox(levelFont, LEVEL_LINE_HEIGHT_PX.toFloat()), levelFont, paint,
        )
        y += LEVEL_LINE_HEIGHT_PX + LEVEL_BOTTOM_MARGIN_PX
    }

    // 2.1 徽章 + 日期：几何判定走内部纯函数（desktopTest 可直接断言，不依赖 Skia Surface）。
    // 逐枚记录徽章矩形（不再只留最后一枚的标量）；碰撞时日期下移，下移越界则徽章提前换行。
    val headerResolution = resolveHeaderBadgeAndDate(
        badges = spec.badges,
        dateText = spec.exportDateText,
        canvasWidthPx = layout.widthPx,
        headerBottom = computeHeaderBlockHeight(spec).toFloat(),
        badgeRowTopStart = y.toFloat(),
        badgeTextWidth = { badgeFont.measureTextWidth(it) },
        dateTextWidth = { dateFont.measureTextWidth(it) },
    )
    for ((badge, rect) in spec.badges.zip(headerResolution.badgeRects)) {
        paint.color = COLOR_BADGE_BG
        canvas.drawRRect(
            org.jetbrains.skia.RRect.makeXYWH(
                rect.left, rect.top, rect.width, BADGE_HEIGHT_PX.toFloat(), BADGE_RADIUS_PX,
            ),
            paint,
        )
        paint.color = COLOR_BADGE_TEXT
        val textWidth = badgeFont.measureTextWidth(badge)
        canvas.drawString(
            badge, rect.left + (rect.width - textWidth) / 2f,
            rect.top + baselineInBox(badgeFont, BADGE_HEIGHT_PX.toFloat()), badgeFont, paint,
        )
    }
    // badgeFlowY 由整数常量累加得出（BADGE_HEIGHT_PX + BADGE_ROW_BOTTOM_MARGIN_PX 的整数倍），
    // roundToInt 不会丢像素；保留 Float 是为了让纯函数内部能表达半像素级的相交判定
    y = headerResolution.badgeFlowY.roundToInt()
    val headerBottom = y + HEADER_BOTTOM_MARGIN_PX + DIVIDER_HEIGHT_PX

    // 3. 分隔虚线 + 右上角 logo + 日期（日期右对齐到 logo 右缘）
    drawStretch(
        canvas, assets.divider, paint, top = headerBottom - DIVIDER_HEIGHT_PX,
        left = DIVIDER_INSET_PX, right = layout.widthPx - DIVIDER_INSET_PX, height = DIVIDER_HEIGHT_PX,
    )
    val logoRight = layout.widthPx - LOGO_RIGHT_INSET_PX
    drawStretch(
        canvas, assets.logo, paint, top = LOGO_TOP_PX,
        left = logoRight - LOGO_WIDTH_PX, right = logoRight, height = LOGO_HEIGHT_PX,
    )
    headerResolution.dateRect?.let { dateRect ->
        paint.color = COLOR_MUTED_TEXT
        canvas.drawString(
            spec.exportDateText!!, dateRect.left,
            dateRect.top + baselineInBox(dateFont, DATE_TEXT_SIZE_PX), dateFont, paint,
        )
    }

    // 4. 分区标题带
    var bandTop = headerBottom
    drawStretch(
        canvas, assets.sectionBg, paint, top = bandTop, left = PAGE_MARGIN_PX,
        right = layout.widthPx - PAGE_MARGIN_PX, height = BANNER_HEIGHT_PX,
    )
    if (spec.title.isNotEmpty()) {
        paint.color = COLOR_MUTED_TEXT
        // letterSpacing 8/31：逐字加 8px（与 Android Paint.letterSpacing 同语义）
        val titleWidth = measureWithLetterSpacing(bannerFont, spec.title, BANNER_LETTER_SPACING_PX)
        var tx = (layout.widthPx - titleWidth) / 2f
        val baseline = bandTop + baselineInBox(bannerFont, BANNER_HEIGHT_PX.toFloat())
        for (ch in spec.title) {
            val s = ch.toString()
            canvas.drawString(s, tx, baseline, bannerFont, paint)
            tx += bannerFont.measureTextWidth(s) + BANNER_LETTER_SPACING_PX
        }
    }
    bandTop += BANNER_HEIGHT_PX + BANNER_BOTTOM_MARGIN_PX

    // 5. 表格：每栏一个白盒（2px 边框 + radius 6），各栏自带表头行 + 行段
    val contentTop = bandTop + TABLE_BORDER_PX
    val bandWidth = layout.bandWidthPx
    for (band in 0 until layout.columnsPerBand) {
        val firstRow = band * layout.rowsPerBand
        val rowCount = (minOf(firstRow + layout.rowsPerBand, spec.rows.size) - firstRow).coerceAtLeast(0)
        val bandLeft = PAGE_MARGIN_PX + TABLE_BORDER_PX + band * (bandWidth + BAND_GAP_PX)
        val boxTop = contentTop
        val boxBottom = contentTop + HEADER_HEIGHT_PX + rowCount * ROW_HEIGHT_PX

        paint.color = COLOR_TABLE_BG
        canvas.drawRRect(
            org.jetbrains.skia.RRect.makeLTRB(
                (bandLeft - TABLE_BORDER_PX).toFloat(), (boxTop - TABLE_BORDER_PX).toFloat(),
                (bandLeft + bandWidth + TABLE_BORDER_PX).toFloat(), (boxBottom + TABLE_BORDER_PX).toFloat(),
                TABLE_CORNER_RADIUS_PX,
            ),
            paint,
        )
        paint.color = COLOR_BORDER_LINE
        val outerLeft = (bandLeft - TABLE_BORDER_PX).toFloat()
        val outerRight = (bandLeft + bandWidth + TABLE_BORDER_PX).toFloat()
        canvas.drawRect(Rect.makeLTRB(outerLeft, (boxTop - TABLE_BORDER_PX).toFloat(), outerRight, boxTop.toFloat()), paint)
        canvas.drawRect(Rect.makeLTRB(outerLeft, boxBottom.toFloat(), outerRight, (boxBottom + TABLE_BORDER_PX).toFloat()), paint)
        canvas.drawRect(Rect.makeLTRB(outerLeft, boxTop.toFloat(), bandLeft.toFloat(), boxBottom.toFloat()), paint)
        canvas.drawRect(Rect.makeLTRB((bandLeft + bandWidth).toFloat(), boxTop.toFloat(), outerRight, boxBottom.toFloat()), paint)

        // 表头行：全部居中（含首列 #）
        paint.color = COLOR_MUTED_TEXT
        spec.columns.forEachIndexed { i, column ->
            ellipsized += drawCell(
                canvas, paint, headerFont, column.header, bandLeft + layout.columnX[i], boxTop,
                layout.columnWidth[i], if (i == 0) CellAlign.CENTER else column.align, HEADER_HEIGHT_PX,
            )
        }

        val rowsStart = boxTop + HEADER_HEIGHT_PX
        var row = firstRow
        while (row < firstRow + rowCount) {
            val line = row - firstRow
            val rowTop = rowsStart + line * ROW_HEIGHT_PX
            if (line % 2 == 0) {
                paint.color = COLOR_ROW_STRIPE
                canvas.drawRect(
                    Rect.makeLTRB(
                        bandLeft.toFloat(), rowTop.toFloat(),
                        (bandLeft + bandWidth).toFloat(), (rowTop + ROW_HEIGHT_PX).toFloat(),
                    ),
                    paint,
                )
            }
            val cells = spec.rows[row]
            cells.forEachIndexed { i, cell ->
                paint.color = if (i == 0) COLOR_MUTED_TEXT else COLOR_BODY_TEXT
                ellipsized += drawCell(
                    canvas, paint, if (i == 0) indexFont else bodyFont, cell,
                    bandLeft + layout.columnX[i], rowTop, layout.columnWidth[i],
                    spec.columns[i].align, ROW_HEIGHT_PX,
                )
            }
            row++
        }
    }

    val tallestBoxBottom = contentTop + HEADER_HEIGHT_PX +
        minOf(layout.rowsPerBand, spec.rows.size) * ROW_HEIGHT_PX + TABLE_BORDER_PX

    // 6. 页脚：GIGI 版本 · 日期（桌面版比 Android 多这两段，用户 P2-1 要求）
    val footer = statsFooterLine(spec)
    if (footer.isNotEmpty()) {
        paint.color = COLOR_MUTED_TEXT
        val footerWidth = footerFont.measureTextWidth(footer)
        canvas.drawString(
            footer, (layout.widthPx - footerWidth) / 2f,
            tallestBoxBottom + FOOTER_TOP_MARGIN_PX + baselineInBox(footerFont, FOOTER_LINE_HEIGHT_PX.toFloat()),
            footerFont, paint,
        )
    }

    val image = surface.makeImageSnapshot()
    val data = requireNotNull(image.encodeToData(EncodedImageFormat.PNG)) { "PNG 编码失败" }
    return data.bytes to StatsRenderReport(
        width = layout.widthPx,
        height = layout.heightPx,
        fontFamily = regularFamily.familyName ?: "default",
        avatarDrawn = avatarDrawn,
        ellipsizedCells = ellipsized,
    )
}

/** 头像：优先真图（裁成圆），失败/无 URL 时画浅灰圆 + 昵称首字；两种情况都不留空白 */
private fun drawAvatar(
    canvas: Canvas,
    paint: Paint,
    avatar: Image?,
    spec: TableSpec,
    left: Float,
    top: Float,
    fallbackFont: Font,
): Boolean {
    if (spec.avatarUrl == null && avatar == null) return false
    val radius = AVATAR_SIZE_PX / 2f
    val centerX = left + radius
    val centerY = top + radius
    canvas.save()
    val circle = Path().addCircle(centerX, centerY, radius)
    canvas.clipPath(circle, ClipMode.INTERSECT, true)
    val drawn: Boolean
    if (avatar != null) {
        // 铺满圆：把源图按短边等比缩放后居中
        paint.color = COLOR_AVATAR_FALLBACK_BG
        canvas.drawRect(Rect.makeXYWH(left, top, AVATAR_SIZE_PX.toFloat(), AVATAR_SIZE_PX.toFloat()), paint)
        val srcW = avatar.width.toFloat()
        val srcH = avatar.height.toFloat()
        val scale = maxOf(AVATAR_SIZE_PX / srcW, AVATAR_SIZE_PX / srcH)
        val dx = left + (AVATAR_SIZE_PX - srcW * scale) / 2f
        val dy = top + (AVATAR_SIZE_PX - srcH * scale) / 2f
        canvas.scale(scale, scale)
        canvas.drawImage(avatar, dx / scale, dy / scale)
        drawn = true
    } else {
        paint.color = COLOR_AVATAR_FALLBACK_BG
        canvas.drawCircle(centerX, centerY, radius, paint)
        val initial = spec.nickname.trim().take(1).ifEmpty { "G" }
        paint.color = COLOR_MUTED_TEXT
        val w = fallbackFont.measureTextWidth(initial)
        // 首字垂直居中：基线 = 圆心 − (ascent + descent)/2（ascent 为负，故整式即「字形盒中心对齐圆心」）
        val metrics = fallbackFont.metrics
        canvas.drawString(
            initial, centerX - w / 2f, centerY - (metrics.ascent + metrics.descent) / 2f,
            fallbackFont, paint,
        )
        drawn = false
    }
    canvas.restore()
    return drawn
}

/** 画一格文本；返回 1 表示做了 ellipsize 截断（定宽兜底，正常数据不会触发） */
private fun drawCell(
    canvas: Canvas,
    paint: Paint,
    font: Font,
    text: String,
    columnLeft: Int,
    rowTop: Int,
    columnWidth: Int,
    align: CellAlign,
    rowHeight: Int,
): Int {
    if (text.isEmpty()) return 0
    val padding = if (align == CellAlign.START) FIRST_CELL_LEFT_PADDING_PX + CELL_PADDING_PX else 2 * CELL_PADDING_PX
    val available = (columnWidth - padding).toFloat().coerceAtLeast(1f)
    val shown = if (font.measureTextWidth(text) <= available) {
        text
    } else {
        ellipsize(text, available) { piece -> font.measureTextWidth(piece) }
    }
    val truncated = if (shown != text) 1 else 0
    val drawX = when (align) {
        CellAlign.START -> (columnLeft + FIRST_CELL_LEFT_PADDING_PX).toFloat()
        CellAlign.CENTER -> columnLeft + columnWidth / 2f - font.measureTextWidth(shown) / 2f
        CellAlign.END -> (columnLeft + columnWidth - CELL_PADDING_PX).toFloat() - font.measureTextWidth(shown)
    }
    canvas.drawString(shown, drawX, rowTop + baselineInBox(font, rowHeight.toFloat()), font, paint)
    return truncated
}

/** 把图拉伸画进 (left, top)→(right, top+height) */
private fun drawStretch(
    canvas: Canvas,
    src: Image,
    paint: Paint,
    top: Int,
    left: Int,
    right: Int,
    height: Int,
) {
    if (right <= left || height <= 0) return
    canvas.drawImageRect(
        src,
        Rect.makeWH(src.width.toFloat(), src.height.toFloat()),
        Rect.makeLTRB(left.toFloat(), top.toFloat(), right.toFloat(), (top + height).toFloat()),
    )
}

/** 文字在 [boxHeight] 高的盒内垂直居中时，基线相对盒顶的偏移（与 Android baselineInBox 同口径） */
private fun baselineInBox(font: Font, boxHeight: Float): Float {
    val metrics = font.metrics
    val glyphHeight = metrics.descent - metrics.ascent
    return boxHeight / 2f - (glyphHeight) / 2f - metrics.ascent
}

/** 标题带的字距总和（末尾那半个字距不计入视觉宽度，与 Android 的减半处理一致） */
private fun measureWithLetterSpacing(font: Font, text: String, spacing: Float): Float =
    font.measureTextWidth(text) + spacing * (text.length - 1)

/**
 * 页眉几何矩形（纯几何值，不引用 Skia / Canvas，desktopTest 可直接构造断言）。
 */
internal data class HeaderRect(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
) {
    val width: Float get() = right - left
    val height: Float get() = bottom - top

    /** 与 [other] 之间净距不足 [gap] px（横向、纵向同时不足）即判定碰撞 */
    fun collidesWith(other: HeaderRect, gap: Float): Boolean =
        left < other.right - gap && right > other.left + gap &&
            top < other.bottom - gap && bottom > other.top + gap
}

/** 徽章换行布局结果：逐枚记录矩形 + 竖向链条推进到的 y */
internal data class BadgeLayout(
    val rects: List<HeaderRect>,
    val flowY: Float,
)

/**
 * 徽章流式换行布局（与 Android `TableImageRenderer` 同口径）：放不下折到下一行。
 * [rightWrapLimit] 非空时在该左缘处提前换行（日期兜底：日期占住右列后，徽章不得越过它）。
 */
internal fun layoutBadges(
    badges: List<String>,
    textWidth: (String) -> Float,
    left: Float,
    contentRight: Float,
    rowTopStart: Float,
    rightWrapLimit: Float? = null,
): BadgeLayout {
    val wrapRight = rightWrapLimit ?: contentRight
    val rects = ArrayList<HeaderRect>(badges.size)
    var x = left
    var rowTop = rowTopStart
    for (badge in badges) {
        val badgeWidth = ceil(textWidth(badge)).toInt() + 2 * BADGE_HORIZONTAL_PADDING_PX
        if (x > left && x + badgeWidth > wrapRight) {
            x = left
            rowTop += BADGE_HEIGHT_PX + BADGE_BOTTOM_MARGIN_PX
        }
        rects.add(
            HeaderRect(x, rowTop.toFloat(), (x + badgeWidth).toFloat(), (rowTop + BADGE_HEIGHT_PX).toFloat()),
        )
        x += badgeWidth + BADGE_RIGHT_MARGIN_PX
    }
    val flowY = if (badges.isEmpty()) rowTopStart
    else rowTop + BADGE_HEIGHT_PX + BADGE_BOTTOM_MARGIN_PX + BADGE_ROW_BOTTOM_MARGIN_PX
    return BadgeLayout(rects, flowY)
}

/** 日期定位结果：[dateRect] 为 null 表示无日期；[dateMovedDown] 表示相对 logo 下方默认位下移过 */
internal data class HeaderBadgeDateLayout(
    val badgeRects: List<HeaderRect>,
    val badgeFlowY: Float,
    val dateRect: HeaderRect?,
    val dateTop: Float,
    val dateMovedDown: Boolean,
    val earlyWrapped: Boolean,
)

/** 日期与徽章之间保留的净距（横向/纵向均 ≥ 该值才算不碰撞） */
internal const val HEADER_DATE_BADGE_GAP_PX = 8f

/**
 * 页眉徽章 × 日期碰撞判定与定位（纯函数，不依赖 Skia Surface，测量由入参 lambda 注入）。
 *
 * 规则：
 *  1. 日期矩形 = (logoRight − dateWidth, dateTop, logoRight, dateTop + DATE_TEXT_SIZE_PX)；
 *  2. 与任一徽章矩形净距不足 [HEADER_DATE_BADGE_GAP_PX] 时，日期下移到所有相交徽章最底
 *     bottom + gap；
 *  3. 下移后底部越过 [headerBottom] 则改用兜底：日期不动，徽章在日期左缘 − gap 处提前换行；
 *  4. 无碰撞（徽章为空 / 互不重叠）时日期顶保持 logo 下方默认位，像素逐位不变。
 */
internal fun resolveHeaderBadgeAndDate(
    badges: List<String>,
    dateText: String?,
    canvasWidthPx: Int,
    headerBottom: Float,
    badgeRowTopStart: Float,
    badgeTextWidth: (String) -> Float,
    dateTextWidth: (String) -> Float,
): HeaderBadgeDateLayout {
    val left = PAGE_MARGIN_PX.toFloat()
    val contentRight = (canvasWidthPx - PAGE_MARGIN_PX).toFloat()
    val logoRight = (canvasWidthPx - LOGO_RIGHT_INSET_PX).toFloat()
    val dateDefaultTop = (LOGO_TOP_PX + LOGO_HEIGHT_PX + DATE_BELOW_LOGO_GAP_PX).toFloat()
    val gap = HEADER_DATE_BADGE_GAP_PX

    var badgeLayout = layoutBadges(badges, badgeTextWidth, left, contentRight, badgeRowTopStart, null)
    var dateRect: HeaderRect? = null
    var dateTop = dateDefaultTop
    var dateMovedDown = false
    var earlyWrapped = false

    if (!dateText.isNullOrEmpty()) {
        val dateWidth = dateTextWidth(dateText)
        val dateLeft = logoRight - dateWidth
        fun dateRectAt(top: Float) = HeaderRect(dateLeft, top, logoRight, top + DATE_TEXT_SIZE_PX)

        val colliding = badgeLayout.rects.filter { it.collidesWith(dateRectAt(dateDefaultTop), gap) }
        if (colliding.isEmpty()) {
            dateRect = dateRectAt(dateDefaultTop)
        } else {
            val candidateTop = maxOf(dateDefaultTop, colliding.maxOf { it.bottom } + gap)
            val candidateRect = dateRectAt(candidateTop)
            if (candidateRect.bottom <= headerBottom) {
                dateTop = candidateTop
                dateRect = candidateRect
                dateMovedDown = true
            } else {
                // 兜底：日期保持默认位，徽章在日期左缘 −8 处提前换行，右列不被徽章压住
                earlyWrapped = true
                badgeLayout = layoutBadges(
                    badges, badgeTextWidth, left, contentRight, badgeRowTopStart, dateLeft - gap,
                )
                dateRect = dateRectAt(dateDefaultTop)
                // 极端窄档兜底后仍有残余碰撞：再把日期压到残余徽章之下（不越 headerBottom）
                val still = badgeLayout.rects.filter { it.collidesWith(dateRect!!, gap) }
                if (still.isNotEmpty()) {
                    val top = minOf(
                        maxOf(dateDefaultTop, still.maxOf { it.bottom } + gap),
                        headerBottom - DATE_TEXT_SIZE_PX,
                    )
                    dateTop = top
                    dateRect = dateRectAt(top)
                }
            }
        }
    }
    return HeaderBadgeDateLayout(
        badgeRects = badgeLayout.rects,
        badgeFlowY = badgeLayout.flowY,
        dateRect = dateRect,
        dateTop = dateTop,
        dateMovedDown = dateMovedDown,
        earlyWrapped = earlyWrapped,
    )
}

/**
 * 页脚整行：「GIGI 版本（code） · 七圣召唤 · 2026-12-12」。
 * 单独抽出来是为了让单测能在**不渲染像素**的前提下断言「版本串真的进了成品图」。
 */
fun statsFooterLine(spec: TableSpec): String = listOfNotNull(spec.footerBrand, spec.footerText)
    .filter { it.isNotBlank() }
    .joinToString(" · ")

/**
 * 单张长图的高度上限：1080 × 32760 × 4B ≈ 141MB，再高就超过 Skia raster surface 的实战安全区
 * （Android 侧同口径的预算是 100MB，见 :app checkRenderMemoryBudget）。
 * 超限抛 IOException（可读文案），不赌 GPU/内存分配失败。
 */
const val MAX_STATS_IMAGE_HEIGHT_PX = 32760

/** 渲染前预算闸：桌面没有 Bitmap.Config 可降级，只能按高度与总字节数提前拒绝 */
fun checkStatsRenderBudget(widthPx: Int, heightPx: Int) {
    if (widthPx <= 0 || heightPx <= 0) throw IOException("画布尺寸非法：${widthPx}x$heightPx")
    if (heightPx > MAX_STATS_IMAGE_HEIGHT_PX) {
        throw IOException(
            "内容过多，无法导出（$heightPx px 超过桌面单图上限 $MAX_STATS_IMAGE_HEIGHT_PX px）",
        )
    }
}