// P1-4c：卡组图导出的**平台无关模型 + 插槽**（从 app 的 MyDecksPage.rememberDeckExporter /
// deckbuilder/DeckExport.rememberDeckExportAction 里把「数据形状」提出来）。
//
// 真渲染与落盘仍在 :app（ui/export/DeckImageRenderer、exportDeckImage —— 依赖 Bitmap / MediaStore），
// 由宿主经 [LocalDeckExporter] 注入；桌面端不接这是 P2 事项，默认实现给出「P2 待接」的明确提示。
package com.gigi.tcg.ui.export

import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import com.gigi.tcg.data.model.GcgDeck

/**
 * 一次卡组图导出的全部业务入参（与页面状态解耦，便于平台侧实现复用）。
 *
 * [label] 是已本地化的类型称谓（「我的卡组」/「组牌器」/「胜冠卡组」），进文件名前缀；
 * [footerTitleLines] 为空 ⇒ 页脚沿用单行 [deckTitle]（胜冠卡组传「胜冠之试」+「26年10月上」两行）。
 */
data class DeckExportRequest(
    val deck: GcgDeck,
    val deckTitle: String,
    val nickname: String?,
    val uid: String?,
    val label: String,
    val footerTitleLines: List<String> = emptyList(),
    /** 页面给的「此刻能否导出」（组牌器 = canProduce && !busy）；平台实现再 & 自身在途态 */
    val enabled: Boolean = true,
)

/** 导出动作的对外状态：按钮可用性 / 在途 / 触发（渲染在协程里跑，UI 期间禁点） */
data class DeckExportActionUi(
    val enabled: Boolean,
    val exporting: Boolean,
    val run: () -> Unit,
)

/** 导出结果回调：一句话反馈 + 成功落盘的地址（已 toString()）列表 */
typealias DeckExportFeedback = (message: String, uris: List<String>) -> Unit

/**
 * 导出器插槽：宿主在组合期「记住」一份导出动作。
 * Android 实现在 app（Bitmap 渲染 + MediaStore 落盘）；桌面端默认走 P2 提示版。
 */
typealias DeckExporterSlot =
    @Composable (request: DeckExportRequest, onResult: DeckExportFeedback) -> DeckExportActionUi

/** 未注入导出器时的默认实现：按钮禁用、run 空转（页面照常渲染，不崩） */
val DisabledDeckExporter: DeckExporterSlot = { _, _ ->
    DeckExportActionUi(enabled = false, exporting = false, run = {})
}

val LocalDeckExporter = staticCompositionLocalOf<DeckExporterSlot> { DisabledDeckExporter }
