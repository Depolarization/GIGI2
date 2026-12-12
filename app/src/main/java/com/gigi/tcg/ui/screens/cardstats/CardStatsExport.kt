// 卡牌使用详情长图的内容组装 —— **P2-1 起本文件只是 Android 文案适配层**。
//
// 真正的「纯布局/纯文案」组装已下沉到 :shared 的 ui/screens/cardstats/StatsExportSpec.kt
// （buildCharTableSpec / buildActionTableSpec / 双栏阈值 / 百分比口径 / badge 顺序，桌面 Skia 复用同一份），
// 这里只做两件 Android 专属的事：
//   1. 用 LocaleStrings 取**三语**导出文案（下沉版默认是中文，Android 仍随系统语言走）；
//   2. 注入 `exportDateText()`（Android 的国际化日期，桌面用自己的本地时间格式）。
// 🔴 渲染仍在 ui/export/TableImageRenderer.kt（android.graphics.Canvas）。

package com.gigi.tcg.ui.screens.cardstats

import androidx.annotation.StringRes
import com.gigi.tcg.R
import com.gigi.tcg.domain.GcgCard
import com.gigi.tcg.domain.GcgSummary
import com.gigi.tcg.i18n.LocaleStrings
import com.gigi.tcg.ui.dialogs.cardcover.exportDateText
import com.gigi.tcg.ui.export.TableSpec

/**
 * 文案通道：本文件的 3 参函数是**纯函数层**（JVM 单测直接调，见 CardStatsExportTest），
 * 拿不到 Compose 的 stringResource，也不能依赖已 attach 的 resolver。
 * 故走 [LocaleStrings.getOrDefault]：有 resolver 时按当前语言取资源，
 * 没有（纯 JVM 测试）时回落到这里的中文默认值 ⇒ 测试与旧调用点都不必改。
 * 🔴 默认值必须与 values/strings.xml 里的同 id 文案逐字一致，否则中文设备上的导出图会跟着变。
 */
private fun exportText(@StringRes id: Int, default: String): String =
    LocaleStrings.getOrDefault(id, default)

/** Android 侧的三语文案包（桌面用 StatsExportTexts.Chinese） */
internal fun androidExportTexts(): StatsExportTexts = StatsExportTexts(
    colName = exportText(R.string.export_col_name, "名称"),
    colAppearCount = exportText(R.string.export_col_appear_count, "出场数"),
    colAppearRate = exportText(R.string.export_col_appear_rate, "出场率%"),
    colWinRate = exportText(R.string.export_col_win_rate, "胜率%"),
    colWinCount = exportText(R.string.export_col_win_count, "胜局数"),
    colType = exportText(R.string.export_col_type, "类别"),
    colUseCount = exportText(R.string.export_col_use_count, "使用次数"),
    colUseRate = exportText(R.string.export_col_use_rate, "使用率%"),
    charTitle = exportText(R.string.export_char_title, "角色牌数据"),
    actionTitle = exportText(R.string.export_action_title, "行动牌数据"),
    levelFormat = exportText(R.string.export_level, "牌手等级 %1\$d"),
    unknown = exportText(R.string.common_unknown, "未知"),
    badgeCharTotal = exportText(R.string.export_badge_char_total, "角色牌 %1\$d/%2\$d"),
    badgeActionTotal = exportText(R.string.export_badge_action_total, "行动牌 %1\$d/%2\$d"),
    badgeTotalGames = exportText(R.string.export_badge_total_games, "共进行 %1\$d 场游戏"),
    badgeWinRate = exportText(R.string.export_badge_win_rate, "胜率 %1\$s"),
    cardTypeModify = exportText(R.string.card_type_modify, "装备牌"),
    cardTypeAssist = exportText(R.string.card_type_assist, "支援牌"),
    cardTypeEvent = exportText(R.string.card_type_event, "事件牌"),
    footer = exportText(R.string.export_footer, "七圣召唤"),
)

/** 角色牌表：shared 组装 + Android 日期（导出时间由平台层注入，见 TableSpec.exportDateText） */
internal fun buildCharTableSpec(
    summary: GcgSummary,
    uid: String,
    cards: List<GcgCard>,
): TableSpec = buildCharTableSpec(summary, uid, cards, androidExportTexts())
    .copy(exportDateText = exportDateText())

/** 行动牌表：同上 */
internal fun buildActionTableSpec(
    summary: GcgSummary,
    uid: String,
    cards: List<GcgCard>,
): TableSpec = buildActionTableSpec(summary, uid, cards, androidExportTexts())
    .copy(exportDateText = exportDateText())
