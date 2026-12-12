package com.gigi.tcg.ui.export

import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import com.gigi.tcg.R
import com.gigi.tcg.i18n.LocaleStrings
import java.io.IOException
import kotlin.math.ceil

// 版式照抄参考导出图的实测规格（.task/dispatch/SPEC-export.md，源自 Alpiiine/gcg-plugin 的 gcg.html/css）。
// 行动牌/角色牌分母（`角色牌 a/147`、`行动牌 b/941`）的口径见 domain/Summary.kt 头注：
//   官方唯一权威源 gcg/basicInfo 的 *_card_num_total 被设备指纹风控定向门禁（V36-5 三十七组变体恒 1034；
//   2026-10 抓包进一步定位：仅受信 x-rpc-device_fp 可放行，第三方无法复现）⇒ 首选 basicInfo、
//   回退 **cardList 份数口径现算**（角色=种类数 147、行动=2×种类−限1份数 = 941，与官方逐值吻合）、
//   再回退图鉴（去重口径 149/568，不可靠）。分母现在能给出 147/941，不再是已知无解项。
// 关键模型：**HTML 表格自动布局** —— 单元格全部 whitespace-nowrap，
// 列宽 = 该列 max(表头宽, 各行该列文本宽) + 左右内边距，表格自然变宽，
// **永不换行、永不省略**（旧实现按 weight 拉伸填满固定画布：长牌名折成「8+1」看着像缩进、
// 「使用率%」表头被省略号截断，根因都是列宽与内容无关）。
// 画布宽由表格内容反推（SPEC-export.md「我们的适配」第 1 条），不再由调用方指定。
// 字号直接按 px 定（不随屏幕密度），因为分享出去的图规格必须跨设备统一。

// P2-1：纯布局模型（TextMeasurer / TableSpec / TableLayout / 列宽算术 / 版式常量 / ellipsize）
// 已下沉到 :shared 的 ui/export/TableLayoutModel.kt（同包同名），本文件只保留 **Android Canvas 渲染**：
// Paint 测量、资源解码、Bitmap 分配预算与绘制。桌面 Skia 版走同一套模型（export/stats/StatsLongImage.kt）。
/**
 * 生产实现：单张 Paint 复用，避免每格重建 Paint。
 * 测量 Paint 开 fakeBold：表头与首列序号是按伪粗体画的，而 TextMeasurer 只吃 (文本, 字号)、
 * 无法区分粗细 ⇒ 统一按伪粗体（更宽的一侧）量，列宽只会略富不会欠，避免压字/蹭到邻列。
 */
fun paintTextMeasurer(): TextMeasurer {
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { isFakeBoldText = true }
    return TextMeasurer { text, textSizePx ->
        paint.textSize = textSizePx
        paint.measureText(text)
    }
}

// ARGB_8888 估算内存超过它则降级 RGB_565。
private const val MAX_BITMAP_MEMORY_BYTES = 64L * 1024L * 1024L

// 降级到 RGB_565 后仍超过它就不渲染，直接抛可读 IOException。
// 取 100MB：真实最大用例（行动牌 941 行双栏）RGB_565 必须放行，
// 再大很多在低端机堆上必 OOM，不如提前失败。
private const val MAX_RENDERABLE_MEMORY_BYTES = 100L * 1024L * 1024L

/** 内存预算内的位图配置选择（纯算术，可 JVM 单测） */
internal fun chooseBitmapConfig(widthPx: Int, heightPx: Int): Bitmap.Config {
    val argbBytes = widthPx.toLong() * heightPx.toLong() * 4L
    return if (argbBytes > MAX_BITMAP_MEMORY_BYTES) Bitmap.Config.RGB_565 else Bitmap.Config.ARGB_8888
}

/** 位图占用的字节数（纯算术，可 JVM 单测） */
internal fun bitmapMemoryBytes(widthPx: Int, heightPx: Int, config: Bitmap.Config): Long {
    val bytesPerPixel = if (config == Bitmap.Config.RGB_565) 2L else 4L
    return widthPx.toLong() * heightPx.toLong() * bytesPerPixel
}

