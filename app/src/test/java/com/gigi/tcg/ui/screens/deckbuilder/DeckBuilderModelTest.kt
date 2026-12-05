// 组牌器资料模型的纯函数单测（V57）：分享码归一、decode → 草稿判定、卡牌资料映射、提示形态。
// 只做字符串与算术，不碰 Compose / android.*（工程无 Robolectric）。
// 🔴 钉死的接口事实（2026-12-05 匿名实测，见 docs/superpowers/specs/2026-12-05-deck-builder.md §2.3）：
//   官方 decode 不做合法性校验 —— 68 个相同字符返回 retcode=0 + 空牌组；随机 68 字符能解出一堆重复牌。

package com.gigi.tcg.ui.screens.deckbuilder

import com.gigi.tcg.R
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

    // ---- V58 卡池筛选（规则本身由 DeckPoolFilterTest 对齐服务端真值；这里锁「映射 + 保序」） ----

    @Test
    fun `element filter options pin the official ids rock before grass`() {
        // 官方 role_element 实测顺序（common_conf）：301 冰 / 302 水 / 303 火 / 304 雷 / 305 岩 / 306 草 / 307 风
        assertEquals(listOf(null, 301, 302, 303, 304, 305, 306, 307), ELEMENT_FILTER_OPTIONS.map { it.id })
        assertEquals(R.string.deckbuilder_element_ice, ELEMENT_FILTER_OPTIONS.first { it.id == 301 }.labelRes)
        assertEquals(R.string.deckbuilder_element_rock, ELEMENT_FILTER_OPTIONS.first { it.id == 305 }.labelRes)
        assertEquals("305 是岩、306 是草：别按元素习惯顺序猜", R.string.deckbuilder_element_grass, ELEMENT_FILTER_OPTIONS.first { it.id == 306 }.labelRes)
        assertEquals(R.string.deckbuilder_element_wind, ELEMENT_FILTER_OPTIONS.first { it.id == 307 }.labelRes)
    }

    @Test
    fun `cost filter ids are one to seven plus other`() {
        // 花费 n 的筛选 id = n + 1（n = 0..6），8 = 其他花费（官方 action_cost 实测）
        assertEquals(listOf<Int?>(null, 1, 2, 3, 4, 5, 6, 7, 8), COST_FILTER_IDS)
    }

    // ---- V59 产出 ----

    @Test
    fun `can produce only with three roles thirty cards and per-kind limits`() {
        val roles = listOf(role(1101), role(1102), role(1103)).mapNotNull { it.toDeckCard() }
        val actions = (1..30).map { action(321000 + it).toDeckCard()!! }
        val cards = (roles + actions).associateBy { it.id }
        val full = DeckDraft(roleIds = listOf(1101, 1102, 1103), actionIds = (1..30).map { 321000 + it })

        assertTrue("3 角色 + 30 张（每种 1 张 ≤ 2）可以产出", canProduceDeck(full, cards))
        assertFalse("少一张不行", canProduceDeck(full.copy(actionIds = full.actionIds.drop(1)), cards))
        assertFalse("少一个角色不行", canProduceDeck(full.copy(roleIds = listOf(1101, 1102)), cards))
        // 同一种 3 张：超过 maxCount=2 ⇒ 不可产出（服务端 encode 不校验，必须本地拦）
        val triple = DeckDraft(roleIds = full.roleIds, actionIds = List(30) { 321001 })
        assertFalse(canProduceDeck(triple, cards))
    }

    @Test
    fun `draft maps to a gcg deck with roles in order and actions aggregated`() {
        val roles = listOf(role(1101), role(1103)).mapNotNull { it.toDeckCard() }
        val actions = listOf(action(321001), action(321002)).mapNotNull { it.toDeckCard() }
        val cards = (roles + actions).associateBy { it.id }
        val deck = draftToGcgDeck(
            DeckDraft(roleIds = listOf(1103, 1101), actionIds = listOf(321002, 321001, 321001)),
            cards,
        )

        assertEquals("角色保持阵容顺序", listOf(1103, 1101), deck.avatarCards?.map { it.id })
        assertEquals("行动牌按 id 升序聚合", listOf(321001, 321002), deck.actionCards?.map { it.id })
        assertEquals("num = 张数", listOf(2, 1), deck.actionCards?.map { it.num })
        assertEquals("role1103", deck.avatarCards?.first()?.name)
        assertTrue("导出用缩略图（带 OSS 参数）", deck.actionCards!!.first().image!!.contains("x-oss-process"))
    }

    @Test
    fun `deck title falls back unless all three role names are usable`() {
        fun named(id: Int, name: String) = role(id).toDeckCard()!!.copy(name = name)
        val cards = mapOf(1 to named(1, "甲"), 2 to named(2, "乙"), 3 to named(3, "丙"))

        assertEquals("三个都可用才拼接", "甲 / 乙 / 丙", deckTitleFor(listOf(1, 2, 3), cards, "组牌器"))
        assertEquals("缺资料回落", "组牌器", deckTitleFor(listOf(1, 2, 99), cards, "组牌器"))
        val blank = mapOf(1 to named(1, "甲"), 2 to named(2, "  "), 3 to named(3, "丙"))
        assertEquals("空名也算不可用（不许拼出「甲 /  / 丙」）", "组牌器", deckTitleFor(listOf(1, 2, 3), blank, "组牌器"))
    }

    @Test
    fun `role pool filters by element and keeps the pool order`() {
        val ice = role(1101).toDeckCard()!! // element 301
        val pyro = role(1102).toDeckCard()!!.copy(element = 303)
        val pool = listOf(ice, pyro)

        assertEquals(listOf(1101), filterRolePool(pool, 301).map { it.id })
        assertEquals("不限 = 原样返回", listOf(1101, 1102), filterRolePool(pool, null).map { it.id })
        assertTrue("没有该元素的角色", filterRolePool(pool, 305).isEmpty())
    }

    @Test
    fun `action pool filters by type tag and cost with AND`() {
        // 夹具牌：card_tag[0]="6"（天赋）、card_type=2、skill_value=3（花费 3 ⇒ 筛选 id 4）
        val talent = action(321001).toDeckCard()!!
        // 改成武器 / 装备 / 花费 0（筛选 id 1）
        val weapon = action(321002).toDeckCard()!!.copy(cardType = 5, primaryTag = "3", cost = 0)
        val pool = listOf(talent, weapon)

        assertEquals(listOf(321001), filterActionPool(pool, typeId = 2, tagId = 3, costId = 4).map { it.id })
        assertEquals(listOf(321002), filterActionPool(pool, typeId = 5, tagId = 1, costId = 1).map { it.id })
        assertEquals(2, filterActionPool(pool, typeId = null, tagId = null, costId = null).size)
        assertTrue(
            "三条件 AND：类型对上但标签对不上 ⇒ 空",
            filterActionPool(pool, typeId = 2, tagId = 1, costId = null).isEmpty(),
        )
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
