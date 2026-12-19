// 卡组图纯布局模型：按官方卡组分享图（_official_deck_sample.jpg / 用户示例图）的实测像素坐标对齐。
//
// 版式约束（1200×1630）：
//   - 画布 = 底图 PhotoBg 1200×1630；
//   - 主体内容中心 x=584（官方分享图实测：标题、角色、行动牌共用这一中心）；
//   - 角色牌固定 3 槽 144×240，y=176，x=350/512/674（槽间距 18）；
//   - 行动牌固定 30 槽 96×160，x=251 + col×114，y=519 + row×178（槽间距 18）；
//   - 有效卡面内缩角色 8 / 行动 6；
//   - 标题两行「出战阵容」「出战牌组」30px、颜色 (132,96,61)、top=124 / 464，
//     两行共用「出战阵容」宽度并围绕 x=584 居中；
//   - 底部左侧 UID / 昵称两行（#E2E2D6，x=150），右下角官方原神 logo；
//   - 有效卡：卡面按槽位尺寸缩放后再缩到内缩尺寸，套卡框（cid 以 "3300" 开头用异画框，否则普通框）；
//   - 无效卡：占位图直接缩放到槽位尺寸贴上，不加内边距、不套卡框。
package com.gigi.tcg.ui.export

import com.gigi.tcg.data.model.GcgDeckCard
import kotlin.math.roundToInt

// ---- 画布（固定 1200×1630，= 部署底图尺寸） ----

const val DECK_DESIGN_CANVAS_WIDTH_PX = 1200
const val DECK_DESIGN_CANVAS_HEIGHT_PX = 1630
const val DECK_CANVAS_WIDTH_PX = DECK_DESIGN_CANVAS_WIDTH_PX
const val DECK_DESKTOP_CANVAS_WIDTH_PX = DECK_DESIGN_CANVAS_WIDTH_PX
const val DECK_EXPORT_WIDTH_PX = DECK_DESIGN_CANVAS_WIDTH_PX
const val DECK_EXPORT_HEIGHT_PX = DECK_DESIGN_CANVAS_HEIGHT_PX
const val DECK_EXPORT_SCALE = 1f

// ---- 槽位与网格 ----

const val DECK_ROLE_CARD_COUNT = 3
const val DECK_ACTION_GRID_COLUMNS = 6
const val DECK_ACTION_FULL_DECK_COUNT = 30

const val DECK_IMAGE_ASPECT_RATIO: Float =
    DECK_DESIGN_CANVAS_WIDTH_PX.toFloat() / DECK_DESIGN_CANVAS_HEIGHT_PX

const val DECK_ROLE_CARD_WIDTH_PX = 144
const val DECK_ROLE_CARD_HEIGHT_PX = 240
const val DECK_ACTION_CARD_WIDTH_PX = 96
const val DECK_ACTION_CARD_HEIGHT_PX = 160
const val DECK_CARD_GRID_GAP_PX = 18

/** 官方分享图内容中心相对画布中心的左移量（1200 宽 → x=584） */
const val DECK_CONTENT_CENTER_OFFSET_PX = 16

fun deckContentCenterX(canvasWidthPx: Int): Int = canvasWidthPx / 2 - DECK_CONTENT_CENTER_OFFSET_PX

const val DECK_ROLE_CARD_TOP_PX = 176
const val DECK_ACTION_CARD_TOP_PX = 519

const val DECK_ROLE_CARD_INNER_PADDING_PX = 8
const val DECK_ACTION_CARD_INNER_PADDING_PX = 6

const val DECK_CARD_FACE_RATIO = 275f / 160f

fun deckCardHeightPx(widthPx: Int): Int = (widthPx * DECK_CARD_FACE_RATIO).roundToInt()

/** 旧 UI 枚举（对话框已按报告固定走 cid 选框；保留供既有单测编译） */
enum class DeckFrameStyle {
    Normal,
    Gold,
    Diamond;

    companion object {
        val DEFAULT: DeckFrameStyle = Normal
        val ALL: List<DeckFrameStyle> = listOf(Normal, Gold, Diamond)
    }
}

// ---- 文字与配色（严格照报告） ----

const val DECK_SECTION_TITLE_TEXT_PX = 30
const val DECK_ROLE_LABEL_TOP_PX = 122
const val DECK_ACTION_LABEL_TOP_PX = 461

const val DECK_COLOR_PAPER_BG = 0xFFDBD5CE.toInt()
const val DECK_COLOR_SECTION_TITLE = 0xFF84603D.toInt()

