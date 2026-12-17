// P2-2：卡组图的**纯布局模型**（Android 对位 = app/ui/export/DeckImageExport.kt，本文件即其下沉版）。
//
// 为什么要下沉：Android 用 Canvas 画、桌面用 org.jetbrains.skia 画，但**版式必须只有一份**，
// 否则两端的网格节奏、页脚墨迹、分区标题位置一定会漂。这里只做算术与字符串，
// 不引用 android.graphics / skia，两端渲染层都按 [DeckImageLayout] 的矩形照抄。
//
// 🔴 与 Android 唯一的差别是**画布宽可变**（Android 750 / 桌面 1080）：
// 所有尺寸都写在 750 基准档，[computeDeckImageLayout] 按 `canvasWidthPx / 750` 等比换算，
// 750 输入得到与下沉前**逐像素相同**的结果（回归由 :app 既有 DeckImageExportTest 与
// :shared 的 deck 单测双向锁）。
// 🔴 版式数值来源（官方参考图 1200×1630，面板 900 → 画布 750 系数 5/6）：
// 角色牌 120×200、行动牌 96×160（6 列铺满 646 内容宽）、行列间距 14、分区标题金棕 #84603D、
// 纸面米白 #DBD5CE、页脚两行 UID/昵称贴网格左缘、卡组名贴网格右缘同基线。
package com.gigi.tcg.ui.export

import com.gigi.tcg.data.model.GcgDeckCard
import kotlin.math.ceil
import kotlin.math.roundToInt

// ---- 画布 ----

/** Android 出图宽（设计基准档，全部常量都写在这一档） */
const val DECK_DESIGN_CANVAS_WIDTH_PX = 750

/** Android 卡组图宽（与 [DECK_DESIGN_CANVAS_WIDTH_PX] 同值，保留旧名字给 app 调用点） */
const val DECK_CANVAS_WIDTH_PX = DECK_DESIGN_CANVAS_WIDTH_PX

/**
 * 桌面卡组图宽。
 *
 * 🔴 2026-12-15 用户要求「Windows 导出图严格对齐安卓版」：此前桌面是 1080（×1.44），
 * 与 Android 750 出图并排看字号/描边/占位比例都对不上。这里直接取同一档 750，
 * 两端从此逐像素同源（差异只剩编码格式，见 DesktopDeckExport 的落盘注释）。
 */
const val DECK_DESKTOP_CANVAS_WIDTH_PX = DECK_DESIGN_CANVAS_WIDTH_PX

// ---- 分区与网格（750 基准档） ----

const val DECK_BODY_PADDING_TOP_PX = 30
const val DECK_BODY_PADDING_SIDE_PX = 30
const val DECK_GROUP_PADDING_SIDE_PX = 22

/** 角色牌恒 3 张（参考图与实测都是 3），超出钳制、不足按实际数居中 */
const val DECK_ROLE_CARD_COUNT = 3

/** 行动牌网格恒 6 列（参考图 6 列），行数 = ceil(张数/6) 自动增长 */
const val DECK_ACTION_GRID_COLUMNS = 6

/**
 * 一副合法卡组的行动牌张数：七圣召唤要求 **3 角色 + 30 行动**，
 * 接口给的是按种类去重的列表（`num` 才是张数）⇒ 版式按 6 列 × 5 行 = 30 格铺满，
 * 不满 30 时末行留空占位（压缩网格会把「这牌组不合法」掩盖掉）。
 */
const val DECK_ACTION_FULL_DECK_COUNT = 30

/** 行动牌网格行数：合法卡组恒 5 行；不满 30 时向上取整并留空占位 */
fun actionGridRows(actionCount: Int): Int =
    ((actionCount.coerceAtLeast(0) + DECK_ACTION_GRID_COLUMNS - 1) / DECK_ACTION_GRID_COLUMNS).coerceAtLeast(1)

const val DECK_ROLE_CARD_WIDTH_PX = 120
const val DECK_ROLE_CARD_HEIGHT_PX = 200
const val DECK_ACTION_CARD_WIDTH_PX = 96
const val DECK_ACTION_CARD_HEIGHT_PX = 160
const val DECK_CARD_GRID_GAP_PX = 14