/** 渲染前预算闸：降级 RGB_565 后仍超限就拒绝，不等 createBitmap 抛 OOM */
internal fun checkRenderMemoryBudget(widthPx: Int, heightPx: Int, config: Bitmap.Config) {
    val bytes = bitmapMemoryBytes(widthPx, heightPx, config)
    if (bytes > MAX_RENDERABLE_MEMORY_BYTES) {
        throw IOException(
            LocaleStrings.getOrDefault(
                R.string.error_export_memory,
                "内容过多，无法导出（约需 %1\$dMB 显存，超出安全上限）",
                bytes / (1024 * 1024),
            ),
        )
    }
}
/** 参考图资源（divider / section-background / logo），由调用方解码一次注入 */
data class ExportAssets(val divider: Bitmap, val sectionBg: Bitmap, val logo: Bitmap)

/** 解一次参考图资源（放 drawable-nodpi：不随屏幕密度缩放，像素即设计像素） */
fun loadExportAssets(resources: Resources): ExportAssets {
    fun decode(id: Int, name: String): Bitmap =
        BitmapFactory.decodeResource(resources, id)
            ?: throw IOException("Missing export asset: $name")
    return ExportAssets(
        divider = decode(R.drawable.export_divider, "export_divider"),
        sectionBg = decode(R.drawable.export_section_bg, "export_section_bg"),
        logo = decode(R.drawable.export_logo, "export_logo"),
    )
}

/**
 * 用 android.graphics.Canvas 直画 Bitmap。
 * 不用 GraphicsLayer.toImageBitmap：它要求整表完成 Compose 布局，
 * 超长内容会撞 GPU 纹理上限（常见 4096/8192）而失败。
 */
