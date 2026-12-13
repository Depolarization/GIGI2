// 组牌器当前牌组栏的布局常量（2026-12-13：桌面从底部抽屉改为右侧常驻栏）。
// 🔴 期望值一律写字面量，不由被测常量自己算出来（否则改了数字也全绿——静态验收 Y3）。
package com.gigi.tcg.ui.screens.deckbuilder

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DeckDrawerLayoutTest {

    @Test
    fun `desktop side panel keeps a readable width on wide windows`() {
        // 640dp 窗口：侧栏 320，卡池仍剩 320；1712dp：侧栏封顶 420
        assertEquals(320f, deckSidePanelWidthDp(640f).value, 0.001f)
        assertEquals(420f, deckSidePanelWidthDp(1712f).value, 0.001f)
        assertEquals(384f, deckSidePanelWidthDp(1200f).value, 0.001f)
    }

    @Test
    fun `desktop side panel never takes more than fifty five percent`() {
        // 极窄窗口仍先保卡池：500dp 时侧栏最多 275，不再硬塞 320
        assertTrue(deckSidePanelWidthDp(500f).value <= 275f + 0.001f)
        assertTrue(deckSidePanelWidthDp(800f).value >= 320f)
    }

    @Test
    fun `role slot stays sixty eight dp wide`() {
        // 68dp：K30 上 4 个角色槽 + 3 个 8dp 间距 = 296dp，仍在 360dp 宽度内
        assertEquals(68f, DRAWER_ROLE_SLOT_WIDTH_DP, 0f)
        assertEquals(6, DRAWER_ACTION_COLUMNS)
    }
}
