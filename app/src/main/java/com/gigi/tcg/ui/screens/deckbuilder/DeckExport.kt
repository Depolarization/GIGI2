// 卡组图导出的 **Android 实现**（P1-4c；现改为：点导出 → 直接 prepare/save 落盘，不渲染预览、不弹对话框）。
//
// 链路：[AndroidDeckExportPlatform] 构造 → prepare()（拉卡图 + 解码素材）→ save()（编码 PNG 落相册）→
// close() 释放会话；结果经 [onResult] 回到页面（原有 Snackbar 反馈不变）。运行中再点忽略（并发保护）。

package com.gigi.tcg.ui.screens.deckbuilder

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.gigi.tcg.ui.export.AndroidDeckExportPlatform
import com.gigi.tcg.ui.export.DeckExportActionUi
import com.gigi.tcg.ui.export.DeckExportFeedback
import com.gigi.tcg.ui.export.DeckExportRequest
import com.gigi.tcg.ui.export.DeckSaveResult
import com.gigi.tcg.ui.export.deckExportFeedback
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/**
 * 宿主侧适配：把 :shared 的导出插槽接到 Android 实现。
 * `run` 直接走落盘流程；保存结果经 [onResult] 回到页面（原有 Snackbar 反馈不变）。
 */
@Composable
fun rememberAndroidDeckExporter(
    request: DeckExportRequest,
    onResult: DeckExportFeedback,
): DeckExportActionUi {
    val appContext = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    var exporting by remember { mutableStateOf(false) }
    // 目录卡牌在首次组合之后才解析入 deck：必须经 latestRequest 读最新入参，
    // 否则 remember 闭包会一直复用首次组合时的空 deck，导致导出全占位。
    val latestRequest by rememberUpdatedState(request)

    val run: () -> Unit = remember(exporting) {
        {
            if (!latestRequest.enabled || exporting) return@remember
            exporting = true
            scope.launch {
                val platform = AndroidDeckExportPlatform(appContext, latestRequest)
                val session = try {
                    platform.prepare()
                } catch (cancel: CancellationException) {
                    exporting = false
                    throw cancel
                } catch (t: Throwable) {
                    exporting = false
                    // 失败文案统一走既有通道（本地化「导出失败：原因」/「导出失败」），不在 UI 层硬编码
                    onResult(deckExportFeedback(succeeded = false, error = t.message), emptyList())
                    return@launch
                }
                try {
                    when (val result = session.save()) {
                        is DeckSaveResult.Saved -> onResult(result.message, result.uris)
                        is DeckSaveResult.Failed -> onResult(result.message, emptyList())
                        DeckSaveResult.Cancelled -> Unit
                    }
                } finally {
                    session.close()
                    exporting = false
                }
            }
        }
    }

    return DeckExportActionUi(
        enabled = request.enabled,
        exporting = exporting,
        run = run,
    )
}
