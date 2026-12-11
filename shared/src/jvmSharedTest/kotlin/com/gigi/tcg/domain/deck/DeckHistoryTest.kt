// 撤销 / 重做栈的纯函数测试（V64）：栈上限、record 清空 redo、空栈返回 null。
// 这三条是 UI 行为的地基：上限不生效会无界吃内存，record 不清 redo 会出现「撤销后又冒出一条未来」。
package com.gigi.tcg.domain.deck

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DeckHistoryTest {

    private fun draft(role: Int) = DeckDraft(roleIds = listOf(role))

    @Test
    fun `undo and redo walk the same snapshots back and forth`() {
        val history = DeckHistory()
        val a = draft(1)
        val b = draft(2)

        assertFalse(history.canUndo)
        assertFalse(history.canRedo)
        assertNull(history.undo(b))
        assertNull(history.redo(a))

        history.record(a)
        assertEquals(a, history.undo(b))
        assertTrue(history.canRedo)
        assertEquals(b, history.redo(a))
        assertFalse(history.canRedo)
        assertEquals(a, history.undo(b))
    }

    @Test
    fun `a new edit wipes the redo branch`() {
        val history = DeckHistory()
        history.record(draft(1))
        history.undo(draft(2))
        assertTrue(history.canRedo)

        history.record(draft(3))
        assertFalse("record 必须清空 redo", history.canRedo)
        assertNull(history.redo(draft(4)))
    }

    @Test
    fun `stack keeps only the newest fifty snapshots`() {
        val history = DeckHistory()
        repeat(60) { index -> history.record(draft(index)) }

        var current = draft(999)
        var undone = 0
        var last: DeckDraft? = null
        while (true) {
            val previous = history.undo(current) ?: break
            last = previous
            current = previous
            undone++
        }

        assertEquals("上限 50 步", 50, undone)
        // 保留的是最新 50 条：最早可回退到第 10 次编辑前的快照
        assertEquals(draft(10), last)
    }

    @Test
    fun `custom limit is honoured`() {
        val history = DeckHistory(limit = 3)
        repeat(5) { index -> history.record(draft(index)) }

        var undone = 0
        while (history.undo(draft(99)) != null) undone++

        assertEquals(3, undone)
    }
}