/** 卡面宽高比：接口图 URL 自带 `resize,m_fixed,h_275,w_160` */
const val DECK_CARD_FACE_RATIO = 275f / 160f

fun deckCardHeightPx(widthPx: Int): Int = (widthPx * DECK_CARD_FACE_RATIO).roundToInt()

// ---- 文字与间距（750 基准档） ----

const val DECK_PILL_TEXT_PX = 22
const val DECK_GROUP_LABEL_TEXT_PX = 22
const val DECK_GROUP_LABEL_HEIGHT_PX = 20
const val DECK_TOP_MARGIN_PX = 24
const val DECK_TITLE_LINE_HEIGHT_PX = 44
const val DECK_AUTHOR_LINE_HEIGHT_PX = 30
const val DECK_DESC_LINE_HEIGHT_PX = 28
const val DECK_PILL_HEIGHT_PX = 40
const val DECK_PILL_GAP_PX = 12
const val DECK_PILL_H_PADDING_PX = 20
const val DECK_TITLE_TO_CARDS_GAP_PX = 20
const val DECK_ROLE_TO_ACTION_GAP_PX = 56
const val DECK_UID_LINE_HEIGHT_PX = 26
const val DECK_UID_LINE_GAP_PX = 6

/** 页脚 UID/昵称/卡组名字号（参考图量得 20px@750，墨迹高 13~14px） */
const val DECK_FOOTER_TEXT_PX = 20
const val DECK_FOOTER_HEIGHT_PX = DECK_UID_LINE_HEIGHT_PX * 2 + DECK_UID_LINE_GAP_PX + 32
const val DECK_PLACEHOLDER_TEXT_PX = 20

// ---- 配色（参考图 PIL 采样值；导出图不跟随应用主题，写死） ----

const val DECK_COLOR_PAPER_BG = 0xFFDBD5CE.toInt()
const val DECK_COLOR_SECTION_TITLE = 0xFF84603D.toInt()
const val DECK_COLOR_CORNER_DECO = 0xFFBCAF9E.toInt()
const val DECK_COLOR_PANEL_BORDER = 0xFFB7A98F.toInt()
const val DECK_COLOR_PANEL_BORDER_INNER = 0xFFCDC2AF.toInt()
const val DECK_COLOR_FOOTER_TEXT = 0xFF6E5744.toInt()
const val DECK_COLOR_PILL_TEXT = 0xFF8A6C4A.toInt()
const val DECK_COLOR_PLACEHOLDER_BG = 0xFFEAE0CD.toInt()
const val DECK_COLOR_PLACEHOLDER_BORDER = 0xFFD8C9AE.toInt()

/** 一张牌的面：渲染只用图 URL 与名字（都可能为 null / 空串） */
data class DeckCardFace(val name: String?, val imageUrl: String?)

/** 导出图的全部文字与牌面内容（纯数据，JVM 可直接断言） */
data class DeckImageSpec(
    val title: String,
    val authorText: String,
    val pills: List<String>,
    val descText: String,
    val roleLabel: String,
    val actionLabel: String,
    val brandText: String,
    /** 页脚右下角多行（胜冠卡组两行）；空 = 单行 [title] */
    val footerTitleLines: List<String> = emptyList(),
    val roleCards: List<DeckCardFace>,
    val actionCards: List<DeckCardFace>,
    /** 页脚左下角 UID（Android 由 session 注入；桌面同） */
    val uid: String? = null,
    /** 页脚品牌行开关；默认空串 = 不画。S2 起桌面导出不再喂品牌串，与 Android 同口径 */
    val footerBrandLine: String = "",
)

/** 一张牌在图上的落位 */
data class DeckCardSlot(val xPx: Int, val yPx: Int, val widthPx: Int, val heightPx: Int)

/** 标签条上的一枚胶囊（已折行） */
data class DeckPill(val text: String, val xPx: Int, val yPx: Int, val widthPx: Int, val heightPx: Int)

