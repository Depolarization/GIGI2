// 组牌器资料模型的纯函数单测（V57）：分享码归一、decode → 草稿判定、卡牌资料映射、提示形态。
// 只做字符串与算术，不碰 Compose / android.*（工程无 Robolectric）。
// 🔴 钉死的接口事实（2026-12-05 匿名实测，见 docs/superpowers/specs/2026-12-05-deck-builder.md §2.3）：
//   官方 decode 不做合法性校验 —— 68 个相同字符返回 retcode=0 + 空牌组；随机 68 字符能解出一堆重复牌。

package com.gigi.tcg.ui.screens.deckbuilder

import com.gigi.tcg.data.api.API_ERROR_KIND_RETCODE
import com.gigi.tcg.data.api.ApiError
import com.gigi.tcg.data.model.CardsquareActionCard
import com.gigi.tcg.data.model.CardsquareBasic
import com.gigi.tcg.data.model.CardsquareDecodeData
import com.gigi.tcg.data.model.CardsquareRole
import com.gigi.tcg.domain.deck.DeckDraft
import com.gigi.tcg.domain.deck.DeckImportInvalid
import com.gigi.tcg.domain.deck.DeckImportResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DeckBuilderModelTest {

    // ---- 分享码归一 ----

    @Test
    fun `share code is accepted only when it is exactly 68 chars after stripping whitespace`() {
        val code = "A".repeat(SHARE_CODE_LENGTH)
        assertEquals(code, normalizeShareCode(code))
        assertEquals("粘贴带换行 / 首尾空白要去掉", code, normalizeShareCode("  $code\n"))
        assertNull(normalizeShareCode("A".repeat(SHARE_CODE_LENGTH - 1)))
        assertNull(normalizeShareCode("A".repeat(SHARE_CODE_LENGTH + 1)))
        assertNull(normalizeShareCode(""))
        assertNull(normalizeShareCode("   "))
    }

    // ---- decode 响应 → 草稿 ----

    @Test
    fun `decoded deck with three roles and thirty cards becomes a draft keeping the server order`() {
        val roles = listOf(role(1407), role(1505), role(1608))
        // 30 张 = 26 种 + 4 种各再带 1 张（321001~321004 为 ×2）；每种都不超过 max_cnt=2
        val actionIds = (1..26).map { 321000 + it } + (1..4).map { 321000 + it }
        assertEquals(30, actionIds.size)
        val outcome = toImportOutcome(
            CardsquareDecodeData(
                roleCards = roles,
                actionCards = actionIds.map { action(it) },
                hasFilter = false,
                filterType = "FT_DEFAULT",
            ),
        )

        val ok = outcome.result as DeckImportResult.Ok
        assertEquals(listOf(1407, 1505, 1608), ok.draft.roleIds)
        assertEquals("行动牌保持服务端返回顺序", actionIds, ok.draft.actionIds)
        assertEquals("has_filter=false 时 filter_type 不带出（不触发「已剔除」提示）", null, outcome.filterType)
        assertEquals(IMPORT_MESSAGE_PLAIN, importMessageKind(outcome.filterType))
        assertEquals(
            "角色与行动牌的资料都进了并集",
            (roles.map { it.basic?.itemId } + actionIds).toSet(),
            outcome.cards.map { it.id }.toSet(),
        )
    }

    @Test
    fun `removed cards hint is gated by has filter`() {
        fun effectiveFilterType(hasFilter: Boolean?, filterType: String?) = toImportOutcome(
            CardsquareDecodeData(
                roleCards = listOf(role(1407)),
                actionCards = listOf(action(321001)),
                hasFilter = hasFilter,
                filterType = filterType,
            ),
        ).filterType

        assertEquals("FT_INVALID_ITEM", effectiveFilterType(true, "FT_INVALID_ITEM"))
        assertEquals("FT_INVALID_GROUP", effectiveFilterType(true, "FT_INVALID_GROUP"))
        assertEquals(null, effectiveFilterType(true, "FT_DEFAULT"))
        assertEquals(null, effectiveFilterType(true, null))
        assertEquals(null, effectiveFilterType(false, "FT_INVALID_ITEM")) // 服务端没剔除就不提示
        assertEquals(null, effectiveFilterType(null, "FT_INVALID_GROUP"))
    }

    @Test
    fun `empty decode is not recognized instead of becoming an empty draft`() {
        val outcome = toImportOutcome(CardsquareDecodeData(roleCards = emptyList(), actionCards = emptyList()))
        assertTrue(outcome.result is DeckImportResult.NotRecognized)
        assertTrue(outcome.cards.isEmpty())
    }

    @Test
    fun `garbage decode with too many copies is rejected as invalid`() {
        val outcome = toImportOutcome(
            CardsquareDecodeData(roleCards = listOf(role(1703)), actionCards = List(30) { action(332027) }),
        )
        assertEquals(DeckImportInvalid.TOO_MANY_COPIES, (outcome.result as DeckImportResult.Invalid).reason)
    }

    @Test
    fun `role duplicates are collapsed and an incomplete deck is still accepted`() {
        val outcome = toImportOutcome(
            CardsquareDecodeData(roleCards = listOf(role(1101), role(1101), role(1102)), actionCards = listOf(action(321001), action(321001))),
        )
        val ok = outcome.result as DeckImportResult.Ok
        assertEquals(listOf(1101, 1102), ok.draft.roleIds)
        assertEquals(2, ok.draft.actionIds.size)
    }

    // ---- 提示形态 ----

    @Test
    fun `filter type picks the removed cards hint`() {
        assertEquals(IMPORT_MESSAGE_REMOVED_INVALID, importMessageKind("FT_INVALID_ITEM"))
        assertEquals(IMPORT_MESSAGE_REMOVED_MISMATCH, importMessageKind("FT_INVALID_GROUP"))
        assertEquals(IMPORT_MESSAGE_PLAIN, importMessageKind("FT_DEFAULT"))
        assertEquals(IMPORT_MESSAGE_PLAIN, importMessageKind(null))
        assertEquals("未知取值按普通成功处理", IMPORT_MESSAGE_PLAIN, importMessageKind("FT_WHATEVER"))
    }

    @Test
    fun `only the official unrecognized retcode maps to not recognized`() {
        assertTrue(isUnrecognizedCodeError(ApiError(API_ERROR_KIND_RETCODE, "无法识别，请重新输入", UNRECOGNIZED_CODE_RETCODE)))
        assertEquals(-501111, UNRECOGNIZED_CODE_RETCODE)
        assertFalse(isUnrecognizedCodeError(ApiError(API_ERROR_KIND_RETCODE, "参数错误", -400005)))
        assertFalse(isUnrecognizedCodeError(IllegalStateException("boom")))
    }

    // ---- 卡牌资料映射 ----

    @Test
    fun `max count falls back to two when missing or non positive`() {
        assertEquals(2, normalizedMaxCount(null))
        assertEquals(2, normalizedMaxCount(0))
        assertEquals(2, normalizedMaxCount(-1))
        assertEquals(1, normalizedMaxCount(1))
        assertEquals(2, normalizedMaxCount(2))
    }

    @Test
    fun `role card gets a thumbnail url and never a wiki entry`() {
        val card = role(1101).toDeckCard()!!
        assertEquals(1101, card.id)
        assertTrue(card.isRole)
        assertEquals(301, card.element)
        assertEquals("https://example.invalid/1101.png?x-oss-process=image/resize,m_fixed,h_275,w_160", card.thumbUrl)
        assertNull("官方角色牌的 wiki_url 恒为空", card.wikiContentId)
        assertEquals(1, card.maxCount)
    }

    @Test
    fun `action card maps tag cost type and wiki entry`() {
        val card = action(214071).toDeckCard()!!
        assertEquals(214071, card.id)
        assertFalse(card.isRole)
        assertEquals("6", card.primaryTag)
        assertEquals(3, card.cost)
        assertEquals(2, card.cardType)
        assertEquals(6578L, card.wikiContentId)
        assertEquals(2, card.maxCount)
    }

    @Test
    fun `cards without an item id are dropped instead of crashing the mapping`() {
        assertNull(CardsquareRole(basic = null).toDeckCard())
        assertNull(CardsquareActionCard(basic = CardsquareBasic(itemId = null)).toDeckCard())
    }

    @Test
    fun `unknown card placeholder has no name and no detail entry`() {
        val card = unknownDeckCard(999999)
        assertEquals(999999, card.id)
        assertNull(card.name)
        assertNull(card.thumbUrl)
        assertNull(card.wikiContentId)
    }

    // ---- 草稿判空 ----

    @Test
    fun `has cards reflects both lists`() {
        assertFalse(hasCards(DeckDraft()))
        assertTrue(hasCards(DeckDraft(roleIds = listOf(1101))))
        assertTrue(hasCards(DeckDraft(actionIds = listOf(321001))))
    }

    private fun role(id: Int) = CardsquareRole(
        basic = CardsquareBasic(
            itemId = id,
            name = "role$id",
            icon = "https://example.invalid/$id.png",
            iconSmall = "",
            wikiUrl = "",
            maxCnt = 1,
        ),
        element = 301,
        hp = 12,
        skillCost = 3,
    )

    private fun action(id: Int) = CardsquareActionCard(
        basic = CardsquareBasic(
            itemId = id,
            name = "card$id",
            icon = "https://example.invalid/a$id.png",
            iconSmall = "",
            wikiUrl = "https://baike.mihoyo.com/ys/obc/content/6578/detail?bbs_presentation_style=no_header",
            maxCnt = 2,
        ),
        cardTag = listOf("6", "2", "", "", ""),
        skillElement = "14",
        skillValue = 3,
        skillElement2 = "1",
        skillValue2 = 2,
        energyCost = 2,
        cardType = 2,
    )
}
