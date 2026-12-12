// 组牌器资料模型的纯函数单测（V57）：分享码归一、decode → 草稿判定、卡牌资料映射、提示形态。
// 只做字符串与算术，不碰 Compose / android.*（工程无 Robolectric）。
// 🔴 钉死的接口事实（2026-12-05 匿名实测，见 docs/superpowers/specs/2026-12-05-deck-builder.md §2.3）：
//   官方 decode 不做合法性校验 —— 68 个相同字符返回 retcode=0 + 空牌组；随机 68 字符能解出一堆重复牌。

package com.gigi.tcg.ui.screens.deckbuilder

import com.gigi.tcg.shared.generated.Res
import com.gigi.tcg.shared.generated.deckbuilder_element_grass
import com.gigi.tcg.shared.generated.deckbuilder_element_ice
import com.gigi.tcg.shared.generated.deckbuilder_element_rock
import com.gigi.tcg.shared.generated.deckbuilder_element_wind

import com.gigi.tcg.data.api.API_ERROR_KIND_RETCODE
import com.gigi.tcg.data.api.ApiError
import com.gigi.tcg.data.model.CardsquareActionCard
import com.gigi.tcg.data.model.CardsquareBasic
import com.gigi.tcg.data.model.CardsquareDecodeData
import com.gigi.tcg.data.model.CardsquareRole
import com.gigi.tcg.data.model.WikiCardEntry
import com.gigi.tcg.data.model.WikiChannelNode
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
        assertEquals(Res.string.deckbuilder_element_ice, ELEMENT_FILTER_OPTIONS.first { it.id == 301 }.labelRes)
        assertEquals(Res.string.deckbuilder_element_rock, ELEMENT_FILTER_OPTIONS.first { it.id == 305 }.labelRes)
        assertEquals("305 是岩、306 是草：别按元素习惯顺序猜", Res.string.deckbuilder_element_grass, ELEMENT_FILTER_OPTIONS.first { it.id == 306 }.labelRes)
        assertEquals(Res.string.deckbuilder_element_wind, ELEMENT_FILTER_OPTIONS.first { it.id == 307 }.labelRes)
    }

    @Test
    fun `cost filter ids are zero to six without the always-empty other bucket`() {
        // V60/P1：花费 n 的筛选 id = n + 1（n = 0..6）；「其他花费」实测恒空，已从面板移除
        assertEquals(listOf<Int?>(null, 1, 2, 3, 4, 5, 6, 7), COST_FILTER_IDS)
        assertFalse("不再提供 8 = 其他花费", COST_FILTER_IDS.contains(8))
    }

    @Test
    fun `wiki name index walks nested channels and keeps the first content id`() {
        val nodes = listOf(
            WikiChannelNode(
                children = listOf(
                    WikiChannelNode(
                        list = listOf(
                            WikiCardEntry(contentId = 101, title = "甘雨【角色牌】"),
                            WikiCardEntry(contentId = 102, title = "胡桃"),
                        ),
                    ),
                ),
            ),
            WikiChannelNode(list = listOf(WikiCardEntry(contentId = 999, title = "甘雨"))),
        )
        // 图鉴标题带「【角色牌】」后缀，必须与卡组接口的无后缀牌名对齐
        assertEquals(mapOf("甘雨" to 101L, "胡桃" to 102L), buildWikiNameIndex(nodes))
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

    // ---- V60 卡池搜索 / 排序 ----

    @Test
    fun `pool search trims the query and ignores case`() {
        val ganyu = role(1101).toDeckCard()!!.copy(name = "Ganyu")
        val diona = role(1102).toDeckCard()!!.copy(name = "Diona")
        val pool = listOf(ganyu, diona)

        assertEquals(listOf(1101), searchRolePool(pool, " gan ").map { it.id })
        assertEquals(listOf(1101, 1102), searchRolePool(pool, "  ").map { it.id })
        assertTrue("没有名字的未知牌不命中", searchRolePool(listOf(unknownDeckCard(9)), "甘").isEmpty())
    }

    @Test
    fun `pool search matches full pinyin and initials`() {
        val kaiya = role(1101).toDeckCard()!!.copy(name = "凯亚")
        val ganyu = role(1102).toDeckCard()!!.copy(name = "甘雨")
        val pool = listOf(kaiya, ganyu)

        assertEquals("全拼", listOf(1101), searchRolePool(pool, "kaiya").map { it.id })
        assertEquals("全拼前缀", listOf(1101), searchRolePool(pool, "kai").map { it.id })
        assertEquals("首字母", listOf(1101), searchRolePool(pool, "ky").map { it.id })
        assertEquals("大小写不敏感", listOf(1101), searchRolePool(pool, "KY").map { it.id })
        assertEquals("中文仍按子串", listOf(1102), searchRolePool(pool, "甘").map { it.id })
        assertTrue("无关查询不命中", searchRolePool(pool, "zz").isEmpty())
    }

    @Test
    fun `action search matches pinyin with punctuation separators`() {
        val jiaogei = action(1).toDeckCard()!!.copy(name = "交给我吧")
        val feng = action(2).toDeckCard()!!.copy(name = "愚人众·风拳前锋军")
        val pool = listOf(jiaogei, feng)

        assertEquals(listOf(1), searchActionPool(pool, "jgw").map { it.id })
        assertEquals(listOf(1), searchActionPool(pool, "jiaogei").map { it.id })
        assertEquals("「·」不参与首字母", listOf(2), searchActionPool(pool, "yrzfq").map { it.id })
    }

    @Test
    fun `action search keeps the original order`() {
        val first = action(1).toDeckCard()!!.copy(name = "交给我吧")
        val second = action(2).toDeckCard()!!.copy(name = "换班时间")
        assertEquals(listOf(1), searchActionPool(listOf(first, second), "交给").map { it.id })
        assertEquals(listOf(2, 1), searchActionPool(listOf(second, first), "").map { it.id })
    }

    @Test
    fun `default action sort puts talents first then equipment support event and uses old-to-new rank`() {
        val talentOld = action(1).toDeckCard()!!.copy(name = "旧天赋", cardType = 2, tags = listOf("6"))
        val talentNew = action(2).toDeckCard()!!.copy(name = "新天赋", cardType = 2, tags = listOf("6"))
        val equipment = action(3).toDeckCard()!!.copy(name = "装备", cardType = 2, tags = listOf("3"))
        val support = action(4).toDeckCard()!!.copy(name = "支援", cardType = 6, tags = listOf("103"))
        val event = action(5).toDeckCard()!!.copy(name = "事件", cardType = 5, tags = listOf(""))
        val rank = mapOf("旧天赋" to 9, "新天赋" to 1, "装备" to 2, "支援" to 3, "事件" to 4)

        val groups = actionPoolGroups(
            listOf(event, support, talentNew, equipment, talentOld),
            DeckSort.Default,
            rank,
        )
        assertEquals(
            listOf(ActionSection.Talent, ActionSection.Equipment, ActionSection.Support, ActionSection.Event),
            groups.map { it.section },
        )
        assertEquals(
            "天赋牌内部也按推出时间旧 → 新",
            listOf(1, 2),
            groups.first().cards.map { it.id },
        )
    }

    @Test
    fun `initial sort is global and uses pinyin initials`() {
        val female = role(1).toDeckCard()!!.copy(name = "女士")
        val dragon = role(2).toDeckCard()!!.copy(name = "「邪龙」的苏醒")
        val ganyu = role(3).toDeckCard()!!.copy(name = "甘雨")
        val kaiya = role(4).toDeckCard()!!.copy(name = "凯亚")
        val pool = listOf(female, dragon, ganyu, kaiya)

        assertEquals("N", pinyinInitial("女士"))
        assertEquals("X", pinyinInitial("「邪龙」的苏醒"))
        assertEquals("G", pinyinInitial("甘雨"))
        assertEquals("K", pinyinInitial("凯亚"))
        assertEquals("D", pinyinInitial("迪奥娜"))
        assertEquals("F", pinyinInitial("芙宁娜"))
        assertEquals(
            listOf(3, 4, 1, 2),
            sortRolePool(pool, DeckSort.Initial, emptyMap()).map { it.id },
        )
    }

    @Test
    fun `initial skips quotes brackets spaces and digits before the first hanzi`() {
        // S1 算法第 1 步：跳过引号 / 括号 / 空白 / 数字，找第一个汉字
        assertEquals("N", pinyinInitial("「女士」"))
        assertEquals("H", pinyinInitial("（海）"))
        assertEquals("B", pinyinInitial("「3 冰」"))
        // 只有数字和符号 ⇒ 归 #
        assertEquals("#", pinyinInitial("123"))
        // 没有汉字才回落第一个拉丁字母
        assertEquals("P", pinyinInitial("Paimon"))
        assertEquals("A", pinyinInitial(" 「abc」"))
        assertEquals("#", pinyinInitial(""))
        assertEquals("#", pinyinInitial(null))
    }

    @Test
    fun `same initial is broken by full pinyin then by name`() {
        // 艾琳 ailin < 阿伽娅 ajiaya（第二个字母 i < j）< 安柏 anbo
        assertEquals("ajiaya", pinyinSortKey("阿伽娅"))
        assertEquals("ailin", pinyinSortKey("艾琳"))
        val anbo = role(1).toDeckCard()!!.copy(name = "安柏")
        val ailin = role(2).toDeckCard()!!.copy(name = "艾琳")
        val ajia = role(3).toDeckCard()!!.copy(name = "阿伽娅")

        assertEquals(
            "同首字母 A 内按完整拼音排序",
            listOf("艾琳", "阿伽娅", "安柏"),
            sortRolePool(listOf(anbo, ailin, ajia), DeckSort.Initial, emptyMap()).map { it.name },
        )
    }

    @Test
    fun `default role sort groups by official element order and keeps unknown elements last`() {
        val ice = role(1).toDeckCard()!!.copy(name = "冰", element = 301)
        val wind = role(2).toDeckCard()!!.copy(name = "风", element = 307)
        val unknown = role(3).toDeckCard()!!.copy(name = "无", element = null)
        val groups = rolePoolGroups(listOf(wind, unknown, ice), DeckSort.Default, emptyMap())
        assertEquals(listOf(301, 307, null), groups.map { it.element })
    }

    @Test
    fun `wiki index keeps channel rank and parses role weapon and camp`() {
        val nodes = listOf(
            WikiChannelNode(
                id = 233,
                list = listOf(
                    WikiCardEntry(
                        contentId = 100,
                        title = "新角色【角色牌】",
                        ext = """{"c_233":{"filter":{"text":"[\"武器/弓\",\"阵营/璃月\"]"}}}""",
                    ),
                    WikiCardEntry(
                        contentId = 101,
                        title = "旧角色【角色牌】",
                        ext = """{"c_233":{"filter":{"text":"[\"武器/单手剑\",\"阵营/蒙德\"]"}}}""",
                    ),
                ),
            ),
            WikiChannelNode(
                id = 234,
                list = listOf(WikiCardEntry(contentId = 200, title = "新行动【行动牌】")),
            ),
        )
        val index = buildWikiIndex(nodes)
        assertEquals(mapOf("新角色" to 0, "旧角色" to 1), index.roleRank)
        assertEquals(mapOf("新行动" to 0), index.actionRank)
        assertEquals(RoleWikiMeta(weapon = "弓", camp = "璃月"), index.roleMeta["新角色"])
        assertEquals(100L, index.nameToContentId["新角色"])
    }

    @Test
    fun `multi-select filters OR within a dimension and AND across dimensions`() {
        val iceBow = role(1).toDeckCard()!!.copy(name = "冰弓", element = 301)
        val fireSword = role(2).toDeckCard()!!.copy(name = "火剑", element = 303)
        val meta = mapOf(
            "冰弓" to RoleWikiMeta(weapon = "弓", camp = "璃月"),
            "火剑" to RoleWikiMeta(weapon = "单手剑", camp = "蒙德"),
        )
        assertEquals(
            listOf(1),
            filterRolePoolMulti(listOf(iceBow, fireSword), setOf(301, 303), setOf("弓"), setOf("璃月"), meta)
                .map { it.id },
        )
        assertEquals(
            "同维度 OR：冰或火都保留",
            listOf(1, 2),
            filterRolePoolMulti(listOf(iceBow, fireSword), setOf(301, 303), emptySet(), emptySet(), meta)
                .map { it.id },
        )

        val weapon = action(1).toDeckCard()!!.copy(name = "武器", cardType = 2, primaryTag = "3", cost = 1)
        val talent = action(2).toDeckCard()!!.copy(name = "天赋", cardType = 2, primaryTag = "6", cost = 1)
        val event = action(3).toDeckCard()!!.copy(name = "事件", cardType = 5, primaryTag = "", cost = 0)
        assertEquals(
            "跨维度 AND",
            listOf(1),
            filterActionPoolMulti(listOf(weapon, talent, event), setOf(2), setOf(1), setOf(2)).map { it.id },
        )
        assertEquals(
            "同维度 OR",
            listOf(1, 2),
            filterActionPoolMulti(listOf(weapon, talent, event), setOf(2), setOf(1, 3), emptySet()).map { it.id },
        )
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
