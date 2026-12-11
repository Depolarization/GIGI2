package com.gigi.tcg.domain.deck

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.int
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 卡池本地筛选（V57）。核心用例逐条比对服务端筛选真值
 * app/src/test/resources/cardsquare/filter_truth.json（行 = [item_id, card_type, card_tag[0], skill_value]）。
 */
class DeckPoolFilterTest {

    private val json = Json { ignoreUnknownKeys = true }

    private val fixture: JsonObject by lazy {
        val stream = checkNotNull(javaClass.getResourceAsStream(FIXTURE_PATH)) { "测试资源缺失：$FIXTURE_PATH" }
        val raw = stream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        json.parseToJsonElement(raw).jsonObject
    }

    /** 夹具行 → [ActionCardRef]（第 4 列 skill_value 的原值即 cost） */
    private fun parseCards(rows: JsonArray): List<ActionCardRef> = rows.map { row ->
        row.jsonArray.let {
            ActionCardRef(
                id = it[0].jsonPrimitive.int,
                cardType = it[1].jsonPrimitive.intOrNull,
                primaryTag = it[2].jsonPrimitive.contentOrNull,
                cost = it[3].jsonPrimitive.intOrNull,
            )
        }
    }

    private fun parseIds(rows: JsonArray): Set<Int> = rows.map { it.jsonPrimitive.int }.toSet()

    private fun List<ActionCardRef>.ids(): List<Int> = map { it.id }

    /** truth 的键 → 本地筛选结果：tagN → tagId = N，typeN → typeId = N，costN → costId = N */
    private fun localIdsFor(cards: List<ActionCardRef>, key: String): Set<Int> {
        val filtered = when {
            key.startsWith("tag") ->
                filterActionCards(cards, typeId = null, tagId = key.removePrefix("tag").toInt(), costId = null)
            key.startsWith("type") ->
                filterActionCards(cards, typeId = key.removePrefix("type").toInt(), tagId = null, costId = null)
            key.startsWith("cost") ->
                filterActionCards(cards, typeId = null, tagId = null, costId = key.removePrefix("cost").toInt())
            else -> error("真值夹具里有未知的筛选键：$key")
        }
        return filtered.ids().toSet()
    }

    // ---- 服务端真值逐条比对 ----

    @Test
    fun `every tag, type and cost filter matches the server-side truth`() {
        val cards = parseCards(fixture["cards"]!!.jsonArray)
        assertTrue("夹具没有读到卡牌行", cards.isNotEmpty())

        val truth = fixture["truth"]!!.jsonObject
        val expectedKeys = (1..10).map { "tag$it" } + listOf("type2", "type5", "type6") + (1..8).map { "cost$it" }
        assertEquals(expectedKeys.toSet(), truth.keys)

        for ((key, expectedRows) in truth) {
            val expected = parseIds(expectedRows.jsonArray)
            val actual = localIdsFor(cards, key)
            // 失败信息先给差异（漏掉 / 多出），assertEquals 再补完整的两个集合
            val message = "筛选 $key 与服务端真值不一致（漏掉 ${expected - actual}，多出 ${actual - expected}）"
            assertEquals(message, expected, actual)
        }
    }

    @Test
    fun `talent and resonance tags match the role-filtered truth`() {
        assertEquals(CardsquareFilterIds.TAG_TALENT, actionTagId("6"))
        assertEquals(CardsquareFilterIds.TAG_RESONANCE, actionTagId("105"))

        val roleFiltered = fixture["roleFiltered"]!!.jsonObject
        val roleCards = parseCards(roleFiltered["cards"]!!.jsonArray)
        assertEquals(4, roleCards.size)

        val resonance = filterActionCards(roleCards, typeId = null, tagId = 8, costId = null).ids().toSet()
        assertEquals(setOf(331101, 331102), resonance)
        assertEquals(parseIds(roleFiltered["truth"]!!.jsonObject["tag8"]!!.jsonArray), resonance)

        // 天赋牌（tag 3）同理。⚠️ 夹具这 4 行是两次探测的并集（[1101] 一次、[1101, 1102] 一次），真值各对应其中一次，
        // 所以天赋只能断言包含：truth.tag3 = [211011]（甘雨）⊆ 本地结果 {211011, 211021}——
        // 服务端把某张天赋判给哪个角色本地无从得知（见设计 §2.1），本地规则只负责「天赋牌归到 tag 3」
        val talents = filterActionCards(roleCards, typeId = null, tagId = 3, costId = null).ids().toSet()
        assertEquals(setOf(211011, 211021), talents)
        val talentTruth = parseIds(roleFiltered["truth"]!!.jsonObject["tag3"]!!.jsonArray)
        assertTrue("天赋真值应包含在本地结果里：$talentTruth ⊆ $talents", talents.containsAll(talentTruth))
    }