/** 纯计算的版式结果（不引用平台绘图 API），绘制层只按这里的矩形照抄 */
data class DeckImageLayout(
    val widthPx: Int,
    val heightPx: Int,
    /** 画布宽 / 750，渲染层画字号与描边时用 */
    val scale: Float,
    val textLeftPx: Int,
    val textContentWidthPx: Int,
    val cardsLeftPx: Int,
    val cardsContentWidthPx: Int,
    val titleTopPx: Int,
    val authorTopPx: Int?,
    val pills: List<DeckPill>,
    val descTopPx: Int,
    val roleLabelTopPx: Int?,
    val actionLabelTopPx: Int?,
    val roleSlots: List<DeckCardSlot>,
    val actionSlots: List<DeckCardSlot>,
    val roleCardWidthPx: Int,
    val roleCardHeightPx: Int,
    val actionCardWidthPx: Int,
    val actionCardHeightPx: Int,
    val footerTopPx: Int,
    val footerLeftPx: Int,
    val footerRightPx: Int,
    // 以下为随画布缩放的文字尺寸（渲染层直接读，不再自己乘比例）
    val sectionTitleTextPx: Int,
    val sectionTitleBoxHeightPx: Int,
    val footerTextPx: Int,
    val footerLineHeightPx: Int,
    val placeholderTextPx: Int,
    val bodyPaddingTopPx: Int,
    val topMarginPx: Int,
    val footerHeightPx: Int,
    /** 页脚品牌行基线（相对 [footerTopPx]）；0 = 不画 */
    val footerBrandBaselinePx: Int,
    /** 品牌行上方分隔线的 y（相对画布顶）；0 = 不画 */
    val footerDividerTopPx: Int,
    /**
     * 补满模板的**空位**：不满 3 张角色 / 30 张行动时，缺的格子在图上画虚线框
     * （2026-12-15 用户口径：「完整占位模板，留虚线绘制」）。
     *
     * 版式上这些格子与 [roleSlots] / [actionSlots] 同一套网格坐标，只是不带牌面：
     * 满编卡组（3+30）时恒为空列表，因此对既有出图零影响。
     */
    val emptySlots: List<DeckCardSlot> = emptyList(),
)

/** 角色牌张数判据：恒钳制到 [0, 3] */
fun characterCardCount(size: Int): Int = size.coerceIn(0, DECK_ROLE_CARD_COUNT)

/**
 * 纯函数：算版式。[canvasWidthPx] 缺省 750（Android）；桌面传
 * [DECK_DESKTOP_CANVAS_WIDTH_PX]。所有 750 基准常量乘 `s = canvasWidthPx / 750` 后取整。
 */
