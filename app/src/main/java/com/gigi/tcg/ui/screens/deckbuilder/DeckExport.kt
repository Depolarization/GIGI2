// 组牌器导出卡组图（V59）：草稿 → GcgDeck → 现有 buildDeckImageSpec / exportDeckImage，
// 与「我的卡组」的导出链路完全同源（落 Pictures/GIGI/卡组/<UID>/，页脚 UID，成功给「查看」）。
// 标题取三名角色名；文件名前缀「组牌器」。本文件只管「点一下导出」的动作与在途状态，版式与渲染不在这里。

package com.gigi.tcg.ui.screens.deckbuilder

import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.gigi.tcg.GigiApp
import com.gigi.tcg.domain.deck.DeckDraft
import com.gigi.tcg.ui.dialogs.cardcover.exportDateText
import com.gigi.tcg.ui.export.buildDeckImageSpec
import com.gigi.tcg.ui.export.deckExportFeedback
import com.gigi.tcg.ui.export.exportDeckImage
import kotlinx.coroutines.launch

/** 导出动作的对外状态：按钮可用性 / 在途 / 触发（同「我的卡组」的 DeckExportActionUi 口径） */
internal data class DeckExportActionUi(
    val enabled: Boolean,
    val exporting: Boolean,
    val run: () -> Unit,
)

/**
 * 导出卡组图。[enabled] 由调用方按 `canProduce` 给（未满编不可导出）；
 * [onResult] 与「我的卡组」同一个出口（Snackbar + 「查看」）。
 */
@Composable
internal fun rememberDeckExportAction(
    draft: DeckDraft,
    cards: Map<Int, DeckCard>,
    nickname: String?,
    uid: String?,
    enabled: Boolean,
    deckTitle: String,
    deckLabel: String,
    /** V72：右下角页脚多行（胜冠卡组 = 「胜冠之试」+「26年10月上」）；空 = 沿用单行 [deckTitle] */
    footerTitleLines: List<String> = emptyList(),
    onResult: (String, List<Uri>) -> Unit,
): DeckExportActionUi {
    val appContext = LocalContext.current.applicationContext
    // P2：导出挂应用级 scope —— 导出中返回再进来，任务仍会跑完并落相册
    val scope = (appContext as GigiApp).container.applicationScope
    var exporting by remember { mutableStateOf(false) }
    val run: () -> Unit = remember(
        draft,
        cards,
        nickname,
        uid,
        enabled,
        deckTitle,
        deckLabel,
        footerTitleLines,
        exporting,
    ) {
        {
            if (enabled && !exporting) {
                exporting = true
                scope.launch {
                    try {
                        // F12：顶部固定「出战阵容 / 出战牌组」，卡组名（三名角色）留在右下角
                        val spec = buildDeckImageSpec(
                            draftToGcgDeck(draft, cards),
                            deckTitle,
                            nickname,
                            uid,
                            exportDateText(),
                            footerTitleLines = footerTitleLines,
                        )
                        val outcome = exportDeckImage(appContext, spec, deckLabel, uid)
                        onResult(deckExportFeedback(outcome.succeeded, outcome.error), listOfNotNull(outcome.uri))
                    } finally {
                        exporting = false
                    }
                }
            }
        }
    }
    return DeckExportActionUi(enabled = enabled && !exporting, exporting = exporting, run = run)
}
