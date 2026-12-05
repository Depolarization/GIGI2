// 组牌器的选牌规则（V57）：纯函数，全部返回新对象、不改入参，不含任何 Android 依赖。
// 依据 docs/superpowers/specs/2026-12-05-deck-builder.md §2.3 / §5：服务端 encode / decode 都不校验合法性，
// 所以「3 角色 / 30 张 / 单种份数」这些上限只能由本地把关。

package com.gigi.tcg.domain.deck

/** 角色牌上限（官方牌组固定 3 个角色） */
internal const val DECK_ROLE_LIMIT = 3

/** 行动牌上限（官方牌组固定 30 张，含重复） */
internal const val DECK_ACTION_LIMIT = 30

/** 单种行动牌的默认张数上限（接口 max_cnt 缺失或非正时用；常规 2、秘传 1） */
internal const val DECK_DEFAULT_MAX_COPIES = 2

/**
 * 把接口给的 max_cnt 归一成可用上限 —— **全工程唯一口径**（V58 起统一）：
 * 缺失或非正数按默认 [DECK_DEFAULT_MAX_COPIES]，其余原样。
 * 为什么统一成一个：点击加牌（[toggleAction]）、导入校验（`importDeck`）、生成分享码前的把关
 * （[isDeckComplete]）三处若各用一套兜底（1 / 2 / 直接比较），同一个异常值会得到互相矛盾的结论。
 * 取「默认 2」而不是「1」：实测 max_cnt 只有 1 / 2，缺失 / 非正只可能来自未知卡牌或接口变更，
 * 按常规牌处理不会把玩家卡死在「明明能带两张却只让带一张」。
 */
internal fun maxCopiesOf(maxCount: Int?): Int = maxCount?.takeIf { it > 0 } ?: DECK_DEFAULT_MAX_COPIES

/**
 * 切换一个角色：已选 → 移除（其余保持原顺序）；未选且未满 [DECK_ROLE_LIMIT] → 追加到末尾；已满 → 原样返回。
 * ⚠ [DeckDraft.roleIds] 是阵容顺序而不是 id 升序，不要排序。
 */
internal fun toggleRole(draft: DeckDraft, roleId: Int): DeckDraft {
    if (roleId in draft.roleIds) {
        return draft.copy(roleIds = draft.roleIds.filter { it != roleId })
    }
    if (draft.roleIds.size >= DECK_ROLE_LIMIT) return draft
    return draft.copy(roleIds = draft.roleIds + roleId)
}

/**
 * 切换一张行动牌（点击循环：+1 → … → 达上限再点清空）。
 * 该牌张数 >= maxCount → 移除该牌全部；牌组已满 [DECK_ACTION_LIMIT] → 原样返回；否则追加一张到末尾。
 * 🔴 先判「清空」再判「满员」：牌组满 30 张时仍能把已达上限的牌点掉。
 */
internal fun toggleAction(draft: DeckDraft, actionId: Int, maxCount: Int): DeckDraft {
    if (actionCount(draft, actionId) >= maxCopiesOf(maxCount)) {
        return removeAllOfAction(draft, actionId)
    }
    if (draft.actionIds.size >= DECK_ACTION_LIMIT) return draft
    return draft.copy(actionIds = draft.actionIds + actionId)
}

/** 只移除一张该牌（最后一处）；牌组里没有 → 原样返回 */
internal fun removeOneAction(draft: DeckDraft, actionId: Int): DeckDraft {
    val lastIndex = draft.actionIds.lastIndexOf(actionId)
    if (lastIndex < 0) return draft
    return draft.copy(actionIds = draft.actionIds.filterIndexed { index, _ -> index != lastIndex })
}

/** 移除该牌的全部张数（其余保持原顺序）；牌组里没有 → 原样返回 */
internal fun removeAllOfAction(draft: DeckDraft, actionId: Int): DeckDraft {
    if (actionId !in draft.actionIds) return draft
    return draft.copy(actionIds = draft.actionIds.filter { it != actionId })
}

/** 该牌在牌组里的张数（没有 → 0） */
internal fun actionCount(draft: DeckDraft, actionId: Int): Int = draft.actionIds.count { it == actionId }

/** 按牌种聚合，id 升序 —— 与分享码内行动牌的顺序一致（见 [sortActionIdsForShare]） */
internal fun actionStacks(draft: DeckDraft): List<ActionStack> =
    draft.actionIds
        .groupingBy { it }
        .eachCount()
        .entries
        .sortedBy { it.key }
        .map { ActionStack(id = it.key, count = it.value) }

/**
 * 角色组合变化后对齐卡池：剔除不在 [selectableIds] 内的行动牌
 * （天赋 / 元素共鸣只对特定角色开放，服务端不会返回给别的组合），其余保持原顺序。无需剔除 → 原样返回。
 */
internal fun reconcileActions(draft: DeckDraft, selectableIds: Set<Int>): DeckDraft {
    if (draft.actionIds.all { it in selectableIds }) return draft
    return draft.copy(actionIds = draft.actionIds.filter { it in selectableIds })
}

/**
 * 牌组是否可以生成分享码（🔴 服务端 encode 不校验，必须由本地把关）：
 * 恰好 [DECK_ROLE_LIMIT] 个互不相同的角色 + 恰好 [DECK_ACTION_LIMIT] 张行动牌 + 每种牌张数 <= [maxCountOf] 给出的上限。
 * 上限一律经 [maxCopiesOf] 归一（未知卡牌给的 0 按常规 2 处理，与点击加牌 / 导入校验同一口径）。
 */
internal fun isDeckComplete(draft: DeckDraft, maxCountOf: (Int) -> Int): Boolean =
    draft.roleIds.size == DECK_ROLE_LIMIT &&
        draft.roleIds.toSet().size == DECK_ROLE_LIMIT &&
        draft.actionIds.size == DECK_ACTION_LIMIT &&
        actionStacks(draft).all { it.count <= maxCopiesOf(maxCountOf(it.id)) }
