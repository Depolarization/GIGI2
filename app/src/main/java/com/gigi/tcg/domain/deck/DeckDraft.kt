// 组牌器草稿模型（V57）：只存卡牌 id、不含账户数据，可原样落盘（持久化归 data/cache/DeckDraftStore）。
// 选牌 / 导入 / 分享码排序的规则在同包的 DeckRules.kt、DeckImport.kt、ShareOrder.kt。

package com.gigi.tcg.domain.deck

/**
 * 组牌草稿。🔴 签名是跨棒契约（数据层直接 import），一字不能改。
 * [roleIds] 是玩家自定的阵容顺序（分享码原样保留，不要排序）；
 * [actionIds] 含重复，一张牌一个元素，顺序即入组顺序。
 */
data class DeckDraft(val roleIds: List<Int> = emptyList(), val actionIds: List<Int> = emptyList())

/** 行动牌聚合（抽屉里一格一个牌种）：[count] 为该牌在牌组里的张数 */
data class ActionStack(val id: Int, val count: Int)
