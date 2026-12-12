// P2-1：统计长图的**纯布局模型**——从 :app 的 TableImageRenderer.kt 下沉到 :shared（jvmSharedMain），
// 供 Android(Canvas) 与桌面(Skia) 两套渲染器共用同一套版式算术。零 android / 零 R / 零 Compose。
//
// 版式照抄参考导出图的实测规格（.task/dispatch/SPEC-export.md，源自 Alpiiine/gcg-plugin 的 gcg.html/css）。
// 关键模型：**HTML 表格自动布局** —— 单元格全部 whitespace-nowrap，
// 列宽 = 该列 max(表头宽, 各行该列文本宽) + 左右内边距，表格自然变宽，
// **永不换行、永不省略**（列宽与内容无关的旧实现会把长牌名折成「8+1」）。
// Android：画布宽由表格内容反推（[computeTableLayout]）。桌面：画布宽固定 1080
// （[computeFixedWidthTableLayout] 在自然列宽基础上等比分配剩余/超出宽度）。
//
// 字号直接按 px 定（不随屏幕密度），因为分享出去的图规格必须跨设备统一。

package com.gigi.tcg.ui.export

import kotlin.math.ceil

/** 文本测量注入：运行期用 Paint/Skia Font，JVM 单测用近似实现（CJK=字号，拉丁≈0.55×字号） */
fun interface TextMeasurer {
    fun measure(text: String, textSizePx: Float): Float
}

/** 单元格水平对齐：# 列 START，其余列 CENTER */
enum class CellAlign { START, CENTER, END }

/** 列定义；[minWidthPx] 是列宽下限（0 = 不设），用于内容测不出可用宽度时兜底 */
data class TableColumn(
    val header: String,
    val align: CellAlign,
    val minWidthPx: Int = 0,
)

/** 一张表的完整内容（页眉文案 + 表体） */
data class TableSpec(
    /** 分区标题带文字（角色牌数据 / 行动牌数据） */
    val title: String,
    /** 页眉第 1 行，形如 "Clin - 110526730" */
    val nickname: String,
    /** 页眉第 2 行，形如 "牌手等级 10"；null 时整行连同间距都不占 */
    val levelText: String?,
    /** 蓝底胶囊（已得/总数、场次、胜率） */
    val badges: List<String>,
    val columns: List<TableColumn>,
    /** 每行的单元格文本，每行长度必须 == columns.size */
    val rows: List<List<String>>,
    /** 导出日期；画在右上角 logo 正下方、右对齐到 logo 右缘（自成视觉组，不占页眉竖向流）；null 不画 */
    val exportDateText: String?,
    /** 页脚左半段（桌面 = GIGI 版本串；Android 为 null ⇒ 只画 [footerText]） */
    val footerBrand: String? = null,
    /** 页 footer 主文案（Android = 「七圣召唤」） */
    val footerText: String = "",
    /** 头部账户卡头像 URL（桌面 Skia 渲染用；Android 不画头像 ⇒ 恒 null） */
    val avatarUrl: String? = null,
)

/** 纯计算的布局结果（不引用 android.graphics，可 JVM 单测） */
data class TableLayout(
    /** 画布宽 = 表格内容宽 + 2×(24+2)，双栏再加 15px 栏间距（定宽模式 = 传入的画布宽） */
    val widthPx: Int,
    val heightPx: Int,
    /** 表格内容宽（双栏时 = 单栏宽 × 2，即两栏合计占用的内容宽） */
    val tableWidthPx: Int,
    /** 单栏表格内容宽 = 列宽之和（双栏时两栏共用同一套全局列宽 ⇒ 两栏等宽） */
    val bandWidthPx: Int,
    /** 各列左缘，相对表格内容区左缘 */
    val columnX: List<Int>,
    val columnWidth: List<Int>,
    val columnsPerBand: Int,
    /** 每栏行数（单栏 = rows.size；双栏 = ceil(rows.size/2)，第 2 栏取剩余） */
    val rowsPerBand: Int,
)

// ---- 表格本体：1:1 照抄参考图实测（字号 20、行高 50、内边距 10/15、斑马 #E2E8F0、无色线）----
const val TEXT_SIZE_BODY_PX = 20f
const val TEXT_SIZE_HEADER_PX = 20f
const val ROW_HEIGHT_PX = 50
const val HEADER_HEIGHT_PX = 50
const val CELL_PADDING_PX = 10

