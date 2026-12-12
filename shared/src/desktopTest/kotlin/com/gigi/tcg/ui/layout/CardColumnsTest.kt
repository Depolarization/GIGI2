// S4：cardColumns / cardItemWidthDp 纯口径测试，只测数学，不碰 Compose。
//
// 覆盖验收单点名的档位：1200（8 列且卡宽 ≤160）、960 / 1280、极窄退 1 列、上限封顶；
// 另给手机 360 / 412 两档算例，列数必须与改版前（adaptiveColumns 同式）等价。
package com.gigi.tcg.ui.layout

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CardColumnsTest {

    /** 图鉴口径：min=100、gap=8、maxCols=8，卡宽上限 [DESKTOP_CARD_MAX_WIDTH_DP] */
    private fun wiki(W: Float) = cardColumns(W, 100f, DESKTOP_CARD_MAX_WIDTH_DP, 8f, 8)

    /** 角色池口径：min=62、gap=6、maxCols=10 */
    private fun rolePool(W: Float) = cardColumns(W, 62f, DESKTOP_CARD_MAX_WIDTH_DP, 6f, 10)

    /** 行动池口径：min=50、gap=6、maxCols=10 */
    private fun actionPool(W: Float) = cardColumns(W, 50f, DESKTOP_CARD_MAX_WIDTH_DP, 6f, 10)

    /** 抽屉行动格口径：min=44、gap=6、maxCols=6 */
    private fun drawer(W: Float) = cardColumns(W, 44f, DESKTOP_CARD_MAX_WIDTH_DP, 6f, 6)

    @Test
    fun `1200dp 可用宽图鉴 8 列且卡宽不超 160`() {
        assertEquals(8, wiki(1200f))
        val item = cardItemWidthDp(1200f, 8, 100f, DESKTOP_CARD_MAX_WIDTH_DP, 8f)
        assertTrue("卡宽 $item 应 ≤ 160", item <= DESKTOP_CARD_MAX_WIDTH_DP)
        // (1200 - 7*8) / 8 = 143.5；(1184 - 7*8) / 8 = 141（内容宽扣掉左右 8dp padding 后取整）
        assertEquals(143f, item, 1.0f)
    }

    @Test
    fun `960 与 1280 档图鉴列数封顶且卡宽不超 160`() {
        assertEquals(8, wiki(960f))
        assertEquals(8, wiki(1280f))
        assertTrue(cardItemWidthDp(960f, 8, 100f, 160f, 8f) <= 160f)
        assertTrue(cardItemWidthDp(1280f, 8, 100f, 160f, 8f) <= 160f)
    }

    @Test
    fun `极窄宽度退 1 列`() {
        assertEquals(1, wiki(50f))
        assertEquals(1, wiki(0f))
        assertEquals(1, wiki(-50f))
        assertEquals(1, wiki(Float.NaN))
    }

    @Test
    fun `列数受 maxColumns 封顶`() {
        assertEquals(8, wiki(1920f))
        assertEquals(10, rolePool(1920f))
        assertEquals(6, drawer(1920f))
    }

    @Test
    fun `手机 360 与 412 档列数与改版前等价`() {
        // 图鉴：可用宽 336 / 388 ⇒ 3 列
        assertEquals(3, wiki(336f))
        assertEquals(3, wiki(388f))
        // 角色池：336 ⇒ 5、388 ⇒ 5
        assertEquals(5, rolePool(336f))
        assertEquals(5, rolePool(388f))
        // 行动池：336 ⇒ 6、388 ⇒ 7（与 adaptiveColumns 同式）
        assertEquals(6, actionPool(336f))
        assertEquals(7, actionPool(388f))
        // 抽屉：328 ⇒ 6、380 ⇒ 6
        assertEquals(6, drawer(328f))
        assertEquals(6, drawer(380f))
    }

    @Test
    fun `非法最小格宽退上限而不是 1 列`() {
        assertEquals(6, cardColumns(960f, 0f, 160f, 8f, 6))
    }
}
