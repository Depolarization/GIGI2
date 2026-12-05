package com.gigi.tcg.domain.deck

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 组牌规则（V57）。覆盖面：边界（0 / 3 个角色、0 / 30 张牌）、重复牌、顺序保持（角色不排序、行动牌追加在末尾）、
 * 入参不被修改、maxCount 缺失 / 非正按默认 2（V58 统一口径 maxCopiesOf）、isDeckComplete 的四类不满足与满足。
 */
class DeckRulesTest {

    /** 乱序的满员阵容：用来证明规则函数不排序 */
    private val fullRoles = listOf(3, 1, 2)

    /** 常规牌的上限 */
    private val defaultLimit: (Int) -> Int = { DECK_DEFAULT_MAX_COPIES }

    /** n 张行动牌：每种 2 张（id = 1000 + 序号），默认上限下全部合法（n <= 32） */
    private fun cards(n: Int): List<Int> = (0 until 16).flatMap { listOf(1000 + it, 1000 + it) }.take(n)

    // ---- toggleRole ----

    @Test
    fun `toggleRole appends a new role at the end without sorting`() {
        assertEquals(DeckDraft(roleIds = listOf(3, 1, 2)), toggleRole(DeckDraft(roleIds = listOf(3, 1)), 2))
        assertEquals(DeckDraft(roleIds = listOf(7)), toggleRole(DeckDraft(), 7))
    }

    @Test
    fun `toggleRole removes a selected role and keeps the order of the rest`() {
        assertEquals(DeckDraft(roleIds = listOf(3, 2)), toggleRole(DeckDraft(roleIds = fullRoles), 1))
    }

    @Test
    fun `toggleRole is a no-op when three roles are already selected`() {
        val draft = DeckDraft(roleIds = fullRoles, actionIds = listOf(5))
        assertEquals(draft, toggleRole(draft, 4))
    }

    @Test
    fun `toggleRole still removes a selected role when the lineup is full`() {
        assertEquals(DeckDraft(roleIds = listOf(3, 1)), toggleRole(DeckDraft(roleIds = fullRoles), 2))
    }

    @Test
    fun `toggleRole does not mutate the input draft`() {
        val roleIds = mutableListOf(3, 1)
        val actionIds = mutableListOf(5)
        val draft = DeckDraft(roleIds = roleIds, actionIds = actionIds)
        toggleRole(draft, 2)
        assertEquals(listOf(3, 1), roleIds)
        assertEquals(listOf(5), actionIds)
        assertEquals(DeckDraft(roleIds = listOf(3, 1), actionIds = listOf(5)), draft)
    }

    // ---- toggleAction ----

    @Test
    fun `toggleAction appends one copy at the end`() {
        assertEquals(DeckDraft(actionIds = listOf(5, 7, 5)), toggleAction(DeckDraft(actionIds = listOf(5, 7)), 5, 2))
        assertEquals(DeckDraft(actionIds = listOf(9)), toggleAction(DeckDraft(), 9, 2))
    }

    @Test
    fun `toggleAction clears the whole stack once it reaches maxCount`() {
        assertEquals(DeckDraft(actionIds = listOf(7)), toggleAction(DeckDraft(actionIds = listOf(7, 5, 5)), 5, 2))
        assertEquals(DeckDraft(), toggleAction(DeckDraft(actionIds = listOf(5)), 5, 1))
    }

    @Test
    fun `toggleAction honours a maxCount above the default`() {
        assertEquals(DeckDraft(actionIds = listOf(5, 5, 5)), toggleAction(DeckDraft(actionIds = listOf(5, 5)), 5, 3))
    }

    @Test
    fun `toggleAction is a no-op once the deck holds thirty cards`() {
        val draft = DeckDraft(roleIds = fullRoles, actionIds = cards(30))
        assertEquals(draft, toggleAction(draft, 9999, 2))
    }

