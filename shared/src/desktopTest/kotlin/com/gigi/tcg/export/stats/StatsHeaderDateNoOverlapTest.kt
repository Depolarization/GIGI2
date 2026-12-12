// P0 回归：页眉「徽章 × 右上角日期」叠压缺陷的纯几何单测。
//
// 不渲染 Skia Surface：直接调用 desktopMain 抽出的 internal 纯函数
// [resolveHeaderBadgeAndDate]，宽度测量用「字符数 × 固定宽」假测量注入。
// 守三件事：
//   ① 1080 / 750 两档下日期矩形都不与任何徽章矩形相交（留 8px 净距）；
//   ② 日期矩形落在页眉块内（bottom ≤ headerBottom）；
//   ③ 无徽章 / 短徽章不越右列时，日期顶保持 logo 下方默认位 155，像素逐位不变。

package com.gigi.tcg.export.stats

import com.gigi.tcg.ui.export.DATE_BELOW_LOGO_GAP_PX
import com.gigi.tcg.ui.export.HEADER_TOP_PADDING_PX
import com.gigi.tcg.ui.export.LEVEL_BOTTOM_MARGIN_PX
import com.gigi.tcg.ui.export.LEVEL_LINE_HEIGHT_PX
import com.gigi.tcg.ui.export.LOGO_HEIGHT_PX
import com.gigi.tcg.ui.export.LOGO_TOP_PX
import com.gigi.tcg.ui.export.NICKNAME_BOTTOM_MARGIN_PX
import com.gigi.tcg.ui.export.NICKNAME_LINE_HEIGHT_PX
import com.gigi.tcg.ui.export.NICKNAME_TOP_MARGIN_PX
import com.gigi.tcg.ui.export.TableSpec
import com.gigi.tcg.ui.export.computeHeaderBlockHeight
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class StatsHeaderDateNoOverlapTest {

    /** 假测量：每字符固定宽（CJK/拉丁不分，只用于几何判定，不比对真实墨迹宽） */
    companion object {
        const val FAKE_CHAR_WIDTH_PX = 14f
        const val DEFAULT_DATE_TOP_PX = LOGO_TOP_PX + LOGO_HEIGHT_PX + DATE_BELOW_LOGO_GAP_PX

        /** 真实账户量级的日期样本（常量必须在 companion 或顶层） */
        const val REAL_DATE = "2026-12-12"
    }

    private fun fakeWidth(text: String): Float = text.length * FAKE_CHAR_WIDTH_PX

    private fun spec(badges: List<String>, date: String?): TableSpec = TableSpec(
        title = "角色牌数据",
        nickname = "Oscuro - 261958214",
        levelText = "牌手等级 10",
        badges = badges,
        columns = emptyList(),
        rows = emptyList(),
        exportDateText = date,
    )

    /** 与渲染器同一口径：昵称行 → 等级行 → 徽章行 起点 y */
    private fun badgeRowTopStart(): Float =
        (HEADER_TOP_PADDING_PX + NICKNAME_TOP_MARGIN_PX +
            NICKNAME_LINE_HEIGHT_PX + NICKNAME_BOTTOM_MARGIN_PX +
            LEVEL_LINE_HEIGHT_PX + LEVEL_BOTTOM_MARGIN_PX).toFloat()

    private fun resolve(canvasWidth: Int, badges: List<String>, date: String?) =
        resolveHeaderBadgeAndDate(
            badges = badges,
            dateText = date,
            canvasWidthPx = canvasWidth,
            headerBottom = computeHeaderBlockHeight(spec(badges, date)).toFloat(),
            badgeRowTopStart = badgeRowTopStart(),
            badgeTextWidth = ::fakeWidth,
            dateTextWidth = ::fakeWidth,
        )

    /** 真实账户量级：4 枚胶囊（含「胜率 56.2%」）+ 长昵称 + 长日期 */
    private val realBadges = listOf(
        "角色牌 146/148",
        "行动牌 947/953",
        "共进行 3979 场游戏",
        "胜率 56.2%",
    )

    @Test
    fun `1080 档日期不与任何徽章相交且落在页眉块内`() {
        val headerBottom = computeHeaderBlockHeight(spec(realBadges, REAL_DATE)).toFloat()
        val result = resolve(1080, realBadges, REAL_DATE)
        val date = assertNotNull(result.dateRect, "日期矩形不应为空")

        assertTrue(date.top >= 0f, "日期顶越界：$date")
        assertTrue(date.bottom <= headerBottom, "日期底越过页眉块：$date vs headerBottom=$headerBottom")

        result.badgeRects.forEach { badge ->
            assertTrue(
                !date.collidesWith(badge, HEADER_DATE_BADGE_GAP_PX),
                "日期与徽章相交：$date vs $badge",
            )
        }
    }

    @Test
    fun `750 档日期不与任何徽章相交且落在页眉块内`() {
        val headerBottom = computeHeaderBlockHeight(spec(realBadges, REAL_DATE)).toFloat()
        val result = resolve(750, realBadges, REAL_DATE)
        val date = assertNotNull(result.dateRect, "日期矩形不应为空")

        assertTrue(date.top >= 0f, "日期顶越界：$date")
        assertTrue(date.bottom <= headerBottom, "日期底越过页眉块：$date vs headerBottom=$headerBottom")

        result.badgeRects.forEach { badge ->
            assertTrue(
                !date.collidesWith(badge, HEADER_DATE_BADGE_GAP_PX),
                "日期与徽章相交：$date vs $badge",
            )
        }
    }

    @Test
    fun `无徽章时日期顶保持默认 155 且不下移`() {
        val result = resolve(1080, emptyList(), REAL_DATE)
        assertEquals(DEFAULT_DATE_TOP_PX.toFloat(), result.dateTop)
        assertEquals(155f, result.dateTop)
        assertFalse(result.dateMovedDown)
        assertNotNull(result.dateRect)
    }

    @Test
    fun `短徽章不越右列时日期顶保持默认 155`() {
        val shortBadges = listOf("胜率 56.2%", "共 3979 场")
        val result = resolve(1080, shortBadges, REAL_DATE)
        assertEquals(DEFAULT_DATE_TOP_PX.toFloat(), result.dateTop)
        assertFalse(result.dateMovedDown)
        result.badgeRects.forEach { badge ->
            assertFalse(result.dateRect!!.collidesWith(badge, HEADER_DATE_BADGE_GAP_PX))
        }
    }
}
