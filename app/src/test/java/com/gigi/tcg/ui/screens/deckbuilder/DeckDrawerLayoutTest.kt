// 组牌器抽屉的布局常量（V65：抽屉展开恒定铺满 Tab 以下，不再按 0.77 公式算高度）。
// 🔴 期望值一律写字面量，不由被测常量自己算出来（否则改了数字也全绿——静态验收 Y3）。
package com.gigi.tcg.ui.screens.deckbuilder

import androidx.compose.ui.unit.dp
import com.gigi.tcg.ui.screens.my.dockPeekHeightDp
import org.junit.Assert.assertEquals
import org.junit.Test

class DeckDrawerLayoutTest {

    @Test
    fun `peek equals handle plus title row so the collapsed drawer shows exactly the count row`() {
        // 手柄 48 + 标题行 48：收起态恰好只露出计数行
        assertEquals(96.dp, dockPeekHeightDp())
    }

    @Test
    fun `role slot stays sixty eight dp wide`() {
        // 68dp：K30 上 4 个角色槽 + 3 个 8dp 间距 = 296dp，仍在 360dp 宽度内
        assertEquals(68f, DRAWER_ROLE_SLOT_WIDTH_DP, 0f)
        assertEquals(6, DRAWER_ACTION_COLUMNS)
    }
}