fun renderTableBitmap(spec: TableSpec, layout: TableLayout, assets: ExportAssets): Bitmap {
    val config = chooseBitmapConfig(layout.widthPx, layout.heightPx)
    checkRenderMemoryBudget(layout.widthPx, layout.heightPx, config)
    val bitmap = try {
        Bitmap.createBitmap(layout.widthPx, layout.heightPx, config)
    } catch (e: OutOfMemoryError) {
        val mb = layout.widthPx.toLong() * layout.heightPx * 4 / (1024 * 1024)
        throw IOException(
            "Cannot allocate bitmap ${layout.widthPx}x${layout.heightPx} (~${mb}MB): table too large",
            e,
        )
    }

    // Paint 全部建好复用，禁止行内 new
    val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    val srcRect = Rect()
    val dstRect = RectF()
    val nicknamePaint = antialiasedTextPaint(NICKNAME_TEXT_SIZE_PX, COLOR_MUTED_TEXT).apply {
        isFakeBoldText = true
    }
    val levelPaint = antialiasedTextPaint(LEVEL_TEXT_SIZE_PX, COLOR_MUTED_TEXT)
    val badgePaint = antialiasedTextPaint(BADGE_TEXT_SIZE_PX, COLOR_BADGE_TEXT)
    // letterSpacing 是字号的比例（Paint 语义），8/31 ⇒ 每字后加 8px
    val bannerPaint = antialiasedTextPaint(BANNER_TEXT_SIZE_PX, COLOR_MUTED_TEXT).apply {
        isFakeBoldText = true
        letterSpacing = BANNER_LETTER_SPACING_PX / BANNER_TEXT_SIZE_PX
    }
    val datePaint = antialiasedTextPaint(DATE_TEXT_SIZE_PX, COLOR_MUTED_TEXT)
    val headerPaint = antialiasedTextPaint(TEXT_SIZE_HEADER_PX, COLOR_MUTED_TEXT).apply {
        isFakeBoldText = true
    }
    val indexPaint = antialiasedTextPaint(TEXT_SIZE_BODY_PX, COLOR_MUTED_TEXT).apply {
        isFakeBoldText = true
    }
    val bodyPaint = antialiasedTextPaint(TEXT_SIZE_BODY_PX, COLOR_BODY_TEXT)
    val footerPaint = antialiasedTextPaint(FOOTER_TEXT_SIZE_PX, COLOR_MUTED_TEXT)

    val canvas = Canvas(bitmap)
    val width = layout.widthPx

    // 1. 页面底色
    fillPaint.color = COLOR_PAGE_BG
    canvas.drawRect(0f, 0f, width.toFloat(), layout.heightPx.toFloat(), fillPaint)

    // 2. 页眉块，返回页眉块底（= 分隔虚线底）
    val headerBottom = drawHeaderBlock(
        canvas, spec, layout, nicknamePaint, levelPaint, badgePaint, fillPaint,
    )

    // 3. 分隔虚线（页眉最后一行 + 25 留白，左右各缩进 28，高 4，其底即页眉块底）+ 右上角 logo（225×75，右缘距画布 40）
    drawStretch(
        assets.divider, canvas, top = headerBottom - DIVIDER_HEIGHT_PX,
        left = DIVIDER_INSET_PX, right = width - DIVIDER_INSET_PX, height = DIVIDER_HEIGHT_PX,
        srcRect = srcRect, dstRect = dstRect,
    )
    val logoRight = width - LOGO_RIGHT_INSET_PX
    drawStretch(
        assets.logo, canvas, top = LOGO_TOP_PX,
        left = logoRight - LOGO_WIDTH_PX, right = logoRight,
        height = LOGO_HEIGHT_PX, srcRect = srcRect, dstRect = dstRect,
    )
    // 日期贴 logo 下方、右对齐到 logo 右缘：与 logo 竖排成同一视觉列（原来贴画布右缘会多出 40px 悬空）
    val dateText = spec.exportDateText
    if (!dateText.isNullOrEmpty()) {
        val dateTop = LOGO_TOP_PX + LOGO_HEIGHT_PX + DATE_BELOW_LOGO_GAP_PX
        datePaint.textAlign = Paint.Align.RIGHT
        canvas.drawText(
            dateText, logoRight.toFloat(),
            dateTop + baselineInBox(datePaint, DATE_TEXT_SIZE_PX), datePaint,
        )
    }

    // 4. 分区标题带
    var y = headerBottom
    drawBanner(canvas, spec.title, bannerPaint, assets.sectionBg, y, srcRect, dstRect)
    y += BANNER_HEIGHT_PX + BANNER_BOTTOM_MARGIN_PX

    // 5. 表格：每栏一个白盒（2px 边框 + radius 6），各栏自带表头行 + 行段。
    //    上边框占掉 banner 下方 30px 留白的前 2px ⇒ 内容顶 = y + 2。
    val contentTop = y + TABLE_BORDER_PX
    repeat(layout.columnsPerBand) { band ->
        val firstRow = band * layout.rowsPerBand
        val rowCount = (minOf(firstRow + layout.rowsPerBand, spec.rows.size) - firstRow).coerceAtLeast(0)
        drawBand(
            canvas, spec, layout,
            bandLeft = PAGE_MARGIN_PX + TABLE_BORDER_PX + band * (layout.bandWidthPx + BAND_GAP_PX),
            boxTop = contentTop, boxBottom = contentTop + HEADER_HEIGHT_PX + rowCount * ROW_HEIGHT_PX,
            firstRow = firstRow, lastRowExclusive = firstRow + rowCount,
            headerPaint = headerPaint, indexPaint = indexPaint, bodyPaint = bodyPaint, fillPaint = fillPaint,
        )
    }
    val tallestBoxBottom = contentTop + HEADER_HEIGHT_PX +
        minOf(layout.rowsPerBand, spec.rows.size) * ROW_HEIGHT_PX + TABLE_BORDER_PX

    // 6. 页脚：距最高的表格盒底 67，行高 22，其后留 22
    footerPaint.textAlign = Paint.Align.CENTER
    canvas.drawText(
        spec.footerText.ifEmpty { LocaleStrings.getOrDefault(R.string.export_footer, "七圣召唤") },
        width / 2f,
        tallestBoxBottom + FOOTER_TOP_MARGIN_PX + baselineInBox(footerPaint, FOOTER_LINE_HEIGHT_PX.toFloat()),
        footerPaint,
    )
    return bitmap
}

private fun antialiasedTextPaint(textSize: Float, color: Int): Paint =
    Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.textSize = textSize
        this.color = color
    }

/** 文字在 [boxHeight] 高的盒内垂直居中时，基线相对盒顶的偏移；入参收 Float，调用点不必各自转型 */
private fun baselineInBox(paint: Paint, boxHeight: Float): Float =
    boxHeight / 2f - (paint.ascent() + paint.descent()) / 2f

/** 把 Bitmap 拉伸画进 (left, top)→(right, top+height)；尺寸非法或位图已回收时 no-op */
private fun drawStretch(
    src: Bitmap,
    canvas: Canvas,
    top: Int,
    left: Int,
    right: Int,
    height: Int,
    srcRect: Rect,
    dstRect: RectF,
) {
    if (src.isRecycled || right <= left || height <= 0 || src.width <= 0 || src.height <= 0) return
    srcRect.set(0, 0, src.width, src.height)
    dstRect.set(left.toFloat(), top.toFloat(), right.toFloat(), (top + height).toFloat())
    canvas.drawBitmap(src, srcRect, dstRect, null)
}

