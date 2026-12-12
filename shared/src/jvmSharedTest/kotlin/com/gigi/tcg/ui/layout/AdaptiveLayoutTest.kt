// P2-6 自适应列数的纯口径测试：只测数学，不碰 Compose。
//
// 覆盖验收单点名的档位（360/600/960/1280/1920）+ 三个边界（极小宽、上限夹取、gap=0）。
// 各档的期望值不是拍脑袋：360/960/1280/1920 用的是各调用点的真实常量
// （图鉴 100/8/8、卡背 100/8/8、角色池 62/6/10、行动池 50/6/10），见下面每个用例的注释。
package com.gigi.tcg.ui.layout

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AdaptiveLayoutTest {

    /** 图鉴/卡背口径：最小格宽 100dp、间距 8dp、上限 8 列（可用宽 = 屏宽 − 左右内边距） */
    private fun wikiColumns(screenWidthDp: Float, paddingDp: Float = 12f): Int = adaptiveColumns(
        availableWidthDp = screenWidthDp - paddingDp * 2,
        minItemWidthDp = 100f,
        gapDp = 8f,
        maxColumns = 8,
    )

    /** 卡池口径：角色 62dp / 行动 50dp，间距 6dp，上限 10 列 */
    private fun poolColumns(screenWidthDp: Float, minItemWidthDp: Float): Int = adaptiveColumns(
        availableWidthDp = screenWidthDp - 12f * 2,
        minItemWidthDp = minItemWidthDp,
        gapDp = 6f,
        maxColumns = 10,
    )

    @Test
    fun `360dp 手机保持现列数不变`() {
        // 图鉴 336dp 可用宽 ⇒ 3 列（改版前写死 3）
        assertEquals(3, wikiColumns(360f))
        // 卡背 328dp 可用宽（左右各 16dp）⇒ 3 列
        assertEquals(3, wikiColumns(360f, paddingDp = 16f))
        // 角色池 ⇒ 5 列（改版前写死 5）
        assertEquals(5, poolColumns(360f, minItemWidthDp = 62f))
        // 行动池 ⇒ 6 列（改版前写死 6）
        assertEquals(6, poolColumns(360f, minItemWidthDp = 50f))
    }

    @Test
    fun `600dp 折叠屏与平板逐级增列`() {
        // 图鉴：(600-24+8)/108 = 5.4 ⇒ 5
        assertEquals(5, wikiColumns(600f))
        // 角色池：(576+6)/68 = 8.5 ⇒ 8
        assertEquals(8, poolColumns(600f, minItemWidthDp = 62f))
    }

    @Test
    fun `960dp 达到各自上限`() {
        // 图鉴：(960-24+8)/108 = 8.7 ⇒ 8（上限 8，不再往上）
        assertEquals(8, wikiColumns(960f))
        // 卡背同口径
        assertEquals(8, wikiColumns(960f, paddingDp = 16f))
        // 卡池：(936+6)/68 = 13.8 ⇒ 夹到 10
        assertEquals(10, poolColumns(960f, minItemWidthDp = 62f))
        assertEquals(10, poolColumns(960f, minItemWidthDp = 50f))
    }

    @Test
    fun `1280dp 与 1920dp 被上限锁住`() {
        listOf(1280f, 1920f).forEach { width ->
            assertEquals("图鉴 $width", 8, wikiColumns(width))
            assertEquals("角色池 $width", 10, poolColumns(width, minItemWidthDp = 62f))
            assertEquals("行动池 $width", 10, poolColumns(width, minItemWidthDp = 50f))
        }
    }

    @Test
    fun `列数随宽度单调不减`() {
        var previous = 0
        var width = 200f
        while (width <= 2000f) {
            val columns = wikiColumns(width)
            assertTrue("$width dp: $columns 应 ≥ 上一档 $previous", columns >= previous)
            assertTrue("$width dp: $columns 不应超过上限 8", columns <= 8)
            previous = columns
            width += 20f
        }
    }

    @Test
    fun `极小或非法宽度回落 1 列`() {
        assertEquals(1, adaptiveColumns(availableWidthDp = 10f, minItemWidthDp = 100f, gapDp = 8f, maxColumns = 8))
        assertEquals(1, adaptiveColumns(availableWidthDp = 0f, minItemWidthDp = 100f, gapDp = 8f, maxColumns = 8))
        assertEquals(1, adaptiveColumns(availableWidthDp = -50f, minItemWidthDp = 100f, gapDp = 8f, maxColumns = 8))
        assertEquals(1, adaptiveColumns(availableWidthDp = Float.NaN, minItemWidthDp = 100f, gapDp = 8f, maxColumns = 8))
        // 最小格宽非法（调用点常量写错）：没有分母，直接给上限，不静默退化成 1 列
        assertEquals(6, adaptiveColumns(availableWidthDp = 960f, minItemWidthDp = 0f, gapDp = 8f, maxColumns = 6))
    }

    @Test
    fun `上限为 1 或 0 时始终 1 列`() {
        assertEquals(1, adaptiveColumns(availableWidthDp = 1920f, minItemWidthDp = 50f, gapDp = 6f, maxColumns = 1))
        assertEquals(1, adaptiveColumns(availableWidthDp = 1920f, minItemWidthDp = 50f, gapDp = 6f, maxColumns = 0))
    }

    @Test
    fun `间距为 0 时按纯宽度整除`() {
        // 360/100 = 3.6 ⇒ 3；900/100 = 9 ⇒ 9（正好整除，不能因为浮点少给一列）
        assertEquals(3, adaptiveColumns(360f, 100f, 0f, 8))
        assertEquals(9, adaptiveColumns(900f, 100f, 0f, 10))
        // 负的间距按 0 处理（不放大列数）
        assertEquals(3, adaptiveColumns(360f, 100f, -8f, 8))
    }

    @Test
    fun `正好塞满时不丢列`() {
        // 3 * 100 + 2 * 8 = 316 ≤ 324，第 4 列需要 4*100+3*8=424 > 324
        assertEquals(3, adaptiveColumns(324f, 100f, 8f, 8))
        assertEquals(4, adaptiveColumns(424f, 100f, 8f, 8))
    }

    @Test
    fun `宽窗内容宽口径是 1200dp`() {
        assertEquals(1200f, DESKTOP_CONTENT_MAX_WIDTH_DP)
    }
}
