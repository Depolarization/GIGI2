// P1-4c：桌面端导出器 —— 本棒只交付「同构 UI」，图片渲染 + 落盘是 P2。
// 口径：按钮**可点**，点击即回一条明确的「P2 待接」提示（不静默、不崩溃、不假装成功）。
// Android 的对位实现是 app 的 rememberAndroidDeckExporter / rememberAndroidStatsExporter。
package com.gigi.tcg.ui.export

import androidx.compose.runtime.Composable
import com.gigi.tcg.ui.screens.cardstats.StatsExportAction
import com.gigi.tcg.ui.screens.cardstats.StatsExportFeedback
import com.gigi.tcg.ui.screens.cardstats.StatsExportInput
import com.gigi.tcg.ui.screens.cardstats.StatsExporterSlot

/** 「P2 待接」的固定文案（无资源键：这是开发期占位，不进三语资源） */
internal const val P2_PENDING_MESSAGE = "P2 待接：桌面端的图片导出（渲染 + 落盘）尚未接入"

/**
 * 桌面卡组导出器：永远返回「可点 + 点击即提示」的动作，`enabled` 仍尊重页面给的业务可用性
 * （草稿不完整时照样禁用，语义与 Android 一致）。
 */
@Composable
fun rememberDesktopDeckExporter(
    request: DeckExportRequest,
    onResult: DeckExportFeedback,
): DeckExportActionUi = DeckExportActionUi(
    enabled = request.enabled,
    exporting = false,
    run = { onResult(P2_PENDING_MESSAGE, emptyList()) },
)

/**
 * 桌面统计导出器（P2-1 起为**真实现**）：Skia 渲染 1080px 长图 + FileDialog 落盘 + toast 打开文件夹。
 * 见 DesktopStatsExport.kt。卡组图导出（P2-2）仍是上面的 P2 提示版。
 */
val DesktopStatsExporter: StatsExporterSlot = { input: StatsExportInput, onResult: StatsExportFeedback ->
    rememberDesktopStatsExporter(input, onResult)
}