/**
 * 页眉块：昵称 → 等级 → 胶囊行，返回页眉块底（= 分隔虚线底）。
 * 胶囊行宽度不够时折到下一行（参考图 flex-wrap）。
 */
private fun drawHeaderBlock(
    canvas: Canvas,
    spec: TableSpec,
    layout: TableLayout,
    nicknamePaint: Paint,
    levelPaint: Paint,
    badgePaint: Paint,
    fillPaint: Paint,
): Int {
    val left = PAGE_MARGIN_PX.toFloat()
    val right = (layout.widthPx - PAGE_MARGIN_PX).toFloat()
    var y = HEADER_TOP_PADDING_PX + NICKNAME_TOP_MARGIN_PX

    nicknamePaint.textAlign = Paint.Align.LEFT
    canvas.drawText(spec.nickname, left, y + baselineInBox(nicknamePaint, NICKNAME_LINE_HEIGHT_PX.toFloat()), nicknamePaint)
    y += NICKNAME_LINE_HEIGHT_PX + NICKNAME_BOTTOM_MARGIN_PX

    spec.levelText?.takeIf { it.isNotEmpty() }?.let { level ->
        levelPaint.textAlign = Paint.Align.LEFT
        canvas.drawText(level, left, y + baselineInBox(levelPaint, LEVEL_LINE_HEIGHT_PX.toFloat()), levelPaint)
        y += LEVEL_LINE_HEIGHT_PX + LEVEL_BOTTOM_MARGIN_PX
    }

    if (spec.badges.isNotEmpty()) {
        var x = left
        var rowTop = y
        for (badge in spec.badges) {
            val badgeWidth = ceil(badgePaint.measureText(badge)).toInt() + 2 * BADGE_HORIZONTAL_PADDING_PX
            if (x > left && x + badgeWidth > right) {
                x = left
                rowTop += BADGE_HEIGHT_PX + BADGE_BOTTOM_MARGIN_PX
            }
            fillPaint.color = COLOR_BADGE_BG
            canvas.drawRoundRect(
                x, rowTop.toFloat(), x + badgeWidth, (rowTop + BADGE_HEIGHT_PX).toFloat(),
                BADGE_RADIUS_PX, BADGE_RADIUS_PX, fillPaint,
            )
            badgePaint.textAlign = Paint.Align.CENTER
            canvas.drawText(
                badge, x + badgeWidth / 2f,
                rowTop + baselineInBox(badgePaint, BADGE_HEIGHT_PX.toFloat()), badgePaint,
            )
            x += badgeWidth + BADGE_RIGHT_MARGIN_PX
        }
        y = rowTop + BADGE_HEIGHT_PX + BADGE_BOTTOM_MARGIN_PX + BADGE_ROW_BOTTOM_MARGIN_PX
    }

    // V29-B：签名框整行删除，页眉最后一行到虚线改走 HEADER_BOTTOM_MARGIN_PX 这一档留白
    return y + HEADER_BOTTOM_MARGIN_PX + DIVIDER_HEIGHT_PX
}

/** 分区标题带：section-background 拉伸铺满 (画布宽 − 48) × 80（x = 24），文字水平垂直居中 */
private fun drawBanner(
    canvas: Canvas,
    title: String,
    bannerPaint: Paint,
    sectionBg: Bitmap,
    top: Int,
    srcRect: Rect,
    dstRect: RectF,
) {
    drawStretch(
        sectionBg, canvas, top = top, left = PAGE_MARGIN_PX, right = canvas.width - PAGE_MARGIN_PX,
        height = BANNER_HEIGHT_PX, srcRect = srcRect, dstRect = dstRect,
    )
    if (title.isEmpty()) return
    // measureText 把最后一个字的字距也算进去 ⇒ 减掉半个字距再居中才是视觉居中
    val textWidth = bannerPaint.measureText(title) - BANNER_LETTER_SPACING_PX / 2f
    bannerPaint.textAlign = Paint.Align.LEFT
    canvas.drawText(
        title, (canvas.width - textWidth) / 2f, top + baselineInBox(bannerPaint, BANNER_HEIGHT_PX.toFloat()), bannerPaint,
    )
}

/**
 * 一栏：白盒 + 四边 2px 边框 + 表头行 + 斑马数据行。
 * 行间、列间一律无线（参考图 divide-y 的计算值是 0px）；斑马只覆盖表格内容宽，不铺满盒右侧空白。
 */
