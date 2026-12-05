// 组牌器抽屉的高度口径（V57）：收起 = 手柄 + 标题行；展开 = 容器高 × 比例 − 手柄。
// 只做算术，不碰 Compose（工程无 Robolectric）。
// 🔴 期望值一律写字面量，不由被测常量自己算出来（否则改了比例也全绿——静态验收 Y3）。
package com.gigi.tcg.ui.screens.deckbuilder

import androidx.compose.ui.unit.dp
import com.gigi.tcg.ui.screens.my.dockPeekHeightDp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DeckDrawerLayoutTest {

    @Test
    fun `drawer expands to 78 percent of the container with the drag handle excluded`() {
        assertEquals(0.78f, DRAWER_EXPANDED_HEIGHT_FRACTION, 0f)
        assertEquals(6, DRAWER_ACTION_COLUMNS)
        // 800 × 0.78 − 48
        assertEquals(576f, drawerContentHeightDp(800f).value, 0.001f)
        // 870 × 0.78 − 48（Redmi Note 7 量级的容器高）
        assertEquals(630.6f, drawerContentHeightDp(870f).value, 0.001f)
        // 整块抽屉（加上 scaffold 自己画的 48dp 手柄）= 容器高 × 比例
        assertEquals(624f, drawerContentHeightDp(800f).value + 48f, 0.001f)
    }

    @Test
    fun `taller containers get a proportionally taller drawer`() {
        assertTrue(drawerContentHeightDp(900f) > drawerContentHeightDp(600f))
    }

    @Test
    fun `tiny containers are clamped to one title row`() {
        // 40 × 0.78 − 48 < 0、0 × 0.78 − 48 < 0 ⇒ 都夹到标题行高 48
        assertEquals(48f, drawerContentHeightDp(40f).value, 0.001f)
        assertEquals(48f, drawerContentHeightDp(0f).value, 0.001f)
        // 下限两侧：123 × 0.78 − 48 = 47.94 仍被夹住；124 × 0.78 − 48 = 48.72 不再被夹
        assertEquals(48f, drawerContentHeightDp(123f).value, 0.001f)
        assertEquals(48.72f, drawerContentHeightDp(124f).value, 0.001f)
    }

    @Test
    fun `peek equals handle plus title row so the collapsed drawer shows exactly the count row`() {
        // 手柄 48 + 标题行 48：收起态恰好只露出计数行
        assertEquals(96.dp, dockPeekHeightDp())
    }
}