fun computeDeckImageLayout(
    spec: DeckImageSpec,
    measurer: TextMeasurer,
    canvasWidthPx: Int = DECK_CANVAS_WIDTH_PX,
): DeckImageLayout {
    val s = canvasWidthPx.toFloat() / DECK_DESIGN_CANVAS_WIDTH_PX
    fun d(base: Int): Int = (base * s).roundToInt()

    val bodyTop = d(DECK_BODY_PADDING_TOP_PX)
    val bodySide = d(DECK_BODY_PADDING_SIDE_PX)
    val groupPad = d(DECK_GROUP_PADDING_SIDE_PX)
    val textLeftPx = bodySide
    val textContentWidthPx = canvasWidthPx - 2 * bodySide
    val cardsLeftPx = textLeftPx + groupPad
    val cardsContentWidthPx = canvasWidthPx - 2 * cardsLeftPx

    val roleCardWidthPx = d(DECK_ROLE_CARD_WIDTH_PX)
    val roleCardHeightPx = d(DECK_ROLE_CARD_HEIGHT_PX)
    val actionCardWidthPx = d(DECK_ACTION_CARD_WIDTH_PX)
    val actionCardHeightPx = d(DECK_ACTION_CARD_HEIGHT_PX)
    val gridGap = d(DECK_CARD_GRID_GAP_PX)
    val sectionTitleBox = d(DECK_GROUP_LABEL_HEIGHT_PX)
    val titleToCards = d(DECK_TITLE_TO_CARDS_GAP_PX)

    var y = bodyTop
    val titleTopPx = y
    if (spec.title.isNotEmpty()) {
        y += d(DECK_TITLE_LINE_HEIGHT_PX)
        if (spec.authorText.isNotEmpty()) y += d(6)
    }
    val authorTopPx: Int? = if (spec.authorText.isNotEmpty()) {
        val top = y
        y += d(DECK_AUTHOR_LINE_HEIGHT_PX)
        top
    } else {
        null
    }
    var pills = emptyList<DeckPill>()
    if (spec.pills.any { it.isNotBlank() }) {
        y += d(8)
        pills = layoutDeckPills(spec.pills, measurer, textLeftPx, textContentWidthPx, y, s)
        y = pills.last().yPx + pills.last().heightPx + d(9)
    }
    val descTopPx = y

    // 角色 / 行动牌两段网格的纯几何（不依赖 TextMeasurer）：渲染与图片识别共用同一份计算，
    // 以后调整卡牌尺寸 / 间距 / 顶部偏移时，识别槽位自动跟随，不会各写一套导致漂移。
    val roleCount = characterCardCount(spec.roleCards.size)
    val hasAction = spec.actionCards.isNotEmpty()
    val grid = computeDeckCardGrid(
        canvasWidthPx = canvasWidthPx,
        roleCount = roleCount,
        actionCount = spec.actionCards.size,
    )
    val roleLabelTopPx = grid.roleLabelTopPx
    val roleCells = grid.roleCells
    val roleSlots = grid.roleSlots

    val actionLabelTopPx = grid.actionLabelTopPx
    val actionCells = grid.actionCells
    val actionSlots = grid.actionSlots
    val emptySlots = roleCells.drop(roleCount) + actionCells.drop(spec.actionCards.size)

    // 画布高度按合法卡组的 5 行算（3+30 规则），不满 30 时末行留空占位
    val actionRows = maxOf(actionGridRows(spec.actionCards.size), actionGridRows(DECK_ACTION_FULL_DECK_COUNT))
    val actionBlockHeightPx = actionRows * actionCardHeightPx +
        (actionRows - 1).coerceAtLeast(0) * gridGap

    val lastBottom = if (hasAction) {
        (actionLabelTopPx ?: y) + sectionTitleBox + titleToCards + actionBlockHeightPx
    } else {
        roleSlots.lastOrNull()?.let { it.yPx + it.heightPx } ?: y
    }

    // 页脚左右缘 = 行动牌网格的实际左右缘（参考图实测：UID 墨迹左缘 52 == 网格左缘 52，
    // 卡组名墨迹右缘 697 == 网格右缘 697）⇒ 直接取网格块边界，墨迹贴齐后逐像素同源。
    val gridBlockWidth = DECK_ACTION_GRID_COLUMNS * actionCardWidthPx + (DECK_ACTION_GRID_COLUMNS - 1) * gridGap
    val gridLeft = (canvasWidthPx - gridBlockWidth) / 2
    val footerLeftPx = if (hasAction) gridLeft else cardsLeftPx
    val footerRightPx = if (hasAction) gridLeft + gridBlockWidth else cardsLeftPx + cardsContentWidthPx

    val footerTopPx = lastBottom + bodyTop
    val footerHeightPx = d(DECK_FOOTER_HEIGHT_PX)
    val footerLineHeightPx = d(DECK_UID_LINE_HEIGHT_PX)
    // 品牌行：页脚两行文字下方再留 8px，画一行 20→scaled 的弱化文案（桌面新增）
    val hasBrand = spec.footerBrandLine.isNotBlank()
    val brandDividerTop = if (hasBrand) footerTopPx + d(DECK_UID_LINE_HEIGHT_PX) * 2 + d(DECK_UID_LINE_GAP_PX) + d(6) else 0
    // 品牌行基线与分隔线都按「相对 footerTopPx」给出，渲染层只做 footerTopPx + 偏移
    val brandBaselineRel = if (hasBrand) (brandDividerTop - footerTopPx) + d(10) + d(DECK_UID_LINE_HEIGHT_PX) else 0
    val heightPx = if (hasBrand) footerTopPx + brandBaselineRel + d(20) else footerTopPx + footerHeightPx

    return DeckImageLayout(
        widthPx = canvasWidthPx,
        heightPx = heightPx,
        scale = s,
        textLeftPx = textLeftPx,
        textContentWidthPx = textContentWidthPx,
        cardsLeftPx = cardsLeftPx,
        cardsContentWidthPx = cardsContentWidthPx,
        titleTopPx = titleTopPx,
        authorTopPx = authorTopPx,
        pills = pills,
        descTopPx = descTopPx,
        roleLabelTopPx = roleLabelTopPx,
        actionLabelTopPx = actionLabelTopPx,
        roleSlots = roleSlots,
        actionSlots = actionSlots,
        roleCardWidthPx = roleCardWidthPx,
        roleCardHeightPx = roleCardHeightPx,
        actionCardWidthPx = actionCardWidthPx,
        actionCardHeightPx = actionCardHeightPx,
        footerTopPx = footerTopPx,
        footerLeftPx = footerLeftPx,
        footerRightPx = footerRightPx,
        sectionTitleTextPx = d(DECK_GROUP_LABEL_TEXT_PX),
        sectionTitleBoxHeightPx = sectionTitleBox,
        footerTextPx = d(DECK_FOOTER_TEXT_PX),
        footerLineHeightPx = footerLineHeightPx,
        placeholderTextPx = d(DECK_PLACEHOLDER_TEXT_PX),
        bodyPaddingTopPx = bodyTop,
        topMarginPx = d(DECK_TOP_MARGIN_PX),
        footerHeightPx = footerHeightPx,
        footerBrandBaselinePx = brandBaselineRel,
        footerDividerTopPx = brandDividerTop,
        emptySlots = emptySlots,
    )
}

