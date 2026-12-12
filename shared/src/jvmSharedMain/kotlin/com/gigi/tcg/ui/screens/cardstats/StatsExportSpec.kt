// P2-1：统计长图的 **spec 组装纯函数**（从 :app 的 CardStatsExport.kt 下沉，平台无关）。
//
// 为什么必须沉到 shared：桌面 Skia 渲染与 Android Canvas 渲染必须产出**同一张表**
// （列顺序、列宽下限、百分比口径、序号重排、badge 顺序）。若两端各写一份，
// 第一个牌名变化就会分叉，而这是分享图 —— 分叉等于两张不同的成绩单。
//
// 文案走 [StatsExportTexts] 注入（纯 JVM 单测 / 桌面端拿不到 R）：
//  - Android：由 :app 的 CardStatsExport.kt 用 LocaleStrings 填三语文案（行为与下沉前一致）；
//  - 桌面：用 [StatsExportTexts.Chinese]（与 values/strings.xml 逐字一致）。
//
// 🔴 默认值必须与 values/strings.xml 里的同 id 文案逐字一致。

package com.gigi.tcg.ui.screens.cardstats

import com.gigi.tcg.domain.CARD_TYPE_ASSIST
import com.gigi.tcg.domain.CARD_TYPE_EVENT
import com.gigi.tcg.domain.CARD_TYPE_MODIFY
import com.gigi.tcg.domain.GcgCard
import com.gigi.tcg.domain.GcgSummary
import com.gigi.tcg.ui.export.CellAlign
import com.gigi.tcg.ui.export.TableColumn
import com.gigi.tcg.ui.export.TableSpec
import java.util.Locale

/** 行动牌行数超过它就分双栏（对齐参考图） */
const val EXPORT_TWO_COLUMN_THRESHOLD = 60

/**
 * 角色牌恒单栏：参考图的角色牌表就是单栏（147 行），
 * 折成双栏只会让每栏再吃掉 15px 栏间距 + 4px 边框，长牌名换来的宽度反而被浪费。
 */
const val EXPORT_CHAR_TWO_COLUMN_THRESHOLD = Int.MAX_VALUE

/** 按表选择双栏阈值：角色牌恒单栏，行动牌超 60 行双栏 */
fun exportTwoColumnThreshold(charTable: Boolean): Int =
    if (charTable) EXPORT_CHAR_TWO_COLUMN_THRESHOLD else EXPORT_TWO_COLUMN_THRESHOLD

private const val UNKNOWN_CARD_NAME = "未知"

/**
 * 数值列宽度下限 = 表头宽 + 20（表头 4 个全角字 = 80px ⇒ 100；含半角 `%` 的表头 ≈91 ⇒ 111）。
 * 为什么还要下限：列宽按内容实测，但「出场数」这一列可能整列都是 `1`/`0.000` 之类的短值，
 * 实测只给到 60px 就把表头挤折行 —— 参考图靠 nowrap 表头天然撑开，我们必须在 minWidthPx 里补回来。
 * 20 = 左右内边距，使下限本身就把 padding 算进去。
 */
private const val HEADER_MIN_WIDTH_PX = 100
private const val HEADER_PERCENT_MIN_WIDTH_PX = 111

/**
 * 导出图里出现的全部文案。默认实现 [Chinese] 与 values/strings.xml 逐字一致。
 *
 * 用字段而非函数：这些串是**固定版式的一部分**（列名决定列宽下限），
 * 每次渲染重建一遍 format 没意义，且字段便于桌面侧做「无资源环境」的直传。
 */
data class StatsExportTexts(
    val colName: String,
    val colAppearCount: String,
    val colAppearRate: String,
    val colWinRate: String,
    val colWinCount: String,
    val colType: String,
    val colUseCount: String,
    val colUseRate: String,
    val charTitle: String,
    val actionTitle: String,
    /** 形如「牌手等级 %1$d」 */
    val levelFormat: String,
    val unknown: String,
    val badgeCharTotal: String,
    val badgeActionTotal: String,
    val badgeTotalGames: String,
    val badgeWinRate: String,
    val cardTypeModify: String,
    val cardTypeAssist: String,
    val cardTypeEvent: String,
    val footer: String,
) {
    companion object {
        /** 与 shared/src/commonMain/composeResources/values/strings.xml 的同 id 文案逐字一致 */
        val Chinese: StatsExportTexts = StatsExportTexts(
            colName = "名称",
            colAppearCount = "出场数",
            colAppearRate = "出场率%",
            colWinRate = "胜率%",
            colWinCount = "胜局数",
            colType = "类别",
            colUseCount = "使用次数",
            colUseRate = "使用率%",
            charTitle = "角色牌数据",
            actionTitle = "行动牌数据",
            levelFormat = "牌手等级 %1\$d",
            unknown = "未知",
            badgeCharTotal = "角色牌 %1\$d/%2\$d",
            badgeActionTotal = "行动牌 %1\$d/%2\$d",
            badgeTotalGames = "共进行 %1\$d 场游戏",
            badgeWinRate = "胜率 %1\$s",
            cardTypeModify = "装备牌",
            cardTypeAssist = "支援牌",
            cardTypeEvent = "事件牌",
            footer = "七圣召唤",
        )
    }
}

/**
 * 角色牌表 spec。
 *
 * 出场率分母 = Σ角色牌 useCount（与 StatsUiState.charTotalUse / Summary.charTotalUse 同口径，
 * 而非"游玩场次数"——说明文案与原版代码的差异照原版保留）。
 * 使用次数为 0（含 null）的牌不进表（用户要求减少绘制压力）；被滤掉的牌对 totalUse 贡献为 0，
 * 分母口径不受影响。序号按过滤后的下标重新连续，排序沿用服务端返回顺序。
 */