/** 首列左内边距（参考图 `sm:pl-3` 覆盖 `px-2`）；START 对齐只用于首列 */
const val FIRST_CELL_LEFT_PADDING_PX = 15

/** 页边距；表格盒边框 2px ⇒ 表格内容左缘 = 24 + 2 = 26（参考图实测） */
const val PAGE_MARGIN_PX = 24
const val TABLE_BORDER_PX = 2
const val TABLE_CORNER_RADIUS_PX = 6f

/** 双栏栏间距（参考图 `space-x-3`） */
const val BAND_GAP_PX = 15

// ---- 页眉（参考图数值整体 ×1.25，见 SPEC-export.md「我们的适配」第 2 条）----
const val HEADER_TOP_PADDING_PX = 40
const val NICKNAME_TEXT_SIZE_PX = 35f
const val NICKNAME_LINE_HEIGHT_PX = 40
const val NICKNAME_TOP_MARGIN_PX = 5
const val NICKNAME_BOTTOM_MARGIN_PX = 10
const val LEVEL_TEXT_SIZE_PX = 25f
const val LEVEL_LINE_HEIGHT_PX = 25
const val LEVEL_BOTTOM_MARGIN_PX = 25
const val BADGE_TEXT_SIZE_PX = 25f
const val BADGE_HEIGHT_PX = 45
const val BADGE_RADIUS_PX = 8f
const val BADGE_HORIZONTAL_PADDING_PX = 20
const val BADGE_RIGHT_MARGIN_PX = 20
const val BADGE_BOTTOM_MARGIN_PX = 13
const val BADGE_ROW_BOTTOM_MARGIN_PX = 8

/**
 * 页眉最后一行 → 分隔虚线顶 的留白。
 * V29-B 移除签名框后，这里接替原先 SIGNATURE_BOTTOM_MARGIN_PX 的 25（与 LEVEL_BOTTOM_MARGIN_PX
 * 同一档间距），保证「文字行结束」到「虚线」不会挤成一行。
 */
const val HEADER_BOTTOM_MARGIN_PX = 25
const val DIVIDER_HEIGHT_PX = 4

/** 分隔虚线左右缩进（参考图 `left/right: 28px`） */
const val DIVIDER_INSET_PX = 28
const val LOGO_WIDTH_PX = 225
const val LOGO_HEIGHT_PX = 75
const val LOGO_TOP_PX = 72
const val LOGO_RIGHT_INSET_PX = 40

/**
 * 日期顶 → logo 底 的间距。页眉流的间距档位是 5/10/13/25/28，日期要和 logo 成一组
 * （同组必须明显小于组间），故取次小档 8：小于 8 会蹭到 logo 下缘，大于 13 就散成两行独立信息。
 */
const val DATE_BELOW_LOGO_GAP_PX = 8

// ---- 分区标题带 / 日期 / 页脚 ----
const val BANNER_HEIGHT_PX = 80
const val BANNER_BOTTOM_MARGIN_PX = 30
const val BANNER_TEXT_SIZE_PX = 31f
const val BANNER_LETTER_SPACING_PX = 8f

/** 日期沿用页眉档字号（×1.25 后的 25px）：从独立行挪到 logo 下方后仍是弱化信息，不喧宾夺主 */
const val DATE_TEXT_SIZE_PX = 25f
const val FOOTER_TOP_MARGIN_PX = 67
const val FOOTER_LINE_HEIGHT_PX = 22
const val FOOTER_BOTTOM_MARGIN_PX = 22
const val FOOTER_TEXT_SIZE_PX = 15f

// ---- 头部账户卡头像（P2-1 桌面新增：Android 版不画头像，故无对位常量）----
/** 头像直径：与昵称行高 40 同档，视觉上与昵称成一组 */
const val AVATAR_SIZE_PX = 40
/** 头像右缘 → 昵称左缘 */
const val AVATAR_GAP_PX = 12

// ---- 颜色（ARGB，Android int 与 Skia color 共用同一组值）----
const val COLOR_PAGE_BG = 0xFFFAFAF9.toInt()
const val COLOR_TABLE_BG = 0xFFFFFFFF.toInt()
const val COLOR_ROW_STRIPE = 0xFFE2E8F0.toInt()

