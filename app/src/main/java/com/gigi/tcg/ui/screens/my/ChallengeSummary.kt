// 胜冠之试单旬摘要（V72）：把 record 归一到 UI 需要的「最长连胜 / 未参赛」三态。
// 接口没有逐局序列，basic.win_cnt 只能表达「该旬最高胜场」；UI 按设计稿称「连胜」，
// 不声称能还原每一局的先后手。纯函数放这里，JVM 单测直接钉住空态与兜底口径。

package com.gigi.tcg.ui.screens.my

import com.gigi.tcg.data.model.GcgChallengeDeck
import com.gigi.tcg.data.model.GcgChallengeRecordData
import com.gigi.tcg.data.model.GcgDeck

/** 某旬参与情况：有胜场 / 有卡组但 0 胜 / 未参赛。 */
internal sealed interface ChallengeOutcome {
    data class Wins(val count: Int) : ChallengeOutcome
    data object ZeroWins : ChallengeOutcome
    data object NotJoined : ChallengeOutcome
}

/** Sheet 预取与主面板共用的一份轻量摘要，不携带 deck/honor 大对象。 */
internal data class ChallengeWinSummary(
    val winCount: Int,
    val participated: Boolean,
) {
    val outcome: ChallengeOutcome
        get() = when {
            !participated -> ChallengeOutcome.NotJoined
            winCount > 0 -> ChallengeOutcome.Wins(winCount)
            else -> ChallengeOutcome.ZeroWins
        }
}

/**
 * 单旬 record → 摘要。
 * - `has_data == false` ⇒ 未参赛（服务端此时 deck_list 通常为空）；
 * - 有 deck 但 `win_cnt == 0` ⇒ 0 胜；
 * - `win_cnt` 缺失时用 `max(deck_list[].win_cnt)` 兜底，样本中 basic 与最佳卡组一致。
 */
internal fun challengeWinSummaryOf(record: GcgChallengeRecordData?): ChallengeWinSummary {
    val basic = record?.basic
    val decks = record?.deckList.orEmpty()
    val declared = basic?.winCnt
    val deckMax = decks.maxOfOrNull { it.winCnt ?: 0 } ?: 0
    val winCount = (declared ?: deckMax).coerceAtLeast(0)
    val participated = basic?.hasData != false && (decks.isNotEmpty() || winCount > 0)
    return ChallengeWinSummary(winCount = winCount, participated = participated)
}

/** 副卡组在本次挑战里的胜场；缺失按 0 处理，不把 null 显示成「—」。 */
internal fun challengeDeckWinCount(entry: GcgChallengeDeck): Int = (entry.winCnt ?: 0).coerceAtLeast(0)

/** 卡组标题：接口名优先，其次三张角色名（` · ` 分隔），都缺才回落。 */
internal fun challengeDeckName(deck: GcgDeck?, fallback: String): String {
    val named = deck?.name?.takeIf { it.isNotBlank() }
    if (named != null) return named
    val avatars = deck?.avatarCards.orEmpty().mapNotNull { it.name?.takeIf(String::isNotBlank) }
    return if (avatars.isNotEmpty()) avatars.joinToString(" · ") else fallback
}

/** 行动牌张数：`num` 缺失 / ≤0 按 1 张计，与导出图展开口径一致。 */
internal fun challengeDeckActionCount(deck: GcgDeck?): Int =
    deck?.actionCards.orEmpty().sumOf { (it.num ?: 1).coerceAtLeast(1) }

/** 行动牌种类数（合并同名）。 */
internal fun challengeDeckActionKinds(deck: GcgDeck?): Int = deck?.actionCards.orEmpty().size