// ---- 底部账号信息与官方 logo（官方分享图实测：x=150，两行 #E2E2D6；logo 右下 219×170） ----
const val DECK_FOOTER_LEFT_PX = 150
const val DECK_FOOTER_UID_TOP_PX = 1503
const val DECK_FOOTER_NAME_TOP_PX = 1535
const val DECK_FOOTER_UID_TEXT_PX = 20
const val DECK_FOOTER_NAME_TEXT_PX = 20
const val DECK_COLOR_FOOTER_LIGHT = 0xFFE2E2D6.toInt()

const val DECK_LOGO_LEFT_PX = 831
const val DECK_LOGO_TOP_PX = 1422
const val DECK_LOGO_WIDTH_PX = 219
const val DECK_LOGO_HEIGHT_PX = 170

// 以下为其他导出模块/旧测试保留的常量
const val DECK_COLOR_CORNER_DECO = 0xFFBCAF9E.toInt()
const val DECK_COLOR_PANEL_BORDER = 0xFFB7A98F.toInt()
const val DECK_COLOR_PANEL_BORDER_INNER = 0xFFCDC2AF.toInt()
const val DECK_COLOR_FOOTER_TEXT = 0xFF6E5744.toInt()
const val DECK_COLOR_PILL_TEXT = 0xFF8A6C4A.toInt()
const val DECK_COLOR_PLACEHOLDER_BG = 0xFFEAE0CD.toInt()
const val DECK_COLOR_PLACEHOLDER_BORDER = 0xFFD8C9AE.toInt()
const val DECK_FOOTER_TEXT_PX = 32
const val DECK_UID_LINE_HEIGHT_PX = 42
const val DECK_UID_LINE_GAP_PX = 10
const val DECK_FOOTER_TOP_PX = 1360
const val DECK_FOOTER_HEIGHT_PX = 140
const val DECK_PLACEHOLDER_TEXT_PX = 20

// ---- 数据模型 ----

/** 一张牌的面：渲染只用图 URL、名字、卡牌数值 ID 与全局卡牌样式（行动牌槽位填全局值，角色牌槽位 Normal） */
data class DeckCardFace(
    val name: String?,
    val imageUrl: String?,
    val cardId: Long? = null,
    val frameStyle: DeckFrameStyle = DeckFrameStyle.Normal,
)

/**
 * 导出图内容。严格按报告：roleCards 恒 3 项、actionCards 恒 30 项（有效牌在前按 ID 升序，
 * 无效/缺失牌以 cardId=null 占位符补满）；其余标题/作者等字段仅保留给调用方兼容，渲染层不绘制。
 */
data class DeckImageSpec(
    val title: String,
    val authorText: String,
    val pills: List<String>,
    val descText: String,
    val roleLabel: String,
    val actionLabel: String,
    val brandText: String,
    val footerTitleLines: List<String> = emptyList(),
    val roleCards: List<DeckCardFace>,
    val actionCards: List<DeckCardFace>,
    val uid: String? = null,
    val footerBrandLine: String = "",
)

data class DeckCardSlot(val xPx: Int, val yPx: Int, val widthPx: Int, val heightPx: Int)

/** 纯计算版式结果（固定 1200×1630 报告槽位） */
data class DeckImageLayout(
    val widthPx: Int,
    val heightPx: Int,
    val scale: Float,
    val roleLabelTopPx: Int,
    val actionLabelTopPx: Int,
    val sectionTitleTextPx: Int,
    /** 恒 3 个角色槽位 */
    val roleSlots: List<DeckCardSlot>,
    /** 恒 30 个行动槽位 */
    val actionSlots: List<DeckCardSlot>,
    val roleCardWidthPx: Int,
    val roleCardHeightPx: Int,
    val actionCardWidthPx: Int,
    val actionCardHeightPx: Int,
    val roleCardInnerPaddingPx: Int,
    val actionCardInnerPaddingPx: Int,
    val cardsLeftPx: Int,
    val cardsContentWidthPx: Int,
)

/** 角色牌有效判据：cid 为真且十进制长度 >= 4（报告 3.4） */
fun isValidRoleCardId(cardId: Long?): Boolean = cardId != null && cardId.toString().length >= 4

/** 行动牌有效判据：cid 为真且十进制长度 >= 6（报告 3.4） */
fun isValidActionCardId(cardId: Long?): Boolean = cardId != null && cardId.toString().length >= 6

/** 卡框选择：str(cid).startswith("3300") 命中异画框，否则普通框（报告 5.6） */
fun usesEsotericFrame(cardId: Long?): Boolean = cardId?.toString()?.startsWith("3300") == true

/** 角色牌张数判据：恒钳制到 [0, 3]（识别模块沿用） */
fun characterCardCount(size: Int): Int = size.coerceIn(0, DECK_ROLE_CARD_COUNT)

