// V72 胜冠摘要 / 预取 / 只读映射的 JVM 回归锁。
package com.gigi.tcg.ui.screens.my

import com.gigi.tcg.data.model.GcgChallengeBasic
import com.gigi.tcg.data.model.GcgChallengeDeck
import com.gigi.tcg.data.model.GcgChallengeRecordData
import com.gigi.tcg.data.model.GcgDeck
import com.gigi.tcg.data.model.GcgDeckCard
import com.gigi.tcg.data.model.GcgSchedule
import com.gigi.tcg.ui.screens.deckbuilder.buildReadOnlyDeckSeed
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChallengeSummaryTest {

    private fun record(
        winCount: Int?,
        hasData: Boolean?,
        deckWins: List<Int> = emptyList(),
    ) = GcgChallengeRecordData(
        basic = GcgChallengeBasic(
            schedule = GcgSchedule(id = 299, name = "26年10月上"),
            winCnt = winCount,
            hasData = hasData,
        ),
        deckList = deckWins.map { win ->
            GcgChallengeDeck(deck = GcgDeck(avatarCards = listOf(GcgDeckCard(name = "角色"))), winCnt = win)
        },
        honorCharacter = emptyList(),
    )

    @Test
    fun `five wins is a streak`() {
        val summary = challengeWinSummaryOf(record(5, true, listOf(5, 1, 0)))
        assertEquals(ChallengeOutcome.Wins(5), summary.outcome)
    }

    @Test
    fun `zero wins with decks is not not-joined`() {
        val summary = challengeWinSummaryOf(record(0, true, listOf(0)))
        assertEquals(ChallengeOutcome.ZeroWins, summary.outcome)
    }

    @Test
    fun `has_data false is not joined even if medal fields exist`() {
        val summary = challengeWinSummaryOf(record(0, false, emptyList()))
        assertEquals(ChallengeOutcome.NotJoined, summary.outcome)
    }

    @Test
    fun `missing basic win count falls back to best deck`() {
        val summary = challengeWinSummaryOf(record(null, true, listOf(2, 4, 1)))
        assertEquals(ChallengeOutcome.Wins(4), summary.outcome)
    }

    @Test
    fun `null record is not joined for sheet placeholder`() {
        assertEquals(ChallengeOutcome.NotJoined, challengeWinSummaryOf(null).outcome)
    }

    @Test
    fun `prefetch queues selected then first visible rows without duplicates`() {
        val schedules = (1..9).map { GcgSchedule(id = it, name = "旬$it") }
        assertEquals(listOf(5, 1, 2, 3), challengePrefetchScheduleIds(selectedIndex = 4, schedules = schedules))
        assertEquals(listOf(1, 2, 3), challengePrefetchScheduleIds(selectedIndex = 0, schedules = schedules))
    }

    @Test
    fun `deck metadata expands num and counts kinds`() {
        val deck = GcgDeck(
            avatarCards = listOf(GcgDeckCard(name = "凯亚")),
            actionCards = listOf(
                GcgDeckCard(id = 1, name = "祭礼剑", num = 2),
                GcgDeckCard(id = 2, name = "元素共鸣", num = null),
                GcgDeckCard(id = 3, name = "写了零", num = 0),
            ),
        )
        assertEquals(4, challengeDeckActionCount(deck))
        assertEquals(3, challengeDeckActionKinds(deck))
        assertEquals("凯亚", challengeDeckName(deck, fallback = "牌组"))
        assertEquals("胜冠之试", challengeDeckName(GcgDeck(name = "胜冠之试"), fallback = "牌组"))
    }

    @Test
    fun `readonly seed maps deck to draft without touching local storage`() {
        val deck = GcgDeck(
            avatarCards = listOf(
                GcgDeckCard(id = 1, name = "凯亚", image = "r1"),
                GcgDeckCard(id = 2, name = "安柏", image = "r2"),
                GcgDeckCard(id = 3, name = "丽莎", image = "r3"),
            ),
            actionCards = listOf(
                GcgDeckCard(id = 11, name = "祭礼剑", image = "a1", num = 2),
                GcgDeckCard(id = 12, name = "运筹帷幄", image = "a2", num = 1),
            ),
        )
        val seed = buildReadOnlyDeckSeed(deck, scheduleName = "26年10月上", winCount = 5)
        assertNotNull(seed)
        assertEquals(listOf(1, 2, 3), seed!!.draft.roleIds)
        assertEquals(listOf(11, 11, 12), seed.draft.actionIds)
        assertEquals(5, seed.cards.size)
        assertEquals("26年10月上", seed.scheduleName)
        assertEquals(5, seed.winCount)
        assertNull(buildReadOnlyDeckSeed(GcgDeck(), "26年10月上", 0))
    }

    @Test
    fun `readonly view model rejects edit mutators but allows share code`() {
        val src = File("src/jvmSharedMain/kotlin/com/gigi/tcg/ui/screens/deckbuilder/DeckBuilderViewModel.kt").readText()
        listOf(
            "fun importCode(",
            "fun clear()",
            "fun toggleRoleCard(",
            "fun cycleActionCard(",
            "fun removeOneActionCard(",
            "fun removeAllActionCards(",
            "fun removeRoleCard(",
            "fun undo()",
            "fun redo()",
        ).forEach { signature ->
            val body = src.substringAfter(signature).substringBefore("\n    }")
            assertTrue("$signature 必须在 VM 层拒绝只读编辑", body.contains("if (readOnly) return"))
        }
        val generateBody = src.substringAfter("fun generateShareCode(").substringBefore("\n    }")
        assertTrue(
            "只读态必须允许生成分享码（只读只限制编辑，不限制产出）",
            !generateBody.contains("if (readOnly) return"),
        )
        assertFalse("只读 init 不得读本地草稿", src.substringAfter("val seed = readOnlySeed").substringBefore("} else {")
            .contains("deckDraftStore.load()"))
        // P1-3b：readOnlyFactory 随 Application 依赖移回 :app，两处源码合起来看（判据不变）
        val factorySrc = File("../app/src/main/java/com/gigi/tcg/ui/screens/deckbuilder/DeckBuilderViewModelFactories.kt").readText()
        assertTrue("只读 factory 必须存在", (src + factorySrc).contains("readOnlyFactory("))
    }
}