/** 页眉/表头/首列/标题带/页脚共用的暖灰棕（参考图 #675856） */
const val COLOR_MUTED_TEXT = 0xFF675856.toInt()
const val COLOR_BODY_TEXT = 0xFF111827.toInt()
const val COLOR_BADGE_BG = 0xFF4CA1F8.toInt()
const val COLOR_BADGE_TEXT = 0xFFFFFFFF.toInt()
const val COLOR_BORDER_LINE = 0xFFEBEBEB.toInt()

/** 头像占位底色（加载失败时画「昵称首字」的圆底） */
const val COLOR_AVATAR_FALLBACK_BG = 0xFFCFD8DC.toInt()

/**
 * 纯函数：算布局。**不引用任何 android.graphics 类型**。
 *
 * 列宽对**全部行**取 max（双栏时两栏共用同一套全局列宽 ⇒ 两栏等宽）；
 * 画布宽由列宽反推，调用方不能再指定（旧 `widthPx` 参数与 weight 拉伸模型一起删除）。
 *
 * @param twoColumnThreshold 行数超过它才分双栏
 */
fun computeTableLayout(
    spec: TableSpec,
    measurer: TextMeasurer,
    twoColumnThreshold: Int,
): TableLayout {
    require(twoColumnThreshold > 0) { "twoColumnThreshold must be positive, got $twoColumnThreshold" }
    require(spec.columns.isNotEmpty()) { "columns must not be empty" }
    spec.rows.forEachIndexed { index, row ->
        require(row.size == spec.columns.size) {
            "row #$index has ${row.size} cells but columns.size=${spec.columns.size}"
        }
    }

    val columnWidth = naturalColumnWidths(spec, measurer)
    val columnX = prefixSums(columnWidth)

    val twoColumn = spec.rows.size > twoColumnThreshold
    val columnsPerBand = if (twoColumn) 2 else 1
    val rowsPerBand = if (twoColumn) ceil(spec.rows.size / 2.0).toInt() else spec.rows.size

    val bandWidthPx = columnWidth.sum()
    // 画布宽 = 表格内容宽（双栏含两栏 + 栏间距）+ 两侧页边距与边框各 24+2
    val widthPx = bandWidthPx * columnsPerBand +
        (if (twoColumn) BAND_GAP_PX else 0) +
        2 * (PAGE_MARGIN_PX + TABLE_BORDER_PX)

    // 日期画在 logo 下方（绝对定位，与页眉左侧文字行、虚线都不重叠），不参与竖向流 ⇒ 不占高
    // 两栏各自成盒，行数可能差 1（奇数行）；高度按最高的那栏算 ⇒ 页脚位置与画布高都取 rowsPerBand
    val bandRows = minOf(rowsPerBand, spec.rows.size)
    // 竖向堆叠：页眉块 → 标题带 80 + mb 30 → 上边框 2 → 表头 50 → 数据行 → 下边框 2 → 页脚 111（67+22+22）
    val heightPx = computeHeaderBlockHeight(spec) + BANNER_HEIGHT_PX + BANNER_BOTTOM_MARGIN_PX +
        TABLE_BORDER_PX + HEADER_HEIGHT_PX + bandRows * ROW_HEIGHT_PX + TABLE_BORDER_PX +
        FOOTER_TOP_MARGIN_PX + FOOTER_LINE_HEIGHT_PX + FOOTER_BOTTOM_MARGIN_PX

    return TableLayout(
        widthPx = widthPx,
        heightPx = heightPx,
        tableWidthPx = bandWidthPx * columnsPerBand,
        bandWidthPx = bandWidthPx,
        columnX = columnX,
        columnWidth = columnWidth,
        columnsPerBand = columnsPerBand,
        rowsPerBand = rowsPerBand,
    )
}

/** 自然列宽：该列 max(表头, 各行) + 内边距，再与列下限取大（首列 15+10，其余 10+10） */
private fun naturalColumnWidths(spec: TableSpec, measurer: TextMeasurer): List<Int> =
    spec.columns.mapIndexed { i, column ->
        var textWidth = measurer.measure(column.header, TEXT_SIZE_HEADER_PX)
        for (row in spec.rows) {
            val w = measurer.measure(row[i], TEXT_SIZE_BODY_PX)
            if (w > textWidth) textWidth = w
        }
        // 测量值向上取整，宁宽半像素也不压字
        val padding = if (i == 0) FIRST_CELL_LEFT_PADDING_PX + CELL_PADDING_PX else 2 * CELL_PADDING_PX
        maxOf(ceil(textWidth).toInt() + padding, column.minWidthPx)
    }