/** 行动牌排序（报告：有效项按 ID 数值升序，无效项沉底） */
fun orderActionCardsForImage(cards: List<DeckCardFace>): List<DeckCardFace> =
    cards.sortedWith(
        compareBy<DeckCardFace> { !isValidActionCardId(it.cardId) }
            .thenBy { if (isValidActionCardId(it.cardId)) it.cardId ?: Long.MAX_VALUE else Long.MAX_VALUE },
    )

/** 槽位的卡面内缩矩形 */
fun deckCardInnerRect(slot: DeckCardSlot, paddingPx: Int): DeckCardSlot =
    DeckCardSlot(
        xPx = slot.xPx + paddingPx,
        yPx = slot.yPx + paddingPx,
        widthPx = (slot.widthPx - 2 * paddingPx).coerceAtLeast(0),
        heightPx = (slot.heightPx - 2 * paddingPx).coerceAtLeast(0),
    )

/**
 * 纯函数：算版式。固定 1200×1630；槽位恒为 3 + 30（与报告一致，不随牌组缺牌减少）。
 */
@Suppress("UNUSED_PARAMETER")
fun computeDeckImageLayout(
    spec: DeckImageSpec,
    measurer: TextMeasurer,
    canvasWidthPx: Int = DECK_CANVAS_WIDTH_PX,
): DeckImageLayout {
    val grid = computeDeckCardGrid(canvasWidthPx = canvasWidthPx)
    val actionLeft = grid.actionCells.first().xPx
    val actionWidth = grid.actionCells.last().xPx + grid.actionCardWidthPx - actionLeft
    return DeckImageLayout(
        widthPx = canvasWidthPx,
        heightPx = DECK_DESIGN_CANVAS_HEIGHT_PX,
        scale = 1f,
        roleLabelTopPx = DECK_ROLE_LABEL_TOP_PX,
        actionLabelTopPx = DECK_ACTION_LABEL_TOP_PX,
        sectionTitleTextPx = DECK_SECTION_TITLE_TEXT_PX,
        roleSlots = grid.roleCells,
        actionSlots = grid.actionCells,
        roleCardWidthPx = DECK_ROLE_CARD_WIDTH_PX,
        roleCardHeightPx = DECK_ROLE_CARD_HEIGHT_PX,
        actionCardWidthPx = DECK_ACTION_CARD_WIDTH_PX,
        actionCardHeightPx = DECK_ACTION_CARD_HEIGHT_PX,
        roleCardInnerPaddingPx = DECK_ROLE_CARD_INNER_PADDING_PX,
        actionCardInnerPaddingPx = DECK_ACTION_CARD_INNER_PADDING_PX,
        cardsLeftPx = actionLeft,
        cardsContentWidthPx = actionWidth,
    )
}

/** 角色 / 行动牌两段网格的纯几何（渲染与卡组图识别共用） */
data class DeckCardGrid(
    val roleCardWidthPx: Int,
    val roleCardHeightPx: Int,
    val actionCardWidthPx: Int,
    val actionCardHeightPx: Int,
    val roleLabelTopPx: Int?,
    val roleCells: List<DeckCardSlot>,
    val roleSlots: List<DeckCardSlot>,
    val actionLabelTopPx: Int?,
    val actionCells: List<DeckCardSlot>,
    val actionSlots: List<DeckCardSlot>,
)

/**
 * 官方分享图槽位几何（1200 宽时）：
 * 角色 start_x=350，步长 162，y=176，144×240；
 * 行动 start_x=251，列步长 114、行步长 178，y=519，96×160。
 * 主体围绕官方内容中心 x=584（canvasWidth/2 - 16）居中。
 */