    @Test
    fun `toggleAction still clears a maxed stack when the deck is full`() {
        val result = toggleAction(DeckDraft(roleIds = fullRoles, actionIds = cards(30)), 1003, 2)
        assertEquals(cards(30).filter { it != 1003 }, result.actionIds)
        assertEquals(28, result.actionIds.size)
    }

    @Test
    fun `toggleAction treats a non-positive maxCount as the default two`() {
        // V58 统一口径（maxCopiesOf）：缺失 / 非正一律按常规 2 张，与导入校验、isDeckComplete 一致
        assertEquals(DeckDraft(actionIds = listOf(5)), toggleAction(DeckDraft(), 5, 0))
        assertEquals(DeckDraft(actionIds = listOf(5, 5)), toggleAction(DeckDraft(actionIds = listOf(5)), 5, 0))
        assertEquals(DeckDraft(), toggleAction(DeckDraft(actionIds = listOf(5, 5)), 5, 0))
        assertEquals(DeckDraft(actionIds = listOf(5, 5)), toggleAction(DeckDraft(actionIds = listOf(5)), 5, -7))
    }

    @Test
    fun `toggleAction does not mutate the input draft`() {
        val roleIds = mutableListOf(1)
        val actionIds = mutableListOf(5)
        toggleAction(DeckDraft(roleIds = roleIds, actionIds = actionIds), 5, 2)
        assertEquals(listOf(1), roleIds)
        assertEquals(listOf(5), actionIds)
    }

    // ---- removeOneAction ----

    @Test
    fun `removeOneAction removes only the last copy`() {
        val once = removeOneAction(DeckDraft(roleIds = fullRoles, actionIds = listOf(5, 7, 5)), 5)
        assertEquals(DeckDraft(roleIds = fullRoles, actionIds = listOf(5, 7)), once)
        assertEquals(DeckDraft(roleIds = fullRoles, actionIds = listOf(7)), removeOneAction(once, 5))
    }

    @Test
    fun `removeOneAction is a no-op when the card is absent and leaves the input untouched`() {
        val draft = DeckDraft(roleIds = fullRoles, actionIds = mutableListOf(5, 7))
        assertEquals(DeckDraft(roleIds = fullRoles, actionIds = listOf(5, 7)), removeOneAction(draft, 9))
        assertEquals(listOf(5, 7), draft.actionIds)
    }

    // ---- removeAllOfAction ----

    @Test
    fun `removeAllOfAction removes every copy and keeps the order of the rest`() {
        assertEquals(DeckDraft(actionIds = listOf(7, 9)), removeAllOfAction(DeckDraft(actionIds = listOf(5, 7, 5, 9)), 5))
    }

    @Test
    fun `removeAllOfAction is a no-op when the card is absent`() {
        val draft = DeckDraft(roleIds = fullRoles, actionIds = listOf(5, 7))
        assertEquals(draft, removeAllOfAction(draft, 9))
    }

    // ---- actionCount ----

    @Test
    fun `actionCount counts the copies of one card`() {
        val draft = DeckDraft(actionIds = listOf(5, 7, 5, 5))
        assertEquals(3, actionCount(draft, 5))
        assertEquals(1, actionCount(draft, 7))
    }

    @Test
    fun `actionCount is zero for an absent card or an empty deck`() {
        assertEquals(0, actionCount(DeckDraft(actionIds = listOf(5, 7)), 9))
        assertEquals(0, actionCount(DeckDraft(), 5))
    }

    // ---- actionStacks ----

    @Test
    fun `actionStacks aggregates by id in ascending order`() {
        assertEquals(
            listOf(ActionStack(5, 2), ActionStack(7, 1), ActionStack(9, 3)),
            actionStacks(DeckDraft(actionIds = listOf(9, 5, 9, 7, 5, 9))),
        )
    }

    @Test
    fun `actionStacks returns an empty list for a deck without action cards`() {
        assertEquals(emptyList<ActionStack>(), actionStacks(DeckDraft(roleIds = fullRoles)))
    }

    // ---- reconcileActions ----

