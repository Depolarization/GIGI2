// S4：cardColumns / cardItemWidthDp 纯口径测试，只测数学，不碰 Compose。
//
// 规则（方案 A，用户拍板）：
//   · 可用宽 < 840dp（手机档，与导航 Rail 断点同值）⇒ 沿用原「按最小格宽塞最多列」的算法，Android 观感不变；
//   · 可用宽 ≥ 840dp（桌面档）⇒ 按**卡宽上限 160dp** 求最少需要几列（ceil），宽窗到上限就增列，
//     而不是把同样多的大卡挤小（反例：按 minItem 求列 + 抬高上限会得到 1463 下 13 列 × 105dp，比 8 列 × 160dp 更小）。
package com.gigi.tcg.ui.layout

import com.gigi.tcg.ui.screens.deckbuilder.ACTION_POOL_MAX_ITEM_WIDTH_DP
import com.gigi.tcg.ui.screens.deckbuilder.POOL_MAX_COLUMNS
import com.gigi.tcg.ui.screens.deckbuilder.ROLE_POOL_MAX_ITEM_WIDTH_DP
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CardColumnsTest {

    /** 图鉴口径：min=100、gap=8、maxCols=16，卡宽上限 [DESKTOP_CARD_MAX_WIDTH_DP] */
    private fun wiki(W: Float) = cardColumns(W, 100f, DESKTOP_CARD_MAX_WIDTH_DP, 8f, 16)

    /** 角色池口径：min=62、gap=6、卡宽上限与列数上限取生产常量（DeckPool，卡池专属 68dp/16 列） */
    private fun rolePool(W: Float) = cardColumns(
        W, 62f, ROLE_POOL_MAX_ITEM_WIDTH_DP, 6f, POOL_MAX_COLUMNS,
    )

    /** 行动池口径：min=50、gap=6、上限取生产常量（54dp/16 列） */
    private fun actionPool(W: Float) = cardColumns(
        W, 50f, ACTION_POOL_MAX_ITEM_WIDTH_DP, 6f, POOL_MAX_COLUMNS,
    )

    /** 抽屉行动格口径：min=44、gap=6、maxCols=6 */
    private fun drawer(W: Float) = cardColumns(W, 44f, DESKTOP_CARD_MAX_WIDTH_DP, 6f, 6)

    /** 我的卡组口径：min=100、gap=8、maxCols=12 */
    private fun deck(W: Float) = cardColumns(W, 100f, DESKTOP_CARD_MAX_WIDTH_DP, 8f, 12)

    @Test
    fun `桌面档按 160dp 上限求列 卡宽贴近上限而不是被挤小`() {
        // 图鉴：960→6 列×153.3；1200→8 列×143；1280→8 列×153；1463→9 列×155.4；1920→12 列×152.7
        assertEquals(6, wiki(960f))
        assertEquals(8, wiki(1200f))
        assertEquals(8, wiki(1280f))
        assertEquals(9, wiki(1463f))
        assertEquals(12, wiki(1920f))
        assertEquals(153.3f, cardItemWidthDp(960f, 6, 100f, 160f, 8f), 0.2f)
        assertEquals(143f, cardItemWidthDp(1200f, 8, 100f, 160f, 8f), 0.2f)
        assertEquals(155.4f, cardItemWidthDp(1463f, 9, 100f, 160f, 8f), 0.2f)
        assertEquals(152.7f, cardItemWidthDp(1920f, 12, 100f, 160f, 8f), 0.2f)
        // 硬规则：桌面档任何宽度下卡宽都不超过上限
        listOf(960f, 1200f, 1280f, 1463f, 1920f).forEach { w ->
            val n = wiki(w)
            assertTrue("$w 档卡宽超上限", cardItemWidthDp(w, n, 100f, DESKTOP_CARD_MAX_WIDTH_DP, 8f) <= DESKTOP_CARD_MAX_WIDTH_DP)
        }
    }

    @Test
    fun `宽窗增列单调不减且不再出现越改越小`() {
        val widths = listOf(960f, 1200f, 1280f, 1463f, 1920f, 2560f)
        var previous = 0
        for (w in widths) {
            val n = wiki(w)
            assertTrue("$w 档列数 $n 应 ≥ 前一档 $previous", n >= previous)
            previous = n
        }
        // 2560 受 16 列上限封顶，单格 152.5dp（仍 ≤160）
        assertEquals(16, wiki(2560f))
        assertEquals(152.5f, cardItemWidthDp(2560f, 16, 100f, 160f, 8f), 0.2f)
        // 关键回归：1463 档必须是 ~9 列 × 155dp，而不是 13 列 × 105dp（那比 8 列更小）
        assertEquals(9, wiki(1463f))
        assertTrue(cardItemWidthDp(1463f, 9, 100f, 160f, 8f) > 150f)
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
        assertEquals(16, wiki(2560f))
        assertEquals(16, rolePool(2560f))
        assertEquals(6, drawer(2560f))
        assertEquals(12, deck(2560f))
    }

    @Test
    fun `卡池全屏与正常窗口卡面尺寸一致（只增列不放大）`() {
        // 2026-12-16 用户图1：全屏 1463dp 窗口、抽屉 420dp ⇒ 卡池内宽约 1035dp；
        // 正常窗口约 1086dp 窗口、抽屉约 347dp ⇒ 卡池内宽约 740dp。两档卡宽必须基本齐平。
        fun roleCell(W: Float) = cardItemWidthDp(W, rolePool(W), 62f, ROLE_POOL_MAX_ITEM_WIDTH_DP, 6f)
        val fullscreen = roleCell(1035f)
        val windowed = roleCell(740f)
        assertEquals(15, rolePool(1035f))
        assertTrue("全屏卡宽 $fullscreen 必须 ≤ 68dp 上限", fullscreen <= ROLE_POOL_MAX_ITEM_WIDTH_DP)
        assertTrue(
            "全屏 $fullscreen 与窗口 $windowed 卡宽差不得超过 6dp（旧口径是 150dp vs 68dp）",
            kotlin.math.abs(fullscreen - windowed) <= 6f,
        )
        // 旧口径对照：160dp 上限下 1035dp 只排 7 列、单格 ~143dp ⇒ 卡面放大 2 倍以上（发糊的根因）
        assertEquals(7, cardColumns(1035f, 62f, DESKTOP_CARD_MAX_WIDTH_DP, 6f, 12))
        val legacyCell = cardItemWidthDp(1035f, 7, 62f, DESKTOP_CARD_MAX_WIDTH_DP, 6f)
        assertTrue("旧口径确实会放大到 $legacyCell", legacyCell > fullscreen * 2f)
        // 行动池同口径：全屏 16 列封顶、单格不得超 54dp 太多
        val actionFull = cardItemWidthDp(
            1035f, actionPool(1035f), 50f, ACTION_POOL_MAX_ITEM_WIDTH_DP, 6f,
        )
        assertTrue("行动池全屏卡宽 $actionFull 应接近 54dp", actionFull in 50f..60f)
    }

    @Test
    fun `手机档列数与改版前逐项相等`() {
        // 手机档走原算法：图鉴 336/388 ⇒ 3 列
        assertEquals(3, wiki(336f))
        assertEquals(3, wiki(388f))
        // 角色池：336 ⇒ 5、388 ⇒ 5（原 adaptiveColumns 同式）
        assertEquals(5, rolePool(336f))
        assertEquals(5, rolePool(388f))
        // 行动池：336 ⇒ 6、388 ⇒ 7
        assertEquals(6, actionPool(336f))
        assertEquals(7, actionPool(388f))
        // 抽屉：328 ⇒ 6、380 ⇒ 6
        assertEquals(6, drawer(328f))
        assertEquals(6, drawer(380f))
        // 我的卡组：336 / 388 ⇒ 3 列
        assertEquals(3, deck(336f))
        assertEquals(3, deck(388f))
        // 断点两侧：839 走手机算法（(839+8)/108=7.84 ⇒ 7 列）；841 走桌面上限算法（ceil(849/168)=6 列，
        // 单格 (841-40)/6≈133.5dp，≥100 下限通过）——跨断点列数回落是预期行为：桌面档优先保卡宽不超上限。
        assertEquals(7, wiki(839f))
        assertEquals(6, wiki(841f))
        assertTrue(cardItemWidthDp(841f, wiki(841f), 100f, 160f, 8f) <= 160f)
    }

    @Test
    fun `1920 档容器宽预算与列数不脱节`() {
        // 容器预算 = columns·cell + (columns-1)·gap + 2·padding（图鉴 padding=12、gap=8）。
        // 1920 档图鉴 12 列：12·152.67 + 11·8 + 24 = 1832 + 88 + 24 = 1944 ≥ 1920
        val columns = wiki(1920f)
        val cell = cardItemWidthDp(1920f, columns, 100f, 160f, 8f)
        val budgetDp = columns * cell + (columns - 1) * 8f + 24f
        assertTrue("容器预算 $budgetDp 不应小于可用宽 1920", budgetDp >= 1920f)
    }

    @Test
    fun `卡背网格 1463 与 1920 档 卡宽不超 160 手机仍 3 列`() {
        // 卡背口径（MyCardBacksPage）：min=100、gap=8、padding=16、cap=16
        fun cardBacks(W: Float): Int = cardColumns(W, 100f, DESKTOP_CARD_MAX_WIDTH_DP, 8f, 16)
        fun cardBackCell(W: Float, n: Int): Float =
            cardItemWidthDp(W, n, 100f, DESKTOP_CARD_MAX_WIDTH_DP, 8f)

        // 1463 可用宽 1463-32=1431 ⇒ ceil(1439/168)=9 列，单格 (1431-64)/9≈151.9dp
        assertEquals(9, cardBacks(1431f))
        assertEquals(151.9f, cardBackCell(1431f, 9), 0.2f)
        // 1920 可用宽 1888 ⇒ ceil(1896/168)=12 列，单格 (1888-88)/12=150dp
        assertEquals(12, cardBacks(1888f))
        assertEquals(150f, cardBackCell(1888f, 12), 0.2f)
        // 对照旧实现（adaptiveColumns cap 8 + 单元格 fillMaxWidth）：1920 档 8 列、单格 (1888-56)/8=229dp，确实被拉伸
        // （注意不能再用 cardItemWidthDp 算旧值——它自带 160 夹取，会把差距吃掉）
        val legacy = adaptiveColumns(1888f, 100f, 8f, 8)
        val legacyCell = (1888f - (legacy - 1) * 8f) / legacy
        assertEquals(8, legacy)
        assertEquals(229f, legacyCell, 0.2f)
        assertTrue("旧口径确实会超上限", legacyCell > DESKTOP_CARD_MAX_WIDTH_DP)        // 手机 360dp（可用宽 328）仍 3 列，与原观感一致
        assertEquals(3, cardBacks(328f))
        // 任何档位都不超上限
        listOf(328f, 960f - 32f, 1280f - 32f, 1431f, 1888f, 2528f).forEach { w ->
            val n = cardBacks(w)
            assertTrue("$w 档卡背宽超上限", cardBackCell(w, n) <= DESKTOP_CARD_MAX_WIDTH_DP)
        }
        // 2560 档受 16 列封顶，单格 (2528-120)/16=150.5dp
        assertEquals(16, cardBacks(2528f))
        assertEquals(150.5f, cardBackCell(2528f, 16), 0.2f)
    }

    @Test
    fun `非法最小格宽退上限而不是 1 列`() {
        assertEquals(6, cardColumns(960f, 0f, 160f, 8f, 6))
    }

    @Test
    fun `桌面档下限兜底 单格不得窄于最小格宽`() {
        // 构造 maxItem 略大于 minItem 的口径（min=150、max=160、gap=8、W=900）：
        // ceil(908/168)=6 ⇒ cell=(900-40)/6≈143 <150 ⇒ 减列到 5 ⇒ cell=(900-32)/5≈173.6 ≥150，取 5 列。
        // 减列会让单格略超上限，这是「下限优先于上限」的既定取舍（宁可比上限宽一点，也不把卡片压到
        // 小于最小可读宽）；生产口径（min=100/max=160）不会走到这条分支。
        assertEquals(5, cardColumns(900f, 150f, 160f, 8f, 12))
    }
}