/** 角色 / 行动牌两段网格的纯几何（不依赖 TextMeasurer；渲染与卡组图识别共用） */
data class DeckCardGrid(
    val roleCardWidthPx: Int,
    val roleCardHeightPx: Int,
    val actionCardWidthPx: Int,
    val actionCardHeightPx: Int,
    val roleLabelTopPx: Int?,
    /** 角色模板格（固定 3 格，含空位） */
    val roleCells: List<DeckCardSlot>,
    /** 实际角色牌槽位（取前 [roleCount] 格） */
    val roleSlots: List<DeckCardSlot>,
    val actionLabelTopPx: Int?,
    /** 行动牌模板格（满编按 30 格铺，含空位） */
    val actionCells: List<DeckCardSlot>,
    /** 实际行动牌槽位（取前 [actionCount] 格） */
    val actionSlots: List<DeckCardSlot>,
)

/**
 * 与 [computeDeckImageLayout] 同源的纯槽位几何。
 * 750 档满编（3+30）时与导出图逐像素对齐（角色 x=181 起每 134、y=64；行动 x=52 起每 110、y=360）。
 * 图片识别直接用本函数算固定版式槽位，不另抄一份常量。
 */
fun computeDeckCardGrid(
    canvasWidthPx: Int = DECK_CANVAS_WIDTH_PX,
    roleCount: Int = DECK_ROLE_CARD_COUNT,
    actionCount: Int = DECK_ACTION_FULL_DECK_COUNT,
): DeckCardGrid {
    val s = canvasWidthPx.toFloat() / DECK_DESIGN_CANVAS_WIDTH_PX
    fun d(base: Int): Int = (base * s).roundToInt()
    val roleCardWidthPx = d(DECK_ROLE_CARD_WIDTH_PX)
    val roleCardHeightPx = d(DECK_ROLE_CARD_HEIGHT_PX)
    val actionCardWidthPx = d(DECK_ACTION_CARD_WIDTH_PX)
    val actionCardHeightPx = d(DECK_ACTION_CARD_HEIGHT_PX)
    val gridGap = d(DECK_CARD_GRID_GAP_PX)
    val sectionTitleBox = d(DECK_GROUP_LABEL_HEIGHT_PX)
    val titleToCards = d(DECK_TITLE_TO_CARDS_GAP_PX)

    val safeRoleCount = roleCount.coerceIn(0, DECK_ROLE_CARD_COUNT)
    val safeActionCount = actionCount.coerceAtLeast(0)
    val hasRole = safeRoleCount > 0
    val hasAction = safeActionCount > 0

    var y = d(DECK_TOP_MARGIN_PX)
    val roleLabelTopPx = if (hasRole) y else null
    if (hasRole) y += sectionTitleBox + titleToCards
    val roleCells = if (hasRole) {
        centeredDeckGrid(
            count = DECK_ROLE_CARD_COUNT,
            topPx = y,
            cardWidthPx = roleCardWidthPx,
            cardHeightPx = roleCardHeightPx,
            columns = DECK_ROLE_CARD_COUNT,
            gapPx = gridGap,
            canvasWidthPx = canvasWidthPx,
        )
    } else {
        emptyList()
    }
    val roleSlots = roleCells.take(safeRoleCount)

    y = roleCells.lastOrNull()?.let { it.yPx + it.heightPx } ?: d(DECK_TOP_MARGIN_PX)
    if (hasRole) y += d(DECK_ROLE_TO_ACTION_GAP_PX)
    val actionLabelTopPx = if (hasAction) y else null
    if (hasAction) y += sectionTitleBox + titleToCards
    val actionCellCount = if (hasAction) maxOf(safeActionCount, DECK_ACTION_FULL_DECK_COUNT) else 0
    val actionCells = centeredDeckGrid(
        count = actionCellCount,
        topPx = y,
        cardWidthPx = actionCardWidthPx,
        cardHeightPx = actionCardHeightPx,
        columns = DECK_ACTION_GRID_COLUMNS,
        gapPx = gridGap,
        canvasWidthPx = canvasWidthPx,
    )
    val actionSlots = actionCells.take(safeActionCount)
    return DeckCardGrid(
        roleCardWidthPx = roleCardWidthPx,
        roleCardHeightPx = roleCardHeightPx,
        actionCardWidthPx = actionCardWidthPx,
        actionCardHeightPx = actionCardHeightPx,
        roleLabelTopPx = roleLabelTopPx,
        roleCells = roleCells,
        roleSlots = roleSlots,
        actionLabelTopPx = actionLabelTopPx,
        actionCells = actionCells,
        actionSlots = actionSlots,
    )
}

