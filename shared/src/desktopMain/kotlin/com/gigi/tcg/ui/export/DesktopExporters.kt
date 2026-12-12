// P2-1/P2-2：桌面端导出器 —— 两路都是**真实现**（Skia 渲染 + FileDialog 落盘 + toast 打开文件夹）。
// Android 的对位实现是 app 的 rememberAndroidDeckExporter / rememberAndroidStatsExporter。
package com.gigi.tcg.ui.export

import com.gigi.tcg.ui.screens.cardstats.StatsExportFeedback
import com.gigi.tcg.ui.screens.cardstats.StatsExportInput
import com.gigi.tcg.ui.screens.cardstats.StatsExporterSlot

/**
 * 桌面卡组导出器（P2-2 起为**真实现**）：1080px 卡组图 + FileDialog 落盘 + toast。
 * 见 DesktopDeckExport.kt；`enabled` 仍尊重页面给的业务可用性（草稿不完整照样禁用）。
 */
val DesktopDeckExporter: DeckExporterSlot = { request: DeckExportRequest, onResult: DeckExportFeedback ->
    rememberDesktopDeckExporter(request, onResult)
}

/**
 * 桌面统计导出器（P2-1 起为**真实现**）：Skia 渲染 1080px 长图 + FileDialog 落盘 + toast 打开文件夹。
 * 见 DesktopStatsExport.kt。
 */
val DesktopStatsExporter: StatsExporterSlot = { input: StatsExportInput, onResult: StatsExportFeedback ->
    rememberDesktopStatsExporter(input, onResult)
}