private fun prefixSums(widths: List<Int>): List<Int> {
    val xs = ArrayList<Int>(widths.size)
    var x = 0
    for (w in widths) {
        xs.add(x)
        x += w
    }
    return xs
}

/**
 * 页眉块高（含顶部内边距与分隔虚线占位）：等级行/胶囊为空时整行连同间距都不占。
 * 虚线底 = 页眉块底。 供单测按同一口径核对画布总高。
 */
fun computeHeaderBlockHeight(spec: TableSpec): Int {
    var y = HEADER_TOP_PADDING_PX + NICKNAME_TOP_MARGIN_PX + NICKNAME_LINE_HEIGHT_PX + NICKNAME_BOTTOM_MARGIN_PX
    if (!spec.levelText.isNullOrEmpty()) y += LEVEL_LINE_HEIGHT_PX + LEVEL_BOTTOM_MARGIN_PX
    if (spec.badges.isNotEmpty()) y += BADGE_HEIGHT_PX + BADGE_BOTTOM_MARGIN_PX + BADGE_ROW_BOTTOM_MARGIN_PX
    return y + HEADER_BOTTOM_MARGIN_PX + DIVIDER_HEIGHT_PX
}

/**
 * 截断超长文本（可 JVM 单测：测量器由参数注入）。
 * 未超长时原样返回；超长时二分找最长的能放下「前缀 + …」的截断点。
 * 🔴 Android 表格本体不用它（nowrap 模型下画布由内容撑开）；桌面定宽 1080 在
 * 「自然宽度 > 画布」这种极端输入下用它兜底，保证不出界。
 */
fun ellipsize(text: String, maxWidthPx: Float, measure: (String) -> Float): String {
    if (text.isEmpty() || measure(text) <= maxWidthPx) return text
    if (maxWidthPx <= 0f) return ""
    var lo = 0
    var hi = text.length - 1
    var best = -1
    while (lo <= hi) {
        val mid = (lo + hi) / 2
        if (measure(text.substring(0, mid) + ELLIPSIS) <= maxWidthPx) {
            best = mid
            lo = mid + 1
        } else {
            hi = mid - 1
        }
    }
    return if (best >= 0) text.substring(0, best) + ELLIPSIS else ELLIPSIS
}

const val ELLIPSIS: String = "…"

/** 定宽长图的默认画布宽（P2-1 交付口径：1080px） */
const val STATS_CANVAS_WIDTH_PX = 1080

/** 双栏模式下每栏的最小宽度：半宽低于它就退单栏（避免把表格压成不可读的细条） */
const val MIN_TWO_COLUMN_BAND_PX = 300

/** 定宽模式下表格可用的内容宽 = 画布宽 − 两侧页边距与边框 */
fun statsContentWidthPx(canvasWidthPx: Int = STATS_CANVAS_WIDTH_PX): Int =
    canvasWidthPx - 2 * (PAGE_MARGIN_PX + TABLE_BORDER_PX)

/**
 * 桌面定宽布局：先按内容算自然列宽，再把列宽**等比伸缩到画布可用宽**。
 *
 * 为什么不直接复用 [computeTableLayout] 的「内容驱动宽度」：桌面导出是分享用的定宽长图
 * （1080px），画布不能随牌名长度飘。伸缩只动列宽，**字号/行高/内边距/圆角/间距一律不变**
 * —— 与 Android 版的像素规格仍逐项一致，只是列宽按比例吃掉（或补上）剩余空间。
 *
 * 双栏规则：**与 Android 同一判据**（行数 > 阈值即双栏），但每栏要挤进半宽
 * （`(内容宽 − 15) / 2`）⇒ 列宽等比压缩。压缩会让部分单元格放不下文字，此时按
 * 「溢出单元格数 ≤ 单元格总数 5%」判断：可接受就保留双栏（页高与 Android 一致），
 * 否则退回单栏（宁可长也不截断牌名：Android 靠画布变宽做到这点，桌面定宽只能二选一）。
 * 半宽小于 [MIN_TWO_COLUMN_BAND_PX] 时同样退单栏。
 * 极端超宽（单栏自然宽 > 内容宽）时按比例压缩，渲染层对放不下的单元格做 ellipsize 兜底。
 */