/**
 * 网格：[columns] 列等距排布，整块在画布内水平居中（参考图两组牌都居中，末行不拉宽）。
 * 750 档下 6 列恰好铺满 646 内容宽（52..698），与参考图逐像素一致；
 * 1080 档宽度按 1.44 取整（138×6 + 20×5 = 928，居中后 76..1004）。
 */
private fun centeredDeckGrid(
    count: Int,
    topPx: Int,
    cardWidthPx: Int,
    cardHeightPx: Int,
    columns: Int,
    gapPx: Int,
    canvasWidthPx: Int,
): List<DeckCardSlot> {
    if (count <= 0) return emptyList()
    val cols = columns.coerceAtLeast(1)
    val blockWidth = cols * cardWidthPx + (cols - 1) * gapPx
    val left = (canvasWidthPx - blockWidth) / 2
    return List(count) { index ->
        DeckCardSlot(
            xPx = left + (index % cols) * (cardWidthPx + gapPx),
            yPx = topPx + (index / cols) * (cardHeightPx + gapPx),
            widthPx = cardWidthPx,
            heightPx = cardHeightPx,
        )
    }
}

/** 标签条折行：单枚胶囊超过一行宽就自己截断（[ellipsize]），绝不撑破画布 */
private fun layoutDeckPills(
    labels: List<String>,
    measurer: TextMeasurer,
    leftPx: Int,
    contentWidthPx: Int,
    topPx: Int,
    s: Float,
): List<DeckPill> {
    val usable = labels.filter { it.isNotBlank() }
    if (usable.isEmpty()) return emptyList()
    val textPx = DECK_PILL_TEXT_PX * s
    val padH = (DECK_PILL_H_PADDING_PX * s).roundToInt()
    val pillHeight = (DECK_PILL_HEIGHT_PX * s).roundToInt()
    val pillGap = (DECK_PILL_GAP_PX * s).roundToInt()
    val out = ArrayList<DeckPill>(usable.size)
    var x = leftPx
    var rowTop = topPx
    for (label in usable) {
        val textWidth = ceil(measurer.measure(label, textPx))
        val preferred = (textWidth + 2 * padH).toInt()
        val width = minOf(preferred, contentWidthPx)
        if (x > leftPx && x + width > leftPx + contentWidthPx) {
            x = leftPx
            rowTop += pillHeight + pillGap
        }
        val text = if (preferred > contentWidthPx) {
            val budget = (contentWidthPx - 2 * padH).toFloat()
            ellipsize(label, budget) { measurer.measure(it, textPx) }
        } else {
            label
        }
        out += DeckPill(text, x, rowTop, width, pillHeight)
        x += width + pillGap
    }
    return out
}