fun buildCharTableSpec(
    summary: GcgSummary,
    uid: String,
    cards: List<GcgCard>,
    texts: StatsExportTexts,
): TableSpec {
    val totalUse = cards.sumOf { it.useCount ?: 0 }
    val visible = cards.filter { (it.useCount ?: 0) > 0 }
    // 列宽由渲染层按「该列 max(表头, 各单元格) + 内边距」实测（nowrap ⇒ 长牌名如
    // 「阿佩普的绿洲守望者」永不折行）；# 列左对齐（表头也居中，照抄参考图），其余列居中。
    val columns = listOf(
        TableColumn("#", CellAlign.START),
        TableColumn(texts.colName, CellAlign.CENTER),
        TableColumn(texts.colAppearCount, CellAlign.CENTER, HEADER_MIN_WIDTH_PX),
        TableColumn(texts.colAppearRate, CellAlign.CENTER, HEADER_PERCENT_MIN_WIDTH_PX),
        TableColumn(texts.colWinRate, CellAlign.CENTER, HEADER_PERCENT_MIN_WIDTH_PX),
        TableColumn(texts.colWinCount, CellAlign.CENTER, HEADER_MIN_WIDTH_PX),
    )
    val rows = visible.mapIndexed { index, card ->
        val useCount = card.useCount ?: 0
        val wins = card.proficiency ?: 0
        listOf(
            (index + 1).toString(),
            card.name ?: texts.unknown,
            useCount.toString(),
            formatExportPercent(useCount, totalUse),
            formatExportPercent(wins, useCount),
            wins.toString(),
        )
    }
    return TableSpec(
        title = texts.charTitle,
        nickname = buildNicknameLine(summary, uid),
        levelText = formatLevel(texts, summary.level),
        badges = buildBadges(summary, texts),
        columns = columns,
        rows = rows,
        exportDateText = null, // 日期由调用方（平台层）注入：Android 走 exportDateText()，桌面走本地时间
        footerText = texts.footer,
    )
}

/** 行动牌表 spec：使用率分母 = GcgSummary.actionTotalUse（= Σ行动牌 use_count），与过滤无关 */
fun buildActionTableSpec(
    summary: GcgSummary,
    uid: String,
    cards: List<GcgCard>,
    texts: StatsExportTexts,
): TableSpec {
    val totalUse = summary.actionTotalUse
    // 「类别」列下限 90 = 3 个全角类别名（装备牌/支援牌/事件牌 60）+ 左右内边距 20 + 10 余量，
    // 其余数值列同角色牌口径（见 HEADER_MIN_WIDTH_PX 注释）。
    val columns = listOf(
        TableColumn("#", CellAlign.START),
        TableColumn(texts.colType, CellAlign.CENTER, 90),
        TableColumn(texts.colName, CellAlign.CENTER),
        TableColumn(texts.colUseCount, CellAlign.CENTER, HEADER_MIN_WIDTH_PX),
        TableColumn(texts.colUseRate, CellAlign.CENTER, HEADER_PERCENT_MIN_WIDTH_PX),
    )
    val visible = cards.filter { (it.useCount ?: 0) > 0 }
    val rows = visible.mapIndexed { index, card ->
        val useCount = card.useCount ?: 0
        listOf(
            (index + 1).toString(),
            actionTypeName(card.cardType, texts),
            card.name ?: texts.unknown,
            useCount.toString(),
            formatExportPercent(useCount, totalUse),
        )
    }
    return TableSpec(
        title = texts.actionTitle,
        nickname = buildNicknameLine(summary, uid),
        levelText = formatLevel(texts, summary.level),
        badges = buildBadges(summary, texts),
        columns = columns,
        rows = rows,
        exportDateText = null,
        footerText = texts.footer,
    )
}

// ---- 以下为 insight 级纯函数（Android 侧同口径，见 :app CardStatsExport.kt 的注释）----

/** 牌手等级行；levelFormat 里的 %1$d 由调用方按平台格式化（这里只做一次 String.format） */
fun formatLevel(texts: StatsExportTexts, level: Int): String =
    runCatching { String.format(Locale.US, texts.levelFormat, level) }
        .getOrElse { texts.levelFormat }

/** 未知类型原样回显（服务端新增类型时导出不能崩） */
fun actionTypeName(cardType: String?, texts: StatsExportTexts): String = when (cardType) {
    CARD_TYPE_MODIFY -> texts.cardTypeModify
    CARD_TYPE_ASSIST -> texts.cardTypeAssist
    CARD_TYPE_EVENT -> texts.cardTypeEvent
    else -> cardType.orEmpty()
}

/** 3 位小数（对齐参考图 9.419 / 52.888 精度）；分母 <= 0 ⇒ "0.000"，不产生 NaN/Infinity */
fun formatExportPercent(part: Int, total: Int): String =
    if (total > 0) String.format(Locale.US, "%.3f", part.toDouble() / total * 100) else "0.000"

/** uid 缺失时只显昵称，不留 " - " 悬空分隔符 */
fun buildNicknameLine(summary: GcgSummary, uid: String): String =
    if (uid.isBlank()) summary.nickname else "${summary.nickname} - $uid"

/** 胶囊顺序照参考图：角色牌 已得/总数 → 行动牌 已得/总数 → 场次 → 胜率 */
fun buildBadges(summary: GcgSummary, texts: StatsExportTexts): List<String> = listOf(
    String.format(Locale.US, texts.badgeCharTotal, summary.avatarCardNum, summary.avatarCardTotal),
    String.format(Locale.US, texts.badgeActionTotal, summary.actionCardNum, summary.actionCardTotal),
    String.format(Locale.US, texts.badgeTotalGames, summary.totalGames),
    String.format(Locale.US, texts.badgeWinRate, summary.winRate),
)
