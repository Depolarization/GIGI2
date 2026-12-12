// 卡组图导出的 **Android 实现**（P1-4c）：:shared 的 [DeckExportRequest] → 现有
// buildDeckImageSpec / exportDeckImage（Pictures/GIGI/卡组/<UID>/，页脚 UID，成功给「查看」）。
// 版式与渲染不在这里（DeckImageRenderer / DeckImageExport），本文件只管「点一下导出」的动作与在途状态。
//
// 桌面没有 Bitmap / MediaStore，故桌面端不接这个实现（LocalDeckExporter 默认给「P2 待接」提示）。

package com.gigi.tcg.ui.screens.deckbuilder

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.gigi.tcg.GigiApp
import com.gigi.tcg.ui.dialogs.cardcover.exportDateText
import com.gigi.tcg.ui.export.DeckExportActionUi
import com.gigi.tcg.ui.export.DeckExportFeedback
import com.gigi.tcg.ui.export.DeckExportRequest
import com.gigi.tcg.ui.export.buildDeckImageSpec
import com.gigi.tcg.ui.export.deckExportFeedback
import com.gigi.tcg.ui.export.exportDeckImage
import kotlinx.coroutines.launch

/**
 * 宿主侧适配：把 :shared 的导出插槽接到本文件的 Android 实现上。
 * 只做「模型 → Context 版入参」的搬运，不改任何导出口径。
 */
@Composable
fun rememberAndroidDeckExporter(
    request: DeckExportRequest,
    onResult: DeckExportFeedback,
): DeckExportActionUi {
    val appContext = LocalContext.current.applicationContext
    // P2：导出挂应用级 scope —— 导出中返回再进来，任务仍会跑完并落相册
    val scope = (appContext as GigiApp).container.applicationScope
    var exporting by remember { mutableStateOf(false) }
    val run: () -> Unit = remember(request, exporting) {
        {
            if (request.enabled && !exporting) {
                exporting = true
                scope.launch {
                    try {
                        // F12：顶部固定「出战阵容 / 出战牌组」，卡组名（三名角色）留在右下角
                        val spec = buildDeckImageSpec(
                            request.deck,
                            request.deckTitle,
                            request.nickname,
                            request.uid,
                            exportDateText(),
                            footerTitleLines = request.footerTitleLines,
                        )
                        val outcome = exportDeckImage(appContext, spec, request.label, request.uid)
                        onResult(
                            deckExportFeedback(outcome.succeeded, outcome.error),
                            listOfNotNull(outcome.uri?.toString()),
                        )
                    } finally {
                        exporting = false
                    }
                }
            }
        }
    }
    return DeckExportActionUi(
        enabled = request.enabled && !exporting,
        exporting = exporting,
        run = run,
    )
}