/** 按 `num` 展开成独立格（接口的 action_cards 按种类去重，num 才是张数；缺失/≤0 视为 1） */
fun expandActionCardsByCount(cards: List<GcgDeckCard>): List<DeckCardFace> =
    cards.flatMap { card ->
        val copies = (card.num ?: 1).coerceAtLeast(1)
        List(copies) { DeckCardFace(card.name, card.image) }
    }

/**
 * 页脚两行：`UID:<id>` + 昵称（昵称取 authorText 去掉「分享人：」前缀后的值）。
 * 参考图左下正是这两行、行距 26（750 档），实测算出的墨迹行 1258..1271 / 1284..1297。
 */
fun deckFooterLines(authorText: String, uid: String?): List<String> {
    val name = authorText.substringAfter("：").ifBlank { authorText.trim() }
    val lines = ArrayList<String>(2)
    uid?.takeIf { it.isNotBlank() }?.let { lines += "UID:$it" }
    if (name.isNotBlank()) lines += name
    return lines
}

/** 页脚左列：让墨迹**左缘**贴 [edgePx]，返回 drawText 的 origin X（字面有 left side bearing） */
fun deckFooterTextOriginX(edgePx: Int, inkLeftPx: Float): Float = edgePx - inkLeftPx

/** 页脚右列：让墨迹**右缘**贴 [edgePx]，返回 drawText 的 origin X（配合左对齐绘制） */
fun deckFooterTextOriginXRight(edgePx: Int, inkRightPx: Float): Float = edgePx - inkRightPx

private const val MAX_DECK_BASE_NAME_CHARS = 60
private val DECK_ILLEGAL_FILE_NAME_CHARS = Regex("[\\\\/:*?\"<>|\\p{Cntrl}]")

/** 与 CardImageSaver 同一套非法字符表（清洗口径锁在单测里） */
fun sanitizeDeckFileName(raw: String): String =
    DECK_ILLEGAL_FILE_NAME_CHARS.replace(raw, "_").trim().trimEnd('.').take(MAX_DECK_BASE_NAME_CHARS)

/** 导出文件名 base：`<label>_<牌组名>_<日期>`（后缀由平台按压缩格式补） */
fun deckExportBaseName(deckLabel: String, deckName: String, dateText: String): String {
    val date = sanitizeDeckFileName(dateText)
    val suffix = if (date.isEmpty()) "" else "_$date"
    val head = sanitizeDeckFileName("${deckLabel}_$deckName")
        .ifBlank { sanitizeDeckFileName(deckLabel).ifBlank { "deck" } }
    val budget = (MAX_DECK_BASE_NAME_CHARS - suffix.length).coerceAtLeast(1)
    return head.take(budget).trimEnd('_').ifBlank { "deck" } + suffix
}
