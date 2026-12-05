// 分享码导入的本地校验（V57）：服务端 decode 不做合法性校验（68 个 A → 空牌组且 retcode 0；随机 68 字符 → 一堆垃圾牌），
// 所以「认不认得出 / 是否合法」必须在本地判定。判定顺序照官方网页 decode 的实测（设计 §2.3、§5）。

package com.gigi.tcg.domain.deck

/** decode 返回的一张行动牌：[maxCount] 即 basic.max_cnt，缺失为 null */
internal data class ImportCard(val id: Int, val maxCount: Int?)

/** 导入内容不合法的原因 */
internal enum class DeckImportInvalid { TOO_MANY_ROLES, TOO_MANY_ACTIONS, TOO_MANY_COPIES }

/** 导入判定结果：[DeckImportResult.Ok] 允许不满编；[DeckImportResult.NotRecognized] 对应「无法识别该分享码」 */
internal sealed class DeckImportResult {
    data class Ok(val draft: DeckDraft) : DeckImportResult()

    object NotRecognized : DeckImportResult()

    data class Invalid(val reason: DeckImportInvalid) : DeckImportResult()
}

/**
 * 判定顺序（前面的先命中）：
 * 1. 角色去重后为空 → [DeckImportResult.NotRecognized]（官方对无法识别的码返回空牌组且 retcode = 0）；
 * 2. 去重后角色数 > [DECK_ROLE_LIMIT] → TOO_MANY_ROLES；
 * 3. 行动牌张数 > [DECK_ACTION_LIMIT] → TOO_MANY_ACTIONS；
 * 4. 任一种牌的张数 > maxCount（null 按 [DECK_DEFAULT_MAX_COPIES]，<= 0 按 1）→ TOO_MANY_COPIES；
 * 5. 否则 Ok —— 允许不满编（官方剔除后可能不足 3 + 30，由玩家补牌）。
 * ⚠ 同一 id 在 [actionCards] 里出现多次时，上限取首条的 maxCount。入参不被修改。
 */
internal fun importDeck(roleIds: List<Int>, actionCards: List<ImportCard>): DeckImportResult {
    val distinctRoles = roleIds.distinct()
    if (distinctRoles.isEmpty()) return DeckImportResult.NotRecognized
    if (distinctRoles.size > DECK_ROLE_LIMIT) {
        return DeckImportResult.Invalid(DeckImportInvalid.TOO_MANY_ROLES)
    }
    if (actionCards.size > DECK_ACTION_LIMIT) {
        return DeckImportResult.Invalid(DeckImportInvalid.TOO_MANY_ACTIONS)
    }
    val maxCountsById = actionCards.groupBy({ it.id }, { it.maxCount })
    val overLimit = maxCountsById.values.any { maxCounts ->
        maxCounts.size > effectiveMaxCopies(maxCounts.first() ?: DECK_DEFAULT_MAX_COPIES)
    }
    if (overLimit) return DeckImportResult.Invalid(DeckImportInvalid.TOO_MANY_COPIES)
    return DeckImportResult.Ok(DeckDraft(roleIds = distinctRoles, actionIds = actionCards.map { it.id }))
}