    @Test
    fun `filterActionCards ANDs the same way the server does`() {
        val cards = parseCards(fixture["cards"]!!.jsonArray)
        val truth = fixture["truth"]!!.jsonObject
        val expected = parseIds(truth["tag7"]!!.jsonArray)
            .intersect(parseIds(truth["type6"]!!.jsonArray))
            .intersect(parseIds(truth["cost1"]!!.jsonArray))
        assertTrue("交集不应为空，否则这条用例没有覆盖力", expected.isNotEmpty())

        val actual = filterActionCards(cards, typeId = 6, tagId = 7, costId = 1).ids().toSet()
        assertEquals(expected, actual)
    }

    // ---- actionTagId / costFilterId ----

    @Test
    fun `actionTagId maps every known primary tag to its filter id`() {
        assertEquals(CardsquareFilterIds.TAG_WEAPON, actionTagId("3"))
        assertEquals(CardsquareFilterIds.TAG_ARTIFACT, actionTagId("4"))
        assertEquals(CardsquareFilterIds.TAG_TALENT, actionTagId("6"))
        assertEquals(CardsquareFilterIds.TAG_FOOD, actionTagId("101"))
        assertEquals(CardsquareFilterIds.TAG_ITEM, actionTagId("102"))
        assertEquals(CardsquareFilterIds.TAG_PARTNER, actionTagId("103"))
        assertEquals(CardsquareFilterIds.TAG_PLACE, actionTagId("104"))
        assertEquals(CardsquareFilterIds.TAG_RESONANCE, actionTagId("105"))
        assertEquals(CardsquareFilterIds.TAG_LEGEND, actionTagId("7"))
    }

    @Test
    fun `actionTagId falls back to the other tag for anything unknown`() {
        for (unknown in listOf(null, "", "11", "708", "409", "2", "106", "999")) {
            assertEquals("primaryTag=$unknown 应归「其他标签」", CardsquareFilterIds.TAG_OTHER, actionTagId(unknown))
        }
    }

    @Test
    fun `costFilterId maps costs zero to six and sends everything else to other`() {
        assertEquals(CardsquareFilterIds.COST_ZERO, costFilterId(0))
        assertEquals(2, costFilterId(1))
        assertEquals(6, costFilterId(5))
        assertEquals(7, costFilterId(6))
        assertEquals(CardsquareFilterIds.COST_OTHER, costFilterId(7))
        assertEquals(CardsquareFilterIds.COST_OTHER, costFilterId(-1))
        assertEquals(CardsquareFilterIds.COST_OTHER, costFilterId(null))
    }

    @Test
    fun `filter ids keep the numbering of common_conf`() {
        assertEquals(1, CardsquareFilterIds.TAG_WEAPON)
        assertEquals(2, CardsquareFilterIds.TAG_ARTIFACT)
        assertEquals(3, CardsquareFilterIds.TAG_TALENT)
        assertEquals(4, CardsquareFilterIds.TAG_FOOD)
        assertEquals(5, CardsquareFilterIds.TAG_ITEM)
        assertEquals(6, CardsquareFilterIds.TAG_PARTNER)
        assertEquals(7, CardsquareFilterIds.TAG_PLACE)
        assertEquals(8, CardsquareFilterIds.TAG_RESONANCE)
        assertEquals(9, CardsquareFilterIds.TAG_OTHER)
        assertEquals(10, CardsquareFilterIds.TAG_LEGEND)
        assertEquals(2, CardsquareFilterIds.TYPE_MODIFY)
        assertEquals(5, CardsquareFilterIds.TYPE_EVENT)
        assertEquals(6, CardsquareFilterIds.TYPE_ASSIST)
        assertEquals(1, CardsquareFilterIds.COST_ZERO)
        assertEquals(8, CardsquareFilterIds.COST_OTHER)
    }

