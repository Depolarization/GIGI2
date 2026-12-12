// P1-4b：卡牌统计页导出链的**平台无关模型**（从 app 的 CardStatsExportAction.kt 拆出）：
// 纯数据 + 常量 + 渲染/落盘入口的插槽类型，零 android / 零 R。
// 真正的渲染与相册落盘仍在 app（CardStatsExportAction.kt，依赖 Bitmap / MediaStore / Context），
// 由宿主经 CardStatsRoute 的 [StatsExporterSlot] 参数注入 —— 桌面端不接则该按钮保持禁用。

package com.gigi.tcg.ui.screens.cardstats

import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import com.gigi.tcg.domain.GcgCard
import com.gigi.tcg.domain.GcgSummary
import com.gigi.tcg.shared.generated.Res
import com.gigi.tcg.shared.generated.stats_tab_action
import com.gigi.tcg.shared.generated.stats_tab_char
import org.jetbrains.compose.resources.StringResource

/** 统计页 tab 总数（角色牌 / 行动牌两页，pager 与文案表共用） */
const val STATS_TAB_COUNT = 2

/** tab 文案资源，下标 = pager 页码 */
val STATS_TAB_LABEL_RES: List<StringResource> =
    listOf(Res.string.stats_tab_char, Res.string.stats_tab_action)

/** 页码 → 导出表类型（true = 角色牌）：第 0 页角色牌、第 1 页行动牌，越界按角色牌兜底 */
fun isCharTable(page: Int): Boolean = page != 1

/**
 * 真正会进导出表的条数（对话框里报给用户的数字必须和落盘的图对得上）。
 * 口径 = buildCharTableSpec / buildActionTableSpec 里的 `useCount > 0` 过滤
 * （CardStatsExport.kt:145 与 :199），出场次数为 0 或 null 的牌不画进图，也就不该计数。
 * 🔴 与页面上的排序按钮 / 类型筛选无关：导出的一直是全量列表（产品决策）。
 */
fun exportRowCount(cards: List<GcgCard>): Int = cards.count { (it.useCount ?: 0) > 0 }

/**
 * 导出勾选（V28-C 对话框多选状态）：两张表各自是否落盘。
 * 用两个独立布尔而非 Set/List：调用点是 Checkbox 状态，勾选框语义即「这一项要不要导」，
 * 结构化集合反而要多一层 contains 判定。
 */
data class StatsExportSelection(val charTable: Boolean, val actionTable: Boolean) {
    /** 全不勾：此时点「保存」不该静默失败（见 CardStatsRoute 的 onSave 分支） */
    val isEmpty: Boolean get() = !charTable && !actionTable
}

/**
 * 单表导出结果（V29）：[succeeded] 区分成功/失败（[uri] 为 null 不等于失败，见下），
 * [uri] 是落盘后的相册条目地址，只有它能让宿主把 Snackbar 的「查看」指到这张图；
 * [error] 仅在失败时非空。
 *
 * P1-4b：uri 由 `Uri?` 改成 `String?`（平台无关）；Android 侧落盘后转 `toString()`，
 * 宿主再 `Uri.parse(...)` 还原 —— 语义不变，桌面端不接导出时恒 null。
 */
data class TableExportOutcome(val succeeded: Boolean, val uri: String?, val error: String? = null)

/** 导出动作三元组：按钮可用性、导出中态、按勾选项触发（run 内部自判 summary/exporting/空勾选） */
data class StatsExportAction(
    val enabled: Boolean,
    val exporting: Boolean,
    val run: (StatsExportSelection) -> Unit,
)

/** 导出结果回调：整次点击只回一条消息 + 成功落盘的地址（已 `toString()`）列表 */
typealias StatsExportFeedback = (message: String, uris: List<String>) -> Unit

/** 导出器入参：一次导出需要的全部业务数据（与页面 state 解耦，便于平台侧实现复用） */
data class StatsExportInput(
    val uid: String,
    val charCards: List<GcgCard>,
    val actionCards: List<GcgCard>,
    val summary: GcgSummary?,
    /** P2-1：导出图头部账户卡的头像 URL（桌面 Skia 渲染用；Android Canvas 版不画头像，忽略此字段） */
    val avatarUrl: String? = null,
)

/**
 * 导出器插槽：宿主在组合期「记住」一份导出动作。
 * Android 实现在 app（Bitmap 渲染 + MediaStore 落盘）；桌面端默认禁用。
 */
typealias StatsExporterSlot = @Composable (input: StatsExportInput, onResult: StatsExportFeedback) -> StatsExportAction

/** 未注入导出器时的默认实现：按钮禁用、run 空转（页面照常渲染，不崩） */
val DisabledStatsExporter: StatsExporterSlot = { _, _ ->
    StatsExportAction(enabled = false, exporting = false, run = {})
}

/**
 * P1-4c：宿主注入的统计页导出器（Android = app 的 rememberAndroidStatsExporter；桌面 = P2 提示版）。
 * CardStatsRoute 的 exporter 参数默认取它 ⇒ 主壳 GigiNavHost 不必知道平台实现。
 */
val LocalStatsExporter = staticCompositionLocalOf<StatsExporterSlot> { DisabledStatsExporter }