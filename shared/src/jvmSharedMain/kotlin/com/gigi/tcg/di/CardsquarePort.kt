// P1-3b：组牌器 / 卡牌广场的 VM 端口（卡面目录、分享码编解码、草稿持久化）。
//
// 为什么是端口而不是直接搬实现：CardsquareRepository / DeckDraftStore 是 app 内的
// SharedPreferences / Context 依赖链，只能在 Android 侧实现；已迁到 :shared 的
// DeckBuilderViewModel 只需要「这四个能力」，于是抽成平台无关接口，实现留在 :app。

package com.gigi.tcg.di

import com.gigi.tcg.data.model.CardsquareActionsData
import com.gigi.tcg.data.model.CardsquareDecodeData
import com.gigi.tcg.data.model.CardsquareRolesData
import com.gigi.tcg.data.repo.Catalog
import com.gigi.tcg.domain.deck.DeckDraft

/** 卡牌广场公开目录 + 分享码编解码（签名与 [com.gigi.tcg.data.repo.CardsquareRepository] 一致） */
interface CardsquarePort {

    suspend fun roles(force: Boolean = false): Catalog<CardsquareRolesData>

    suspend fun actionCards(roleIds: Collection<Int>, force: Boolean = false): Catalog<CardsquareActionsData>

    suspend fun decodeCode(code: String): CardsquareDecodeData

    suspend fun encodeCode(roleIds: List<Int>, actionIds: List<Int>): String
}

/** 组牌草稿持久化（app 侧是 SharedPreferences；VM 侧只关心「读回草稿 / 落盘草稿」） */
interface DeckDraftPort {
    fun load(): DeckDraft
    fun save(draft: DeckDraft)
}