    // ---- filterActionCards：null 不限 / AND / 保序 ----

    @Test
    fun `null filters mean unrestricted and keep the input order`() {
        val cards = listOf(
            ActionCardRef(id = 9, cardType = 5, primaryTag = "", cost = null),
            ActionCardRef(id = 4, cardType = 2, primaryTag = "3", cost = 2),
            ActionCardRef(id = 7, cardType = 6, primaryTag = "103", cost = 0),
        )
        assertEquals(cards, filterActionCards(cards, typeId = null, tagId = null, costId = null))
        // cost 为 null 的牌只落在「其他花费」里
        val otherCost = filterActionCards(cards, typeId = null, tagId = null, costId = CardsquareFilterIds.COST_OTHER).ids()
        assertEquals(listOf(9), otherCost)
        assertEquals(emptyList<ActionCardRef>(), filterActionCards(emptyList(), typeId = null, tagId = null, costId = null))
    }

    @Test
    fun `filterActionCards ANDs the three dimensions`() {
        val cards = listOf(
            ActionCardRef(id = 9, cardType = 5, primaryTag = "", cost = null),
            ActionCardRef(id = 4, cardType = 2, primaryTag = "3", cost = 2),
            ActionCardRef(id = 7, cardType = 6, primaryTag = "103", cost = 0),
        )
        fun ids(typeId: Int?, tagId: Int?, costId: Int?) = filterActionCards(cards, typeId, tagId, costId).ids()
        val modify = CardsquareFilterIds.TYPE_MODIFY
        val weapon = CardsquareFilterIds.TAG_WEAPON

        // 单维度
        assertEquals(listOf(7), ids(typeId = CardsquareFilterIds.TYPE_ASSIST, tagId = null, costId = null))
        assertEquals(listOf(4), ids(typeId = null, tagId = weapon, costId = null))
        assertEquals(listOf(7), ids(typeId = null, tagId = null, costId = CardsquareFilterIds.COST_ZERO))
        // 两维度：类型与标签要同时满足
        assertEquals(listOf(4), ids(typeId = modify, tagId = weapon, costId = null))
        assertEquals(emptyList<Int>(), ids(typeId = modify, tagId = CardsquareFilterIds.TAG_PARTNER, costId = null))
        // 三维度：4 号牌花费 2 → 花费筛选 id 3
        assertEquals(listOf(4), ids(typeId = modify, tagId = weapon, costId = 3))
        assertEquals(emptyList<Int>(), ids(typeId = modify, tagId = weapon, costId = CardsquareFilterIds.COST_ZERO))
    }

    // ---- filterRoles ----

    @Test
    fun `filterRoles keeps the roles of one element in input order`() {
        val roles = listOf(
            RoleRef(id = 1102, element = 4),
            RoleRef(id = 1101, element = 3),
            RoleRef(id = 1301, element = 3),
            RoleRef(id = 1502, element = null),
        )
        assertEquals(listOf(RoleRef(1102, 4)), filterRoles(roles, elementId = 4))
        assertEquals(listOf(RoleRef(1101, 3), RoleRef(1301, 3)), filterRoles(roles, elementId = 3))
        // 没有该元素的角色 → 空；元素未知的角色不算进任何元素
        assertEquals(emptyList<RoleRef>(), filterRoles(roles, elementId = 9))
    }

    @Test
    fun `filterRoles with no element returns every role in input order`() {
        val roles = listOf(RoleRef(id = 1102, element = 4), RoleRef(id = 1502, element = null), RoleRef(id = 1101, element = 3))
        assertEquals(roles, filterRoles(roles, elementId = null))
        assertEquals(emptyList<RoleRef>(), filterRoles(emptyList(), elementId = null))
    }

    private companion object {
        const val FIXTURE_PATH = "/cardsquare/filter_truth.json"
    }
}