private fun drawBand(
    canvas: Canvas,
    spec: TableSpec,
    layout: TableLayout,
    bandLeft: Int,
    boxTop: Int,
    boxBottom: Int,
    firstRow: Int,
    lastRowExclusive: Int,
    headerPaint: Paint,
    indexPaint: Paint,
    bodyPaint: Paint,
    fillPaint: Paint,
) {
    val bandWidth = layout.bandWidthPx
    fillPaint.color = COLOR_TABLE_BG
    canvas.drawRoundRect(
        (bandLeft - TABLE_BORDER_PX).toFloat(), (boxTop - TABLE_BORDER_PX).toFloat(),
        (bandLeft + bandWidth + TABLE_BORDER_PX).toFloat(), (boxBottom + TABLE_BORDER_PX).toFloat(),
        TABLE_CORNER_RADIUS_PX, TABLE_CORNER_RADIUS_PX, fillPaint,
    )
    // 四边描边用 4 个矩形而非 Paint.Style.STROKE：RGB_565 下描边抗锯齿会发灰
    fillPaint.color = COLOR_BORDER_LINE
    val outerLeft = (bandLeft - TABLE_BORDER_PX).toFloat()
    val outerRight = (bandLeft + bandWidth + TABLE_BORDER_PX).toFloat()
    canvas.drawRect(outerLeft, (boxTop - TABLE_BORDER_PX).toFloat(), outerRight, boxTop.toFloat(), fillPaint)
    canvas.drawRect(outerLeft, boxBottom.toFloat(), outerRight, (boxBottom + TABLE_BORDER_PX).toFloat(), fillPaint)
    canvas.drawRect(outerLeft, boxTop.toFloat(), bandLeft.toFloat(), boxBottom.toFloat(), fillPaint)
    canvas.drawRect((bandLeft + bandWidth).toFloat(), boxTop.toFloat(), outerRight, boxBottom.toFloat(), fillPaint)

    // 表头行：全部居中（含首列 #）
    spec.columns.forEachIndexed { i, column ->
        drawCellText(
            canvas, headerPaint, column.header, bandLeft + layout.columnX[i], boxTop,
            layout.columnWidth[i], if (i == 0) CellAlign.CENTER else column.align, HEADER_HEIGHT_PX,
        )
    }

    val rowsStart = boxTop + HEADER_HEIGHT_PX
    var row = firstRow
    while (row < lastRowExclusive) {
        val line = row - firstRow
        val rowTop = rowsStart + line * ROW_HEIGHT_PX
        // 参考图 tbody tr:nth-child(odd) ⇒ 本栏第 1、3、5…个数据行填斑马色
        if (line % 2 == 0) {
            fillPaint.color = COLOR_ROW_STRIPE
            canvas.drawRect(
                bandLeft.toFloat(), rowTop.toFloat(),
                (bandLeft + bandWidth).toFloat(), (rowTop + ROW_HEIGHT_PX).toFloat(), fillPaint,
            )
        }
        val cells = spec.rows[row]
        cells.forEachIndexed { i, cell ->
            // nowrap：列宽已按该列最宽文本算出 ⇒ 单行直画，既不换行也不省略
            drawCellText(
                canvas, if (i == 0) indexPaint else bodyPaint, cell, bandLeft + layout.columnX[i],
                rowTop, layout.columnWidth[i], spec.columns[i].align, ROW_HEIGHT_PX,
            )
        }
        row++
    }
}

private fun drawCellText(
    canvas: Canvas,
    paint: Paint,
    text: String,
    columnLeft: Int,
    rowTop: Int,
    columnWidth: Int,
    align: CellAlign,
    rowHeight: Int,
) {
    if (text.isEmpty()) return
    val drawX = when (align) {
        // START 只用于首列 ⇒ 左内边距恒取 15（参考图 sm:pl-3）
        CellAlign.START -> {
            paint.textAlign = Paint.Align.LEFT
            (columnLeft + FIRST_CELL_LEFT_PADDING_PX).toFloat()
        }
        CellAlign.CENTER -> {
            paint.textAlign = Paint.Align.CENTER
            columnLeft + columnWidth / 2f
        }
        CellAlign.END -> {
            paint.textAlign = Paint.Align.RIGHT
            (columnLeft + columnWidth - CELL_PADDING_PX).toFloat()
        }
    }
    canvas.drawText(text, drawX, rowTop + baselineInBox(paint, rowHeight.toFloat()), paint)
}
