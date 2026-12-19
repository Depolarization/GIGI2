// 展示角色分区合并单测（2026-12-18 用户整改）：
// A 源 roles（名字+熟练度）与 B 源 covers（卡牌 id+卡面）按名字去重合并为一张「展示角色」卡的格子数据，
// 卡牌广场目录负责把 cover id 反查成手牌名、把角色名反查成卡面。

package com.gigi.tcg.domain

import com.gigi.tcg.data.model.CardsquareActionCard
import com.gigi.tcg.data.model.CardsquareBasic
import com.gigi.tcg.data.model.CardsquareRole
import com.gigi.tcg.data.model.GcgCover
import com.gigi.tcg.data.model.RoleInfo
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PlayerShowcaseTest {

    private fun role(id: Int, name: String, icon: String = "https://x/$id.png") =
        CardsquareRole(basic = CardsquareBasic(itemId = id, name = name, icon = icon))

    private fun action(id: Int, name: String, icon: String? = "https://x/a$id.png") =
        CardsquareActionCard(basic = CardsquareBasic(itemId = id, name = name, icon = icon))

    private fun cover(id: Int, image: String? = "https://x/cover$id.png", imageV2: String? = null) =
        GcgCover(id = id, image = image, imageV2 = imageV2)

    private val catalog = buildCardCatalog(
        roles = listOf(role(1107, "申鹤"), role(1504, "魈"), role(1103, "凯亚")),
        actions = listOf(action(311101, "魔导绪论")),
    )

    @Test
    fun `roles get catalog face and keep proficiency`() {
        val cards = mergeShowcaseCards(
            roles = listOf(RoleInfo(name = "申鹤", proficiency = 210), RoleInfo(name = "魈", proficiency = 151)),
            covers = emptyList(),
            catalog = catalog,
        )
        assertEquals(2, cards.size)
        assertEquals("申鹤", cards[0].name)
        assertEquals(210, cards[0].proficiency)
        assertEquals("https://x/1107.png", cards[0].faceUrl)
        assertEquals("魈", cards[1].name)
        assertEquals("https://x/1504.png", cards[1].faceUrl)
    }

    @Test
    fun `cover with same name as role provides face without duplicating the tile`() {
        val cards = mergeShowcaseCards(
            roles = listOf(RoleInfo(name = "申鹤", proficiency = 210)),
            covers = listOf(cover(1107, image = "https://x/old.png", imageV2 = "https://x/hq.png")),
            catalog = catalog,
        )
        assertEquals(1, cards.size)
        assertEquals("https://x/hq.png", cards[0].faceUrl)
        assertEquals(210, cards[0].proficiency)
    }

    @Test
    fun `unmatched covers are not appended to showcase roles`() {
        // 2026-12-18 晚用户口径：B 源 covers 里的手牌没有熟练度，不再进展示角色列表
        val cards = mergeShowcaseCards(
            roles = listOf(RoleInfo(name = "申鹤", proficiency = 210)),
            covers = listOf(cover(1103, image = "https://x/kaeya.png"), cover(311101, image = "https://x/book.png")),
            catalog = catalog,
        )
        assertEquals(1, cards.size)
        assertEquals("申鹤", cards[0].name)
        assertEquals(210, cards[0].proficiency)
    }

    @Test
    fun `covers without matching roles produce no showcase cards`() {
        val cards = mergeShowcaseCards(emptyList(), listOf(cover(999999, image = "https://x/u.png")), catalog)
        assertTrue(cards.isEmpty())
    }

    @Test
    fun `empty catalog still keeps role names and does not append covers`() {
        val cards = mergeShowcaseCards(
            roles = listOf(RoleInfo(name = "申鹤", proficiency = 210)),
            covers = listOf(cover(1103)),
            catalog = CardCatalog.EMPTY,
        )
        assertEquals(1, cards.size)
        assertEquals("申鹤", cards[0].name)
        assertNull(cards[0].faceUrl)
        assertEquals(210, cards[0].proficiency)
    }

    @Test
    fun `missing proficiency on role falls back to zero like the old chip`() {
        val cards = mergeShowcaseCards(listOf(RoleInfo(name = "申鹤", proficiency = null)), emptyList(), catalog)
        assertEquals(0, cards.single().proficiency)
    }

    @Test
    fun `catalog maps ids and role names from both pools`() {
        assertEquals("申鹤", catalog.byId[1107]?.name)
        assertTrue(catalog.byId[1107]?.isRole == true)
        assertEquals("魔导绪论", catalog.byId[311101]?.name)
        assertFalse(catalog.byId[311101]?.isRole == true)
        assertEquals(1107, catalog.rolesByName["申鹤"]?.itemId)
        assertNull(catalog.rolesByName["魔导绪论"])
    }
}