fun computeDeckCardGrid(
    canvasWidthPx: Int = DECK_CANVAS_WIDTH_PX,
    roleCount: Int = DECK_ROLE_CARD_COUNT,
    actionCount: Int = DECK_ACTION_FULL_DECK_COUNT,
): DeckCardGrid {
    val safeRoleCount = roleCount.coerceIn(0, DECK_ROLE_CARD_COUNT)
    val safeActionCount = actionCount.coerceIn(0, DECK_ACTION_FULL_DECK_COUNT)

    val roleW = DECK_ROLE_CARD_WIDTH_PX
    val roleH = DECK_ROLE_CARD_HEIGHT_PX
    val actionW = DECK_ACTION_CARD_WIDTH_PX
    val actionH = DECK_ACTION_CARD_HEIGHT_PX
    val gap = DECK_CARD_GRID_GAP_PX
    val contentCenter = deckContentCenterX(canvasWidthPx)

    val roleBlock = DECK_ROLE_CARD_COUNT * roleW + (DECK_ROLE_CARD_COUNT - 1) * gap
    val roleLeft = contentCenter - roleBlock / 2
    val roleCells = List(DECK_ROLE_CARD_COUNT) { i ->
        DeckCardSlot(
            xPx = roleLeft + i * (roleW + gap),
            yPx = DECK_ROLE_CARD_TOP_PX,
            widthPx = roleW,
            heightPx = roleH,
        )
    }

    val actionBlock = DECK_ACTION_GRID_COLUMNS * actionW + (DECK_ACTION_GRID_COLUMNS - 1) * gap
    val actionLeft = contentCenter - actionBlock / 2
    val actionCells = List(DECK_ACTION_FULL_DECK_COUNT) { i ->
        val row = i / DECK_ACTION_GRID_COLUMNS
        val col = i % DECK_ACTION_GRID_COLUMNS
        DeckCardSlot(
            xPx = actionLeft + col * (actionW + gap),
            yPx = DECK_ACTION_CARD_TOP_PX + row * (actionH + gap),
            widthPx = actionW,
            heightPx = actionH,
        )
    }
    return DeckCardGrid(
        roleCardWidthPx = roleW,
        roleCardHeightPx = roleH,
        actionCardWidthPx = actionW,
        actionCardHeightPx = actionH,
        roleLabelTopPx = DECK_ROLE_LABEL_TOP_PX,
        roleCells = roleCells,
        roleSlots = roleCells.take(safeRoleCount),
        actionLabelTopPx = DECK_ACTION_LABEL_TOP_PX,
        actionCells = actionCells,
        actionSlots = actionCells.take(safeActionCount),
    )
}

/** 按 `num` 展开成独立格（接口 action_cards 按种类去重，num 才是张数；缺失/≤0 视为 1） */
fun expandActionCardsByCount(cards: List<GcgDeckCard>): List<DeckCardFace> =
    cards.flatMap { card ->
        val copies = (card.num ?: 1).coerceAtLeast(1)
        List(copies) { DeckCardFace(card.name, card.image, card.id?.toLong()) }
    }

/** 保留给识别/旧调用点的 center-crop 工具 */
data class ImageCropRect(
    val srcLeft: Int,
    val srcTop: Int,
    val srcRight: Int,
    val srcBottom: Int,
)

fun centerCropSrcRect(srcW: Int, srcH: Int, dstW: Int, dstH: Int): ImageCropRect {
    if (srcW <= 0 || srcH <= 0 || dstW <= 0 || dstH <= 0) {
        return ImageCropRect(0, 0, srcW.coerceAtLeast(0), srcH.coerceAtLeast(0))
    }
    val srcRatio = srcW.toFloat() / srcH
    val dstRatio = dstW.toFloat() / dstH
    return if (srcRatio > dstRatio) {
        val keepW = (srcH * dstRatio).roundToInt().coerceAtMost(srcW)
        val left = ((srcW - keepW) / 2f).roundToInt().coerceIn(0, (srcW - keepW).coerceAtLeast(0))
        ImageCropRect(left, 0, left + keepW, srcH)
    } else {
        val keepH = (srcW / dstRatio).roundToInt().coerceAtMost(srcH)
        val top = ((srcH - keepH) / 2f).roundToInt().coerceIn(0, (srcH - keepH).coerceAtLeast(0))
        ImageCropRect(0, top, srcW, top + keepH)
    }
}

/** 旧页脚工具（报告版式不再绘制页脚，保留给既有调用点/单测编译） */
fun deckFooterLines(authorText: String, uid: String?): List<String> {
    val name = authorText.substringAfter("：").ifBlank { authorText.trim() }
    val lines = ArrayList<String>(2)
    uid?.takeIf { it.isNotBlank() }?.let { lines += "UID:$it" }
    if (name.isNotBlank()) lines += name
    return lines
}

private const val MAX_DECK_BASE_NAME_CHARS = 60
private val DECK_ILLEGAL_FILE_NAME_CHARS = Regex("[\\\\/:*?\"<>|\\p{Cntrl}]")

fun sanitizeDeckFileName(raw: String): String =
    DECK_ILLEGAL_FILE_NAME_CHARS.replace(raw, "_").trim().trimEnd('.').take(MAX_DECK_BASE_NAME_CHARS)

fun deckExportBaseName(deckLabel: String, deckName: String, dateText: String): String {
    val date = sanitizeDeckFileName(dateText)
    val suffix = if (date.isEmpty()) "" else "_$date"
    val head = sanitizeDeckFileName("${deckLabel}_$deckName")
        .ifBlank { sanitizeDeckFileName(deckLabel).ifBlank { "deck" } }
    val budget = (MAX_DECK_BASE_NAME_CHARS - suffix.length).coerceAtLeast(1)
    return head.take(budget).trimEnd('_').ifBlank { "deck" } + suffix
}