fun computeFixedWidthTableLayout(
    spec: TableSpec,
    measurer: TextMeasurer,
    canvasWidthPx: Int = STATS_CANVAS_WIDTH_PX,
    twoColumnThreshold: Int,
): TableLayout {
    val natural = computeTableLayout(spec, measurer, twoColumnThreshold)
    val content = statsContentWidthPx(canvasWidthPx)
    require(content > 0) { "canvasWidthPx 过小：$canvasWidthPx" }

    val naturalWidths = natural.columnWidth
    var columnsPerBand = natural.columnsPerBand
    var bandTarget = content
    var scaled = scaleWidthsTo(naturalWidths, bandTarget)
    if (columnsPerBand == 2) {
        val half = (content - BAND_GAP_PX) / 2
        val halfScaled = scaleWidthsTo(naturalWidths, half)
        val tolerable = (spec.rows.size * spec.columns.size / 20).coerceAtLeast(1)
        columnsPerBand = if (half >= MIN_TWO_COLUMN_BAND_PX &&
            overflowingCellCount(spec, measurer, halfScaled) <= tolerable
        ) 2 else 1
        if (columnsPerBand == 2) {
            bandTarget = half
            scaled = halfScaled
        }
    }
    val rowsPerBand = if (columnsPerBand == 2) ceil(spec.rows.size / 2.0).toInt() else spec.rows.size
    val bandRows = minOf(rowsPerBand, spec.rows.size)
    val heightPx = computeHeaderBlockHeight(spec) + BANNER_HEIGHT_PX + BANNER_BOTTOM_MARGIN_PX +
        TABLE_BORDER_PX + HEADER_HEIGHT_PX + bandRows * ROW_HEIGHT_PX + TABLE_BORDER_PX +
        FOOTER_TOP_MARGIN_PX + FOOTER_LINE_HEIGHT_PX + FOOTER_BOTTOM_MARGIN_PX

    return TableLayout(
        widthPx = canvasWidthPx,
        heightPx = heightPx,
        tableWidthPx = bandTarget * columnsPerBand,
        bandWidthPx = bandTarget,
        columnX = prefixSums(scaled),
        columnWidth = scaled,
        columnsPerBand = columnsPerBand,
        rowsPerBand = rowsPerBand,
    )
}

/**
 * 把一组自然列宽等比缩放到目标总宽：先按比例、再取整、误差全给最后一列，
 * 保证 `sum(result) == target`（否则表格盒右缘会与内容差 1~2px，视觉上是条毛边）。
 * 每列不低于表头宽 + 最小内边距的一半，避免极端输入把某列压成 0。
 */
private fun scaleWidthsTo(naturalWidths: List<Int>, target: Int): List<Int> {
    val naturalSum = naturalWidths.sum()
    if (naturalWidths.isEmpty()) return emptyList()
    if (naturalSum <= 0) {
        // 全部列自然宽为 0（空表头 + 空数据）：平均分，保证 1080 画布仍有完整表盒
        val each = target / naturalWidths.size
        return naturalWidths.mapIndexed { i, _ -> if (i == naturalWidths.lastIndex) target - each * i else each }
    }
    val scaled = naturalWidths.map { w -> (w.toDouble() * target / naturalSum).toInt().coerceAtLeast(1) }
    val drift = target - scaled.sum()
    return scaled.mapIndexed { i, w -> if (i == scaled.lastIndex) (w + drift).coerceAtLeast(1) else w }
}

/** 给定列宽下，文字超出行内可用宽（列宽 − 内边距）的单元格个数（表头 + 数据行） */
private fun overflowingCellCount(spec: TableSpec, measurer: TextMeasurer, widths: List<Int>): Int {
    if (widths.size != spec.columns.size) return Int.MAX_VALUE
    var count = 0
    spec.columns.forEachIndexed { i, column ->
        if (measurer.measure(column.header, TEXT_SIZE_HEADER_PX) > cellTextWidthPx(i, widths[i])) count++
    }
    for (row in spec.rows) {
        row.forEachIndexed { i, text ->
            if (measurer.measure(text, TEXT_SIZE_BODY_PX) > cellTextWidthPx(i, widths[i])) count++
        }
    }
    return count
}

private fun cellTextWidthPx(columnIndex: Int, columnWidthPx: Int): Int =
    columnWidthPx - CELL_PADDING_PX - (if (columnIndex == 0) FIRST_CELL_LEFT_PADDING_PX else CELL_PADDING_PX)
