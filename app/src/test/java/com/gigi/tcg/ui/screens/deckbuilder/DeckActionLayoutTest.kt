// 行动牌双态（V65）：合并态按牌种聚合，平铺态逐张展开；顺序都按 id 升序，同名牌相邻。
package com.gigi.tcg.ui.screens.deckbuilder

import com.gigi.tcg.domain.deck.DeckDraft
import com.gigi.tcg.domain.deck.actionStacks
import org.junit.Assert.assertEquals
import org.junit.Test

class DeckActionLayoutTest {

    private val draft = DeckDraft(actionIds = listOf(9, 5, 2, 5, 5))

    @Test
    fun `merged keeps one tile per distinct card`() {
        assertEquals(listOf(2, 5, 9), actionTiles(draft, DeckActionLayout.Merged))
        assertEquals(listOf(1, 3, 1), actionStacks(draft).map { it.count })
    }

    @Test
    fun `flat expands copies by id order with duplicates adjacent`() {
        assertEquals(listOf(2, 5, 5, 5, 9), actionTiles(draft, DeckActionLayout.Flat))
    }

    @Test
    fun `empty deck has no tiles in either layout`() {
        assertEquals(emptyList<Int>(), actionTiles(DeckDraft(), DeckActionLayout.Merged))
        assertEquals(emptyList<Int>(), actionTiles(DeckDraft(), DeckActionLayout.Flat))
    }
}
