package com.gigi.tcg.domain.deck

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 分享码导入的本地判定（V57）：五条判定顺序各一条（含先后次序）、不满编 Ok、角色去重保序、maxCount 兜底。
 */
class DeckImportTest {

    /** 乱序阵容 */
    private val roles = listOf(3, 1, 2)

    private fun card(id: Int, maxCount: Int? = 2) = ImportCard(id = id, maxCount = maxCount)

    private fun assertOk(result: DeckImportResult): DeckDraft {
        assertTrue("应为 Ok，实际为 $result", result is DeckImportResult.Ok)
        return (result as DeckImportResult.Ok).draft
    }

    private fun assertInvalid(result: DeckImportResult): DeckImportInvalid {
        assertTrue("应为 Invalid，实际为 $result", result is DeckImportResult.Invalid)
        return (result as DeckImportResult.Invalid).reason
    }

    // ---- 判定顺序 1：角色去重后为空 → NotRecognized ----

    @Test
    fun `step 1 empty roles after dedup are not recognized`() {
        assertEquals(
            DeckImportResult.NotRecognized,
            importDeck(roleIds = emptyList(), actionCards = listOf(card(311101))),
        )
        assertEquals(DeckImportResult.NotRecognized, importDeck(roleIds = emptyList(), actionCards = emptyList()))
    }

    // ---- 判定顺序 2：角色 > 3 → TOO_MANY_ROLES（先于行动牌的张数与份数）----

    @Test
    fun `step 2 more than three distinct roles wins over broken cards`() {
        val result = importDeck(roleIds = listOf(1, 2, 3, 4), actionCards = (1..31).map { card(it) })
        assertEquals(DeckImportInvalid.TOO_MANY_ROLES, assertInvalid(result))
    }

    // ---- 判定顺序 3：行动牌 > 30 → TOO_MANY_ACTIONS（先于份数）----

    @Test
    fun `step 3 more than thirty cards wins over an over-limit kind`() {
        val actionCards = (1..29).map { card(it) } + listOf(card(100), card(100), card(100))
        assertEquals(DeckImportInvalid.TOO_MANY_ACTIONS, assertInvalid(importDeck(roleIds = roles, actionCards = actionCards)))
    }

    // ---- 判定顺序 4：任一种超份数 → TOO_MANY_COPIES ----

    @Test
    fun `step 4 a kind above its maxCount is invalid`() {
        val actionCards = listOf(card(100), card(100), card(100), card(101))
        assertEquals(DeckImportInvalid.TOO_MANY_COPIES, assertInvalid(importDeck(roleIds = roles, actionCards = actionCards)))
    }

    // ---- 判定顺序 5：其余 → Ok ----

    @Test
    fun `step 5 a full deck is accepted`() {
        val ids = (1..15).flatMap { listOf(1000 + it, 1000 + it) }
        val draft = assertOk(importDeck(roleIds = roles, actionCards = ids.map { card(it) }))
        assertEquals(DeckDraft(roleIds = roles, actionIds = ids), draft)
    }

    @Test
    fun `step 5 an under-filled deck is accepted`() {
        val short = assertOk(importDeck(roleIds = listOf(2, 1), actionCards = listOf(card(7), card(5))))
        assertEquals(DeckDraft(roleIds = listOf(2, 1), actionIds = listOf(7, 5)), short)

        val rolesOnly = assertOk(importDeck(roleIds = listOf(2), actionCards = emptyList()))
        assertEquals(DeckDraft(roleIds = listOf(2)), rolesOnly)
    }

    @Test
    fun `thirty cards are the exact boundary and thirty one are too many`() {
        val thirty = (1..15).flatMap { listOf(card(1000 + it), card(1000 + it)) }
        assertEquals(30, thirty.size)
        assertOk(importDeck(roleIds = roles, actionCards = thirty))
        assertInvalid(importDeck(roleIds = roles, actionCards = thirty + card(9999)))
    }

    // ---- 角色去重保序 ----

    @Test
    fun `duplicate roles are deduplicated keeping the first-seen order`() {
        val roleIds = mutableListOf(3, 1, 3, 2, 1)
        val draft = assertOk(importDeck(roleIds = roleIds, actionCards = listOf(card(7))))
        assertEquals(listOf(3, 1, 2), draft.roleIds)
        assertEquals(listOf(3, 1, 3, 2, 1), roleIds)
    }

    @Test
    fun `the same role repeated more than three times still counts as one role`() {
        val draft = assertOk(importDeck(roleIds = listOf(5, 5, 5, 5), actionCards = emptyList()))
        assertEquals(listOf(5), draft.roleIds)
    }

    @Test
    fun `action ids keep their input order including duplicates`() {
        val actionCards = listOf(card(9), card(4), card(9), card(4))
        assertEquals(listOf(9, 4, 9, 4), assertOk(importDeck(roleIds = roles, actionCards = actionCards)).actionIds)
    }

    // ---- maxCount 兜底 ----

    @Test
    fun `a null maxCount falls back to the default of two`() {
        assertEquals(2, DECK_DEFAULT_MAX_COPIES)
        assertOk(importDeck(roleIds = roles, actionCards = listOf(card(5, null), card(5, null))))
        val three = (1..3).map { card(5, null) }
        assertEquals(DeckImportInvalid.TOO_MANY_COPIES, assertInvalid(importDeck(roleIds = roles, actionCards = three)))
    }

    @Test
    fun `a non-positive maxCount falls back to the default of two`() {
        // V58 统一口径（maxCopiesOf）：缺失 / 非正一律按常规 2 张
        assertOk(importDeck(roleIds = roles, actionCards = listOf(card(5, 0))))
        val twoWithZero = listOf(card(5, 0), card(5, 0))
        assertOk(importDeck(roleIds = roles, actionCards = twoWithZero))
        val threeWithZero = (1..3).map { card(5, 0) }
        assertEquals(DeckImportInvalid.TOO_MANY_COPIES, assertInvalid(importDeck(roleIds = roles, actionCards = threeWithZero)))

        assertOk(importDeck(roleIds = roles, actionCards = listOf(card(5, -3), card(5, -3))))
        val threeWithNegative = (1..3).map { card(5, -3) }
        assertEquals(DeckImportInvalid.TOO_MANY_COPIES, assertInvalid(importDeck(roleIds = roles, actionCards = threeWithNegative)))
    }

    @Test
    fun `a maxCount of one rejects the second copy`() {
        assertOk(importDeck(roleIds = roles, actionCards = listOf(card(330001, 1))))
        val legendTwice = listOf(card(330001, 1), card(330001, 1))
        assertEquals(DeckImportInvalid.TOO_MANY_COPIES, assertInvalid(importDeck(roleIds = roles, actionCards = legendTwice)))
    }
}
