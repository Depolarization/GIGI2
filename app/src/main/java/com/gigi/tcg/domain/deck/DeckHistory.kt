// 组牌器草稿的撤销 / 重做栈（V61）：纯内存、纯 Kotlin，不落盘。
// 只保存 DeckDraft 快照；服务端剔除 / 卡面资料变化不进栈（它们不是玩家的一次编辑）。

package com.gigi.tcg.domain.deck

internal class DeckHistory(private val limit: Int = 50) {
    private val undoStack = ArrayDeque<DeckDraft>()
    private val redoStack = ArrayDeque<DeckDraft>()

    val canUndo: Boolean get() = undoStack.isNotEmpty()
    val canRedo: Boolean get() = redoStack.isNotEmpty()

    /** 记录一次编辑前的快照；新编辑会清空重做栈 */
    fun record(before: DeckDraft) {
        undoStack.addLast(before)
        while (undoStack.size > limit) undoStack.removeFirst()
        redoStack.clear()
    }

    /** 返回上一步快照，并把当前状态压进重做栈 */
    fun undo(current: DeckDraft): DeckDraft? {
        val previous = undoStack.removeLastOrNull() ?: return null
        redoStack.addLast(current)
        return previous
    }

    /** 返回重做快照，并把当前状态压回撤销栈 */
    fun redo(current: DeckDraft): DeckDraft? {
        val next = redoStack.removeLastOrNull() ?: return null
        undoStack.addLast(current)
        return next
    }
}