    @Test
    fun `reconcileActions drops cards outside the selectable set and keeps the order of the rest`() {
        val draft = DeckDraft(roleIds = fullRoles, actionIds = listOf(5, 99, 7, 99, 5))
        assertEquals(DeckDraft(roleIds = fullRoles, actionIds = listOf(5, 7, 5)), reconcileActions(draft, setOf(5, 7)))
    }

    @Test
    fun `reconcileActions keeps everything when every card is selectable`() {
        val draft = DeckDraft(roleIds = fullRoles, actionIds = listOf(5, 7))
        assertEquals(draft, reconcileActions(draft, setOf(5, 7, 9)))
    }

    @Test
    fun `reconcileActions empties the deck when nothing is selectable`() {
        val draft = DeckDraft(roleIds = fullRoles, actionIds = listOf(5, 7))
        assertEquals(DeckDraft(roleIds = fullRoles), reconcileActions(draft, emptySet()))
    }

    // ---- isDeckComplete ----

    @Test
    fun `isDeckComplete accepts three distinct roles and thirty cards within the limits`() {
        assertTrue(isDeckComplete(DeckDraft(roleIds = fullRoles, actionIds = cards(30)), defaultLimit))
    }

    @Test
    fun `isDeckComplete does not depend on role order`() {
        assertTrue(isDeckComplete(DeckDraft(roleIds = listOf(2, 3, 1), actionIds = cards(30)), defaultLimit))
    }

    @Test
    fun `isDeckComplete rejects fewer than three roles`() {
        assertFalse(isDeckComplete(DeckDraft(roleIds = listOf(1, 2), actionIds = cards(30)), defaultLimit))
        assertFalse(isDeckComplete(DeckDraft(actionIds = cards(30)), defaultLimit))
    }

    @Test
    fun `isDeckComplete rejects duplicated roles`() {
        assertFalse(isDeckComplete(DeckDraft(roleIds = listOf(1, 1, 2), actionIds = cards(30)), defaultLimit))
    }

    @Test
    fun `isDeckComplete rejects a card count other than thirty`() {
        assertFalse(isDeckComplete(DeckDraft(roleIds = fullRoles, actionIds = cards(29)), defaultLimit))
        assertFalse(isDeckComplete(DeckDraft(roleIds = fullRoles, actionIds = cards(31)), defaultLimit))
        assertFalse(isDeckComplete(DeckDraft(roleIds = fullRoles), defaultLimit))
    }

    @Test
    fun `isDeckComplete rejects a stack above the default limit`() {
        // cards(29) 里 1000 已有 2 张，再补 1 张 → 3 张；总数仍是 30
        assertFalse(isDeckComplete(DeckDraft(roleIds = fullRoles, actionIds = cards(29) + 1000), defaultLimit))
    }

    @Test
    fun `isDeckComplete treats a non-positive limit as the default two`() {
        // 与点击加牌 / 导入校验同一口径（maxCopiesOf）：未知卡牌给的 0 按常规 2 处理，不得把整个牌组误判为超限
        assertTrue(isDeckComplete(DeckDraft(roleIds = fullRoles, actionIds = cards(30)), { 0 }))
        assertFalse(isDeckComplete(DeckDraft(roleIds = fullRoles, actionIds = cards(29) + 1000), { 0 }))
    }

    @Test
    fun `isDeckComplete compares each stack against the limit given for its own id`() {
        // 1000 是限 1 张的牌（如秘传），其余限 2
        val limits: (Int) -> Int = { if (it == 1000) 1 else 2 }
        assertFalse(isDeckComplete(DeckDraft(roleIds = fullRoles, actionIds = cards(30)), limits))

        // 1000 只带 1 张、1015 补 1 张：仍是 30 张且每种都不超自己的上限
        val singleLimited = listOf(1000) + (1..14).flatMap { listOf(1000 + it, 1000 + it) } + listOf(1015)
        assertEquals(30, singleLimited.size)
        assertTrue(isDeckComplete(DeckDraft(roleIds = fullRoles, actionIds = singleLimited), limits))
    }
}
